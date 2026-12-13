import {test,before,after} from 'node:test';
import assert from 'node:assert/strict';
import {Pool} from 'pg';
import {spawn,ChildProcess} from 'node:child_process';
import {createHash,generateKeyPairSync,randomBytes,randomUUID,scryptSync,sign} from 'node:crypto';
const pool=new Pool({connectionString:process.env.DATABASE_URL});
const schema='movi_test_'+Date.now();let processApi:ChildProcess;let admin='',readerA='',readerB='';let logs='';
const base='http://127.0.0.1:3002/api/v1';
async function request(path:string,token='',body?:any,key?:string){const r=await fetch(base+path,{method:body===undefined?'GET':'POST',headers:{'Content-Type':'application/json',...(token?{Authorization:'Bearer '+token}:{}),...(key?{'Idempotency-Key':key}:{})},...(body!==undefined?{body:JSON.stringify(body)}:{})});return {code:r.status,body:await r.json() as any}}
before(async()=>{assert.match(schema,/^movi_test_\d+$/);await pool.query(`CREATE SCHEMA ${schema}`);const url=new URL(process.env.DATABASE_URL!);url.searchParams.set('options','-csearch_path='+schema);processApi=spawn(process.execPath,['dist/main.js'],{env:{...process.env,DATABASE_URL:url.toString(),API_PORT:'3002',SMTP_URL:'',MAIL_FOLDER:schema},stdio:['ignore','pipe','pipe']});processApi.stdout?.on('data',b=>logs+=b);processApi.stderr?.on('data',b=>logs+=b);
 const deadline=Date.now()+60000;
 while(true){
  if(processApi.exitCode!==null)throw Error('La API de pruebas terminó antes de iniciar. '+logs);
  try{if((await request('/health')).code===200)break}catch{}
  if(Date.now()>=deadline)throw Error('La API de pruebas no respondió en 60 segundos. '+logs);
  await new Promise(r=>setTimeout(r,200));
 }
 await pool.query(`UPDATE ${schema}.pricing SET start_hour=0`);
 const login=async(email:string,password:string)=>{const r=await request('/auth/login','',{email,password});assert.equal(r.code,201,JSON.stringify(r.body));return r.body.token};
 admin=await login(process.env.ADMIN_EMAIL!,process.env.ADMIN_PASSWORD!);readerA=await login('lector.a@moviwallet.test',process.env.READER_A_PASSWORD!);readerB=await login('lector.b@moviwallet.test',process.env.READER_B_PASSWORD!);
});
after(async()=>{processApi?.kill();await new Promise(r=>setTimeout(r,400));await pool.query(`DROP SCHEMA ${schema} CASCADE`);await pool.end()});
async function user(){const r=await request('/auth/register','',{name:'Persona ficticia',document:'00000000',email:randomUUID()+'@example.test',password:'Laboratorio-Prueba-123'});assert.equal(r.code,201,JSON.stringify(r.body));return r.body as {token:string,user:{id:string,email:string}}}
async function apply(token:string,kind='IDENTITY'){const r=await request('/applications',token,{kind,documentRef:'DEMO-0001',evidence:'Documento ficticio de prueba automatizada'});assert.equal(r.code,201);return r.body.id as string}
async function approve(id:string){const r=await request('/admin/applications/'+id+'/review',admin,{status:'APPROVED',reason:'Evidencia ficticia revisada',expiresAt:new Date(Date.now()+86400000).toISOString()});assert.equal(r.code,201,JSON.stringify(r.body))}
async function ready(){const u=await user();await approve(await apply(u.token));const keys=generateKeyPairSync('ec',{namedCurve:'prime256v1'});const r=await request('/credentials',u.token,{publicKey:keys.publicKey.export({type:'spki',format:'der'}).toString('base64')});assert.equal(r.code,201);return {...u,keys,credential:r.body.id as string}}
async function topup(token:string,amount=1000,scenario='SUCCESS',key=randomUUID()){return request('/topups',token,{amount,scenario},key)}
async function prepared(u:Awaited<ReturnType<typeof ready>>,reader=readerA){const c=await request('/reader/challenges',reader,{});assert.equal(c.code,201);return {challengeId:c.body.id,credentialId:u.credential,signature:sign('sha256',Buffer.from(c.body.payload),u.keys.privateKey).toString('base64')}}
async function tap(u:Awaited<ReturnType<typeof ready>>,reader=readerA){return request('/taps',reader,await prepared(u,reader),randomUUID())}
test('A01: registro estricto, contraseña y sesión revocable',async()=>{const u=await user();assert.equal((await request('/auth/login','',{email:u.user.email,password:'incorrecta'})).code,401);assert.equal((await request('/wallet','inventado')).code,401);assert.equal((await request('/wallet',u.token)).code,200);await request('/auth/logout',u.token,{});assert.equal((await request('/wallet',u.token)).code,401);assert.equal((await request('/auth/register','',{name:'Ataque',document:'00000000',email:'role@example.test',password:'Laboratorio-Prueba-123',role:'ADMIN'})).code,400)});
test('A02: usuarios y lectores no acceden al panel ni aprueban perfiles',async()=>{const u=await user();assert.equal((await request('/admin',u.token)).code,403);assert.equal((await request('/admin',readerA)).code,403);assert.equal((await request('/admin/applications/'+randomUUID()+'/review',u.token,{})).code,403)});
test('Identidad primero; no hay autoasignación de beneficios',async()=>{const u=await user();assert.equal((await request('/applications',u.token,{kind:'PNP',documentRef:'DEMO',evidence:'Evidencia ficticia'})).code,409);const id=await apply(u.token);assert.equal((await request('/wallet',u.token)).body.identityApproved,false);await approve(id);assert.equal((await request('/wallet',u.token)).body.identityApproved,true)});
test('A03: recarga concurrente con misma clave acredita una sola vez',async()=>{const u=await user(),key=randomUUID();const r=await Promise.all([topup(u.token,1000,'SUCCESS',key),topup(u.token,1000,'SUCCESS',key)]);assert.equal(r[0].body.entry.id,r[1].body.entry.id);assert.equal((await request('/wallet',u.token)).body.wallet.balance,1000);assert.equal((await topup(u.token,500,'SUCCESS',key)).code,409)});
test('A04: recarga rechazada no acredita',async()=>{const u=await user();assert.equal((await topup(u.token,1000,'REJECTED')).body.status,'REJECTED');assert.equal((await request('/wallet',u.token)).body.entries.length,0)});
test('A05: respuesta perdida recupera resultado sin segundo abono',async()=>{const u=await user(),key=randomUUID();assert.equal((await topup(u.token,1000,'TIMEOUT',key)).code,504);assert.equal((await topup(u.token,1000,'TIMEOUT',key)).body.status,'APPROVED');assert.equal((await request('/wallet',u.token)).body.wallet.balance,1000)});
test('A06: viajes A y B dejan S/ 6',async()=>{const u=await ready();await topup(u.token);assert.equal((await tap(u)).body.entry.amount,200);assert.equal((await tap(u,readerB)).body.entry.amount,200);assert.equal((await request('/wallet',u.token)).body.wallet.balance,600)});
test('A07: universitario necesita aprobación y deja S/ 8.25',async()=>{const u=await ready();const id=await apply(u.token,'UNIVERSITARIO');assert.equal((await request('/wallet',u.token)).body.profile,'NORMAL');await approve(id);await topup(u.token);assert.equal((await tap(u)).body.entry.amount,100);assert.equal((await tap(u,readerB)).body.entry.amount,75);assert.equal((await request('/wallet',u.token)).body.wallet.balance,825)});
test('A08: ventana vencida a 120 minutos no descuenta',async()=>{const u=await ready();await topup(u.token);await tap(u);await pool.query(`UPDATE ${schema}.wallets SET window_start=now()-interval '120 minutes' WHERE user_id=$1`,[u.user.id]);assert.equal((await tap(u,readerB)).body.entry.amount,250)});
test('A09: mismo operador y descuento ya utilizado no descuentan',async()=>{const u=await ready();await topup(u.token);await tap(u);await pool.query(`UPDATE ${schema}.wallets SET last_tap=now()-interval '31 seconds' WHERE user_id=$1`,[u.user.id]);assert.equal((await tap(u)).body.entry.transfer_discount,0);await tap(u,readerB);assert.equal((await tap(u)).body.entry.transfer_discount,0)});
test('A10: saldo insuficiente no genera débito',async()=>{const u=await ready();assert.equal((await tap(u)).body.status,'INSUFFICIENT');assert.equal((await request('/wallet',u.token)).body.entries.length,0)});
test('A11: dos lectores concurrentes no gastan el mismo saldo',async()=>{const u=await ready();await pool.query(`UPDATE ${schema}.wallets SET balance=200 WHERE user_id=$1`,[u.user.id]);const [a,b]=await Promise.all([tap(u),tap(u,readerB)]);assert.equal([a,b].filter(r=>r.body.status==='APPROVED').length,1);assert.ok((await request('/wallet',u.token)).body.wallet.balance>=0)});
test('A12: reintento del tap devuelve el mismo comprobante',async()=>{const u=await ready();await topup(u.token);const b=await prepared(u),key=randomUUID();const first=await request('/taps',readerA,b,key);const second=await request('/taps',readerA,b,key);assert.equal(first.body.entry.id,second.body.entry.id);assert.equal((await request('/wallet',u.token)).body.wallet.balance,800)});
test('A13: firma alterada, lector ajeno y desafío reutilizado rechazados',async()=>{const u=await ready();await topup(u.token);const b=await prepared(u);assert.equal((await request('/taps',readerB,b,randomUUID())).code,403);assert.equal((await request('/taps',readerA,{...b,signature:Buffer.alloc(70).toString('base64')},randomUUID())).code,403);await request('/taps',readerA,b,randomUUID());assert.equal((await request('/taps',readerA,b,randomUUID())).code,409)});
test('A13: desafío vencido no cobra',async()=>{const u=await ready();const b=await prepared(u);await pool.query(`UPDATE ${schema}.challenges SET expires_at=now()-interval '1 second' WHERE id=$1`,[b.challengeId]);assert.equal((await request('/taps',readerA,b,randomUUID())).code,409)});
test('A14: revocación impide pagar y otro usuario no revoca',async()=>{const u=await ready(),other=await user();await topup(u.token);assert.equal((await request('/credentials/'+u.credential+'/revoke',other.token,{})).code,403);await request('/credentials/'+u.credential+'/revoke',admin,{});assert.equal((await tap(u)).code,403)});
test('Beneficio vencido vuelve a normal; revocar identidad impide pagar',async()=>{const u=await ready();const b=await apply(u.token,'CONADIS');await approve(b);assert.equal((await request('/wallet',u.token)).body.profile,'CONADIS');await pool.query(`UPDATE ${schema}.applications SET expires_at=now()-interval '1 second' WHERE id=$1`,[b]);assert.equal((await request('/wallet',u.token)).body.profile,'NORMAL');const id=(await request('/wallet',u.token)).body.applications.find((a:any)=>a.kind==='IDENTITY').id;await request('/admin/applications/'+id+'/review',admin,{status:'REVOKED',reason:'Prueba de revocación'});assert.equal((await tap(u)).code,403)});
test('PNP aprobado produce pase de importe cero registrado',async()=>{const u=await ready();await approve(await apply(u.token,'PNP'));const r=await tap(u);assert.equal(r.body.status,'APPROVED');assert.equal(r.body.entry.amount,0);assert.equal(r.body.entry.balance_after,0)});
test('A18: lectura próxima mismo operador sin segundo cobro',async()=>{const u=await ready();await topup(u.token);await tap(u);assert.equal((await tap(u)).body.status,'REPEATED');assert.equal((await request('/wallet',u.token)).body.wallet.balance,800)});

for(const kind of ['ESCOLAR','INSTITUTO']){
 test(kind+' requiere aprobación, aplica medio pasaje y vuelve a tarifa regular al revocarse',async()=>{
  const u=await ready();await topup(u.token);
  const id=await apply(u.token,kind);
  assert.equal((await request('/wallet',u.token)).body.profile,'NORMAL');
  await approve(id);
  assert.equal((await tap(u)).body.entry.amount,100);
  assert.equal((await tap(u,readerB)).body.entry.amount,75);
  const review=await request('/admin/applications/'+id+'/review',admin,{status:'REVOKED',reason:'Fin de vigencia de matrícula'});
  assert.equal(review.code,201);
  assert.equal((await tap(u)).body.entry.amount,200);
 });
}
test('A19: dos pases CONADIS no consumen saldo ni abren una ventana de pago',async()=>{
 const u=await ready();await approve(await apply(u.token,'CONADIS'));
 for(const reader of [readerA,readerB])assert.equal((await tap(u,reader)).body.entry.amount,0);
 const w=(await request('/wallet',u.token)).body;
 assert.equal(w.entries.length,2);assert.equal(w.wallet.balance,0);assert.equal(w.wallet.window_start,null);
});
test('Transferencia atómica con reintento, saldo insuficiente y destinatario inválido',async()=>{
 const a=await user(),b=await user();await topup(a.token);
 const key=randomUUID(),body={amount:700,email:b.user.email};
 const send=(k:string)=>request('/transfers',a.token,body,k);
 const [x,y]=await Promise.all([send(key),send(key)]);
 assert.equal(x.code,201);assert.equal(y.body.entry.id,x.body.entry.id);
 assert.equal((await send(randomUUID())).code,409);
 assert.equal((await request('/transfers',a.token,{...body,email:a.user.email},randomUUID())).code,400);
 const wa=(await request('/wallet',a.token)).body,wb=(await request('/wallet',b.token)).body;
 assert.equal(wa.wallet.balance,300);assert.equal(wb.wallet.balance,700);
 assert.equal(wb.entries[0].transfer_id,x.body.entry.transfer_id);assert.equal(wb.entries.length,1);
});
test('Correo local, uso único y revocación de sesiones al recuperar',async()=>{
 const u=await user(),email=u.user.email;
 const {createHash}=await import('node:crypto');const {readFile,unlink}=await import('node:fs/promises');
 for(const purpose of ['verify','reset']){
 const path='../../.local/mail/'+schema+'/'+createHash('sha256').update(email).digest('hex')+'-'+purpose+'.txt';
 const r=await request('/auth/code','',{email,purpose});assert.deepEqual(r.body,{ok:true});
 const code=(await readFile(path,'utf8')).trim().slice(-8);await unlink(path);
 const body={email,purpose,code,password:'Nueva-clave-123456'};
 assert.equal((await request('/auth/confirm','',{...body,code:'00000000'})).code,400);
 assert.equal((await request('/auth/confirm','',body)).code,201);
 assert.equal((await request('/auth/confirm','',body)).code,400);
 if(purpose==='verify')assert.equal((await request('/wallet',u.token)).body.verified,true);
 }
 assert.equal((await request('/wallet',u.token)).code,401);
 assert.equal((await request('/auth/login','',{email,password:'Nueva-clave-123456'})).code,201);
});
test('Fotos privadas y descargas administrativas',async()=>{
 const u=await user();const sharp=(await import('sharp')).default;
 const photo=(await sharp({create:{width:12,height:12,channels:3,background:'white'}}).jpeg().toBuffer()).toString('base64');
 const app=await request('/applications',u.token,{kind:'IDENTITY',documentRef:'DOC-01',evidence:'Documento de prueba',portrait:photo,documentPhoto:photo});
 assert.equal(app.code,201);
 const path='/admin/photos/'+app.body.id;
 assert.equal((await request(path,u.token)).code,403);
 assert.equal(Object.keys((await request(path,admin)).body).length,2);
 for(const format of ['xlsx','pdf']){
 const url=base+'/admin/report/'+format;
 assert.equal((await fetch(url,{headers:{Authorization:'Bearer '+u.token}})).status,403);
 const r=await fetch(url,{headers:{Authorization:'Bearer '+admin}});
 assert.equal(r.status,200);assert.equal(Buffer.from(await r.arrayBuffer()).toString('ascii',0,2),format==='pdf'?'%P':'PK');
 }
});
test('Franja de Lima, tarifas editables y permisos',async()=>{
 const {fareAt}=await import('../src/features');const config={a:300,b:350,start_hour:5,end_hour:24};
 assert.equal(fareAt('UNIVERSITARIO',300,config,Date.parse('2026-01-01T04:59:59-05:00')),300);
 assert.equal(fareAt('UNIVERSITARIO',300,config,Date.parse('2026-01-01T05:00:00-05:00')),150);
 const u=await ready();await topup(u.token);
 assert.equal((await request('/admin/pricing',u.token,config)).code,403);
 assert.equal((await request('/admin/pricing',admin,config)).code,201);
 assert.equal((await tap(u)).body.entry.amount,300);
});

test('Padrones: aprobación automática de identidad y beneficios',async()=>{
 // Crea la cuenta directamente en la base para no consumir el límite de intentos de /auth.
 const reg=async(name:string,document:string)=>{const id=randomUUID(),token=randomUUID().replace(/-/g,'');
  await pool.query(`INSERT INTO ${schema}.users(id,email,name,document,password_hash,role) VALUES($1,$2,$3,$4,'x','USER')`,[id,id+'@example.test',name,document]);
  await pool.query(`INSERT INTO ${schema}.wallets(user_id) VALUES($1)`,[id]);
  await pool.query(`INSERT INTO ${schema}.sessions VALUES($1,$2,now()+interval '1 hour')`,[createHash('sha256').update(token).digest('hex'),id]);
  return token};
 const ask=async(token:string,kind:string,documentRef:string)=>{const r=await request('/applications',token,{kind,documentRef,evidence:'Solicitud desde la prueba de padrones'});assert.equal(r.code,201,JSON.stringify(r.body));return r.body};
 const luis=await reg('Luis Alberto Mendoza Rojas','47851236');
 assert.equal((await ask(luis,'IDENTITY','47851236')).status,'APPROVED');
 assert.equal((await ask(luis,'UNIVERSITARIO','SEN-88412')).status,'REJECTED');
 assert.equal((await ask(luis,'INSTITUTO','SEN-88412')).status,'APPROVED');
 const w=(await request('/wallet',luis)).body;assert.equal(w.identityApproved,true);assert.equal(w.profile,'INSTITUTO');
 const other=await reg('Pedro Pérez','47851236');
 const mismatch=await ask(other,'IDENTITY','47851236');assert.equal(mismatch.status,'REJECTED');assert.match(mismatch.reason,/nombre/);
 const wrong=await reg('Luis Mendoza','47851236');assert.equal((await ask(wrong,'IDENTITY','12345678')).status,'REJECTED');
 const valeria=await reg('Valeria Chávez Gutiérrez','48765432');await ask(valeria,'IDENTITY','48765432');
 assert.match((await ask(valeria,'UNIVERSITARIO','20220877')).reason,/vencida/);
 const jorge=await reg('Jorge Luis Castillo Núñez','46543210');await ask(jorge,'IDENTITY','46543210');
 assert.equal((await ask(jorge,'CONADIS','CON-0101544')).status,'REJECTED');
 const maria=await reg('María del Carmen Flores Paredes','43218765');await ask(maria,'IDENTITY','43218765');
 assert.equal((await ask(maria,'CONADIS','CON-0098812')).status,'APPROVED');assert.equal((await request('/wallet',maria)).body.profile,'CONADIS');
 const unknown=await reg('Persona sin padrón','11112222');assert.equal((await ask(unknown,'IDENTITY','11112222')).status,'PENDING');
});

test('Cuentas de demostración listas para presentar',async()=>{
 const rosa=await request('/auth/login','',{email:'rosa@moviwallet.test',password:'MoviPasajero-2026'});assert.equal(rosa.code,201);
 const w=(await request('/wallet',rosa.body.token)).body;assert.equal(w.identityApproved,true);assert.equal(w.profile,'UNIVERSITARIO');assert.equal(w.wallet.balance,2000);
 const carlos=await request('/auth/login','',{email:'carlos@moviwallet.test',password:'MoviPasajero-2026'});assert.equal((await request('/wallet',carlos.body.token)).body.profile,'PNP');
});

// Pasajero listo para pagar, creado directo en la base para no consumir el límite de /auth.
async function readyDirect(){
 const id=randomUUID(),token=randomUUID().replace(/-/g,''),email=id+'@example.test';
 await pool.query(`INSERT INTO ${schema}.users(id,email,name,document,password_hash,role) VALUES($1,$2,'Persona adelanto','00000000','x','USER')`,[id,email]);
 await pool.query(`INSERT INTO ${schema}.wallets(user_id) VALUES($1)`,[id]);
 await pool.query(`INSERT INTO ${schema}.sessions VALUES($1,$2,now()+interval '1 hour')`,[createHash('sha256').update(token).digest('hex'),id]);
 await approve(await apply(token));
 const keys=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
 const r=await request('/credentials',token,{publicKey:keys.publicKey.export({type:'spki',format:'der'}).toString('base64')});assert.equal(r.code,201);
 return {token,user:{id,email},keys,credential:r.body.id as string};
}
const card=(number:string)=>({number,expMonth:12,expYear:30,cvv:'123',holder:'Persona Adelanto'});

test('Pasaje de emergencia: tarjeta, límite de S/ 10 y pago con la recarga',async()=>{
 const u=await readyDirect();
 assert.equal((await tap(u)).body.status,'INSUFFICIENT');
 assert.equal((await request('/cards',u.token,card('4242424242424241'))).code,400);
 assert.equal((await request('/cards',u.token,card('4111111111111111'))).code,422);
 const linked=await request('/cards',u.token,card('4242 4242 4242 4242'));assert.equal(linked.code,201);assert.equal(linked.body.last4,'4242');
 const stored=(await pool.query(`SELECT * FROM ${schema}.cards WHERE user_id=$1`,[u.user.id])).rows[0];assert.ok(!JSON.stringify(stored).includes('4242424242424242'));
 const first=await tap(u);assert.equal(first.body.status,'APPROVED');const fare=first.body.entry.amount;assert.ok(fare>0);assert.equal(first.body.entry.advance,fare);
 let w=(await request('/wallet',u.token)).body;assert.equal(w.wallet.balance,0);assert.equal(w.advance.debt,fare);assert.equal(w.advance.available,1000-fare);assert.ok(w.advance.dueAt);
 assert.equal((await request('/transfers',u.token,{email:'rosa@moviwallet.test',amount:100},randomUUID())).code,409);
 assert.equal((await request('/cards/remove',u.token,{})).code,409);
 // Alterna lectores para evitar el bloqueo de toque repetido, hasta llegar al límite.
 let debt=fare,readers=[readerB,readerA],i=0,last;
 do{last=await tap(u,readers[i++%2]);if(last.body.status==='APPROVED')debt+=last.body.entry.advance}while(last.body.status==='APPROVED'&&i<20);
 assert.equal(last.body.status,'INSUFFICIENT');assert.ok(debt<=1000);
 assert.equal((await request('/wallet',u.token)).body.advance.debt,debt);
 const pay1=await topup(u.token,500);assert.equal(pay1.body.repaid,Math.min(500,debt));
 const rest=debt-Math.min(500,debt);
 const pay2=await topup(u.token,1000);assert.equal(pay2.body.repaid,rest);
 w=(await request('/wallet',u.token)).body;assert.equal(w.advance.debt,0);assert.equal(w.advance.dueAt,null);assert.equal(w.wallet.balance,1500-debt);
 assert.equal(w.entries[0].type,'REPAY');
});

test('Pasaje de emergencia: cobro a la tarjeta a las 72 horas y tarjeta rechazada',async()=>{
 const ok=await readyDirect();assert.equal((await request('/cards',ok.token,card('5555555555554444'))).code,201);
 await pool.query(`UPDATE ${schema}.wallets SET debt=300,debt_since=now()-interval '73 hours' WHERE user_id=$1`,[ok.user.id]);
 const w=(await request('/wallet',ok.token)).body;assert.equal(w.advance.debt,0);assert.equal(w.entries[0].type,'REPAY');assert.match(w.entries[0].peer,/Mastercard •••• 4444/);
 const bad=await readyDirect();assert.equal((await request('/cards',bad.token,card('4000000000000002'))).code,201);
 await pool.query(`UPDATE ${schema}.wallets SET debt=200,debt_since=now()-interval '73 hours' WHERE user_id=$1`,[bad.user.id]);
 const b=(await request('/wallet',bad.token)).body;assert.equal(b.advance.blocked,true);assert.equal(b.advance.available,0);
 assert.equal((await tap(bad)).body.status,'INSUFFICIENT');
 assert.equal((await request('/advance/pay',bad.token,{})).code,402);
 assert.equal((await topup(bad.token,500)).body.repaid,200);
 assert.equal((await request('/wallet',bad.token)).body.advance.blocked,false);
});

test('Recarga con tarjeta vinculada: monto libre, rechazo sin tocar el saldo',async()=>{
 const u=await readyDirect();
 assert.equal((await request('/topups',u.token,{amount:750,source:'CARD'},randomUUID())).code,409);
 assert.equal((await request('/cards',u.token,card('4000000000000002'))).code,201);
 const declined=await request('/topups',u.token,{amount:750,source:'CARD'},randomUUID());
 assert.equal(declined.body.status,'REJECTED');assert.equal(declined.body.reason,'CARD_DECLINED');
 assert.equal((await request('/wallet',u.token)).body.wallet.balance,0);
 assert.equal((await request('/cards',u.token,card('5555555555554444'))).code,201);
 const ok=await request('/topups',u.token,{amount:750,source:'CARD'},randomUUID());
 assert.equal(ok.body.status,'APPROVED');assert.equal(ok.body.entry.peer,'TARJETA Mastercard •••• 4444');
 assert.equal((await request('/wallet',u.token)).body.wallet.balance,750);
 assert.equal((await request('/topups',u.token,{amount:50},randomUUID())).code,400);
});

test('Pago desde el celular: firma con la llave del pasajero, sin lector',async()=>{
 const u=await readyDirect(),other=await readyDirect();
 await request('/topups',u.token,{amount:1000},randomUUID());
 assert.equal((await request('/pay/challenge',u.token,{operator:'C'})).code,400);
 const c=await request('/pay/challenge',u.token,{operator:'A'});assert.equal(c.code,201);assert.equal(c.body.operator,'A');
 const body={challengeId:c.body.id,credentialId:u.credential,signature:sign('sha256',Buffer.from(c.body.payload),u.keys.privateKey).toString('base64')};
 assert.equal((await request('/pay',other.token,{...body,credentialId:other.credential},randomUUID())).code,403);
 const paid=await request('/pay',u.token,body,randomUUID());assert.equal(paid.body.status,'APPROVED');assert.equal(paid.body.entry.operator_id,'A');
 assert.equal((await request('/pay',u.token,body,randomUUID())).code,409);
 assert.ok((await request('/wallet',u.token)).body.wallet.balance<1000);
});

test('Viajes sin conexión: firmados en el celular, se cobran una vez y el faltante pasa a pasaje de emergencia',async()=>{
 const u=await readyDirect();
 await request('/topups',u.token,{amount:500},randomUUID());
 const ticket=(operator:string,at:number)=>{const id=randomUUID();return {id,credentialId:u.credential,operator,at,signature:sign('sha256',Buffer.from(`MW-OFF|${id}|${u.credential}|${operator}|${at}`),u.keys.privateKey).toString('base64')}};
 const now=Date.now();
 const t1=ticket('A',now-600000),t2=ticket('B',now-300000),t3=ticket('A',now-60000),t4=ticket('B',now-1000);
 const bad={...ticket('A',now),signature:t1.signature};
 const r=await request('/pay/offline',u.token,{tickets:[t2,t1,bad]});assert.equal(r.code,201);
 const byId=Object.fromEntries(r.body.results.map((x:any)=>[x.id,x]));
 assert.equal(byId[t1.id].status,'APPROVED');assert.equal(byId[t2.id].status,'APPROVED');assert.equal(byId[bad.id].status,'INVALID');
 assert.ok(byId[t2.id].entry.transfer_discount>0);assert.equal(byId[t1.id].entry.peer,'SIN CONEXION');
 const again=await request('/pay/offline',u.token,{tickets:[t1]});assert.equal(again.body.results[0].entry.id,byId[t1.id].entry.id);
 await request('/pay/offline',u.token,{tickets:[t3,t4]});
 const w=(await request('/wallet',u.token)).body;assert.equal(w.wallet.balance,0);assert.ok(w.advance.debt>0);
});

test('Padrones desde el panel: alta, revalidación de pendientes y baja',async()=>{
 const r=await request('/auth/register','',{name:'Milagros Sofía Paz León',document:'72345618',email:randomUUID()+'@example.test',password:'Laboratorio-Prueba-123'});assert.equal(r.code,201);const t=r.body.token;
 const ask=async(kind:string,documentRef:string)=>(await request('/applications',t,{kind,documentRef,evidence:'Solicitud desde la prueba del panel'})).body;
 assert.equal((await ask('IDENTITY','72345618')).status,'PENDING');
 assert.equal((await request('/admin/registry/identidad',t,{dni:'72345618',nombres:'X',apellido_paterno:'Y',apellido_materno:'Z',nacimiento:'2000-01-01'})).code,403);
 assert.equal((await request('/admin/registry/identidad',admin,{dni:'123',nombres:'Milagros',apellido_paterno:'Paz',apellido_materno:'León',nacimiento:'2002-05-01'})).code,400);
 const add=await request('/admin/registry/identidad',admin,{dni:'72345618',nombres:'Milagros Sofía',apellido_paterno:'Paz',apellido_materno:'León',nacimiento:'2002-05-01'});
 assert.equal(add.code,201,JSON.stringify(add.body));assert.equal(add.body.revalidated,1);
 assert.equal((await request('/wallet',t)).body.identityApproved,true);
 const vence=new Date(Date.now()+200*86400000).toISOString().slice(0,10);
 assert.equal((await ask('UNIVERSITARIO','2024-0099')).status,'PENDING');
 const st=await request('/admin/registry/estudiantes',admin,{dni:'72345618',nivel:'UNIVERSITARIO',institucion:'Universidad Nacional Federico Villarreal',codigo:'2024-0099',vence});
 assert.equal(st.body.revalidated,1);assert.equal((await request('/wallet',t)).body.profile,'UNIVERSITARIO');
 assert.equal((await request('/admin/registry/conadis',admin,{dni:'72345618',carne:'CON-1',grado:'SEVERA',vence})).code,201);
 assert.equal((await ask('CONADIS','CON-1')).status,'APPROVED');
 const reg=(await request('/admin/registry',admin)).body;assert.ok(reg.estudiantes.some((x:any)=>x.dni==='72345618'));
 assert.equal((await request('/admin/registry/estudiantes/remove',admin,{dni:'72345618'})).code,400);
 assert.equal((await request('/admin/registry/estudiantes/remove',admin,{dni:'72345618',nivel:'UNIVERSITARIO'})).code,201);
 assert.equal((await request('/admin/registry/pnp/remove',admin,{dni:'72345618'})).code,404);
});

test('Cambiar contraseña con la sesión abierta: pide la actual y cierra las otras sesiones',async()=>{
 const email=randomUUID()+'@example.test';const old='Laboratorio-Prueba-123',neu='Nueva-Clave-Segura-2026';
 // Cuenta y sesiones creadas en la base para no consumir el límite de intentos de /auth.
 const id=randomUUID(),salt=randomBytes(16).toString('hex');
 await pool.query(`INSERT INTO ${schema}.users(id,email,name,document,password_hash,role) VALUES($1,$2,'Persona ficticia','00000000',$3,'USER')`,[id,email,salt+':'+scryptSync(old,salt,64).toString('hex')]);
 await pool.query(`INSERT INTO ${schema}.wallets(user_id) VALUES($1)`,[id]);
 const session=async()=>{const token=randomUUID().replace(/-/g,'');await pool.query(`INSERT INTO ${schema}.sessions VALUES($1,$2,now()+interval '1 hour')`,[createHash('sha256').update(token).digest('hex'),id]);return token};
 const t=await session(),other=await session();
 assert.equal((await request('/auth/password',t,{current:'incorrecta-123456',password:neu})).code,403);
 assert.equal((await request('/auth/password',t,{current:old,password:'corta'})).code,400);
 assert.equal((await request('/auth/password',t,{current:old,password:old})).code,400);
 assert.equal((await request('/auth/password',t,{current:old,password:neu})).code,201);
 assert.equal((await request('/wallet',t)).code,200);assert.equal((await request('/wallet',other)).code,401);
 const row=(await pool.query(`SELECT password_hash FROM ${schema}.users WHERE id=$1`,[id])).rows[0].password_hash.split(':');
 assert.equal(scryptSync(neu,row[0],64).toString('hex'),row[1]);
});

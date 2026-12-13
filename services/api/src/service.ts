import {fareAt,jpeg} from './features';
import {ADVANCE_SCHEMA,advanceFor,advanceInfo,repayFromTopup,settleOverdue} from './advance';
import {DEMO,REGISTRY_FORMS,TABLE,type RegistryName,seedPassengers,seedRegistry,verify as checkRegistry} from './registry';
import { Injectable, HttpException, OnModuleInit, OnModuleDestroy } from '@nestjs/common';
import { Pool, PoolClient } from 'pg';
import { createHash, randomBytes, randomUUID, scrypt, timingSafeEqual, createPublicKey, verify } from 'node:crypto';
import { promisify } from 'node:util';
import { readFile } from 'node:fs/promises';
import { resolve } from 'node:path';
import { z } from 'zod';
const derive=promisify(scrypt);
export const fail=(status:number,message:string):never=>{throw new HttpException({message},status)};
export const digest=(s:string)=>createHash('sha256').update(s).digest('hex');
const email=z.string().trim().email().max(180).transform(s=>s.toLowerCase());
const password=z.string().min(12).max(128);
const uuid=z.string().uuid();
const requestKey=z.string().min(16).max(100).regex(/^[a-zA-Z0-9_-]+$/);
export type Actor={id:string;email:string;name:string;role:string;operator_id:string|null};
export async function hashPassword(pass:string){const salt=randomBytes(16).toString('hex');const key=await derive(pass,salt,64) as Buffer;return salt+':'+key.toString('hex')}
async function matches(pass:string,hash:string){const [salt,hex]=hash.split(':');const key=await derive(pass,salt,64) as Buffer;return timingSafeEqual(key,Buffer.from(hex,'hex'))}
@Injectable()
export class WalletService implements OnModuleInit,OnModuleDestroy {
 // Supabase exige TLS. DATABASE_CA (certificado de Supabase en PEM) verifica el servidor; sin él, DATABASE_SSL=require cifra sin verificar.
 readonly db=new Pool({connectionString:process.env.DATABASE_URL,max:Number(process.env.DB_POOL_MAX??10),
  ssl:process.env.DATABASE_CA?{ca:process.env.DATABASE_CA.replace(/\\n/g,'\n')}:process.env.DATABASE_SSL==='require'?{rejectUnauthorized:false}:undefined});
 // DB_SCHEMA guarda las tablas fuera de "public": en Supabase, "public" se publica en su API de datos.
 private readonly schema=z.string().regex(/^[a-z_][a-z0-9_]{0,40}$/).optional().parse(process.env.DB_SCHEMA||undefined);
 async onModuleInit(){
  if(!process.env.DATABASE_URL)throw Error('DATABASE_URL requerido');
  if(this.schema){
   // Se registra antes de la primera consulta: cada conexión nueva usa el esquema (PostgreSQL acepta fijarlo aunque aún no exista).
   this.db.on('connect',c=>{c.query('SET search_path TO '+this.schema).catch(()=>{})});
   await this.db.query('CREATE SCHEMA IF NOT EXISTS '+this.schema);
  }
  await this.db.query(await readFile(resolve(__dirname,'../src/schema.sql'),'utf8'));
  await this.db.query(ADVANCE_SCHEMA);
  await seedRegistry(this.db);
  for(const [email,name,role,op,pass] of [
   [process.env.ADMIN_EMAIL||DEMO.admin.email,'Administración MoviWallet','ADMIN',null,process.env.ADMIN_PASSWORD||DEMO.admin.password],
   [DEMO.readerA.email,'Validador Corredor','READER','A',process.env.READER_A_PASSWORD||DEMO.readerA.password],
   [DEMO.readerB.email,'Validador Tren','READER','B',process.env.READER_B_PASSWORD||DEMO.readerB.password]
  ]){
   await this.db.query('INSERT INTO users(id,email,name,document,password_hash,role,operator_id) VALUES($1,$2,$3,$4,$5,$6,$7) ON CONFLICT(email) DO UPDATE SET password_hash=excluded.password_hash,name=excluded.name',[randomUUID(),email,name,'DEMO',await hashPassword(pass!),role,op]);
  }
  if(process.env.DEMO_ACCOUNTS!=='false')await seedPassengers(this.db,hashPassword);
  // Cada minuto cobra a la tarjeta los pasajes de emergencia con más de 72 horas.
  this.timer=setInterval(()=>this.settle().catch(e=>console.error('Cobro de adelantos',e instanceof Error?e.message:e)),60000);this.timer.unref();
 }
 private timer?:NodeJS.Timeout;
 settle(userId?:string){return settleOverdue(this.db,fn=>this.transaction(fn),(c,a,b,t,d)=>this.audit(c,a,b,t,d),userId)}
 async onModuleDestroy(){if(this.timer)clearInterval(this.timer);await this.db.end()}
 async actor(header:string|undefined,roles?:string[]):Promise<Actor>{
  const token=header?.startsWith('Bearer ')?header.slice(7):'';
  const {rows}=await this.db.query('SELECT u.id,u.email,u.name,u.role,u.operator_id FROM sessions s JOIN users u ON u.id=s.user_id WHERE s.token_hash=$1 AND s.expires_at>now()',[digest(token)]);
  const user=rows[0];if(!user)fail(401,'Sesión inválida o vencida');if(roles&&!roles.includes(user.role))fail(403,'Acceso no autorizado');return user;
 }
 async register(raw:unknown){const b=z.object({email,password,name:z.string().trim().min(2).max(100),document:z.string().regex(/^\d{8}$/)}).strict().parse(raw);const id=randomUUID();
  try{await this.transaction(async c=>{await c.query('INSERT INTO users(id,email,name,document,password_hash,role) VALUES($1,$2,$3,$4,$5,$6)',[id,b.email,b.name,b.document,await hashPassword(b.password),'USER']);await c.query('INSERT INTO wallets(user_id) VALUES($1)',[id]);})}catch(e:any){if(e.code==='23505')fail(409,'El correo ya está registrado');throw e}
  return this.login({email:b.email,password:b.password});
 }
 async login(raw:unknown){const b=z.object({email,password:z.string().max(128)}).strict().parse(raw);const {rows}=await this.db.query('SELECT * FROM users WHERE email=$1',[b.email]);
  // Ejecutar scrypt incluso para correos desconocidos reduce diferencias de tiempo.
  const hash=rows[0]?.password_hash??('0'.repeat(32)+':'+ '0'.repeat(128));if(!await matches(b.password,hash)||!rows[0])fail(401,'Correo o contraseña incorrectos');
  const token=randomBytes(32).toString('hex');await this.db.query("INSERT INTO sessions VALUES($1,$2,now()+interval '8 hours')",[digest(token),rows[0].id]);
  return {token,user:{id:rows[0].id,email:rows[0].email,name:rows[0].name,role:rows[0].role,operator:rows[0].operator_id}};
 }
 /** Cambio de contraseña con la sesión abierta: pide la actual y cierra las demás sesiones (este celular sigue dentro y vinculado). */
 async changePassword(a:Actor,header:string,raw:unknown){const b=z.object({current:z.string().max(128),password}).strict().parse(raw);
  if(b.current===b.password)fail(400,'La contraseña nueva debe ser distinta de la actual');
  return this.transaction(async c=>{const row=(await c.query('SELECT password_hash FROM users WHERE id=$1 FOR UPDATE',[a.id])).rows[0];
   if(!row||!await matches(b.current,row.password_hash))fail(403,'La contraseña actual no es correcta');
   await c.query('UPDATE users SET password_hash=$2 WHERE id=$1',[a.id,await hashPassword(b.password)]);
   await c.query('DELETE FROM sessions WHERE user_id=$1 AND token_hash<>$2',[a.id,digest(header.slice(7))]);
   await this.audit(c,a.id,'PASSWORD_CHANGE',a.id,'Cambió su contraseña desde la app');return {ok:true}});
 }
 async logout(header:string){await this.db.query('DELETE FROM sessions WHERE token_hash=$1',[digest(header.slice(7))]);return {ok:true}}
 async transaction<T>(fn:(c:PoolClient)=>Promise<T>):Promise<T>{const c=await this.db.connect();try{await c.query('BEGIN');const result=await fn(c);await c.query('COMMIT');return result}catch(e){await c.query('ROLLBACK');throw e}finally{c.release()}}
 async identity(c:PoolClient|Pool,id:string){return (await c.query("SELECT id FROM applications WHERE user_id=$1 AND kind='IDENTITY' AND status='APPROVED' AND expires_at>now()",[id])).rowCount!>0}
 async profile(c:PoolClient|Pool,id:string){if(!await this.identity(c,id))return 'NORMAL';return (await c.query("SELECT kind FROM applications WHERE user_id=$1 AND kind<>'IDENTITY' AND status='APPROVED' AND expires_at>now() ORDER BY CASE WHEN kind IN ('PNP','CONADIS') THEN 0 ELSE 1 END,created_at DESC LIMIT 1",[id])).rows[0]?.kind??'NORMAL'}
 async wallet(a:Actor){await this.settle(a.id);const w=(await this.db.query('SELECT * FROM wallets WHERE user_id=$1',[a.id])).rows[0];if(!w)fail(404,'Billetera no encontrada');return {advance:await advanceInfo(this.db,w),name:a.name,...(await this.db.query("SELECT verified,document FROM users WHERE id=$1",[a.id])).rows[0],pricing:(await this.db.query("SELECT * FROM pricing")).rows[0],wallet:w,profile:await this.profile(this.db,a.id),identityApproved:await this.identity(this.db,a.id),entries:(await this.db.query('SELECT * FROM entries WHERE user_id=$1 ORDER BY created_at DESC,id DESC LIMIT 200',[a.id])).rows,applications:(await this.db.query("SELECT *,CASE WHEN status='APPROVED' AND expires_at<=now() THEN 'EXPIRED' ELSE status END AS effective_status FROM applications WHERE user_id=$1 ORDER BY created_at DESC",[a.id])).rows,credentials:(await this.db.query('SELECT id,revoked,created_at FROM credentials WHERE user_id=$1',[a.id])).rows}}
 async apply(a:Actor,raw:unknown){const b=z.object({kind:z.enum(['IDENTITY','UNIVERSITARIO','INSTITUTO','ESCOLAR','PNP','CONADIS']),documentRef:z.string().trim().min(3).max(100),documentPhoto:z.string().max(1100000).optional(),portrait:z.string().max(1100000).optional(),evidence:z.string().trim().min(10).max(1000)}).strict().parse(raw);
  if(b.kind!=='IDENTITY'&&!await this.identity(this.db,a.id))fail(409,'Primero confirma tu identidad');
  const id=randomUUID();const photos=await Promise.all((['documentPhoto','portrait'] as const).filter(k=>b[k]).map(async k=>[k,await jpeg(b[k]!)]));
  // Consulta inmediata a los padrones; si la persona no figura, queda para revisión manual.
  const owner=(await this.db.query('SELECT document,name FROM users WHERE id=$1',[a.id])).rows[0];
  const v=await checkRegistry(this.db,owner,b.kind,b.documentRef);
  try{await this.transaction(async c=>{
   if(v.status==='APPROVED')await c.query("UPDATE applications SET status='REVOKED' WHERE user_id=$1 AND kind=$2 AND status='APPROVED'",[a.id,b.kind]);
   await c.query('INSERT INTO applications(id,user_id,kind,document_ref,evidence,status,provider,reason,expires_at,reviewed_at) VALUES($1,$2,$3,$4,$5,$6,$7,$8,$9,CASE WHEN $6<>\'PENDING\' THEN now() END)',[id,a.id,b.kind,b.documentRef,b.evidence,v.status,v.provider,v.status==='PENDING'?null:v.reason,v.expiresAt]);
   for(const [k,img] of photos)await c.query('INSERT INTO attachments VALUES($1,$2,$3)',[id,k,img]);
   if(v.status!=='PENDING')await this.audit(c,a.id,'AUTO_'+v.status,id,v.reason??'');
  });}catch(e:any){if(e.code==='23505')fail(409,'Ya existe una solicitud pendiente de este tipo');throw e}
  return {id,status:v.status,provider:v.provider,reason:v.status==='PENDING'?null:v.reason};
 }
 /** Alta o actualización de una persona en un padrón. Las solicitudes pendientes de ese DNI se vuelven a consultar al instante. */
 async registryAdd(a:Actor,name:string,raw:unknown){
  const kind=z.enum(['identidad','estudiantes','pnp','conadis']).parse(name) as RegistryName;const form=REGISTRY_FORMS[kind];const b:any=form.schema.parse(raw);
  return this.transaction(async c=>{
   await c.query(form.sql,form.values(b));
   await this.audit(c,a.id,'REGISTRY_ADD',b.dni,'Padrón '+kind+(b.nivel?' ('+b.nivel.toLowerCase()+')':''));
   return {ok:true,revalidated:await this.revalidate(c,a,b.dni,[...form.kinds])};
  });
 }
 async registryRemove(a:Actor,name:string,raw:unknown){
  const kind=z.enum(['identidad','estudiantes','pnp','conadis']).parse(name) as RegistryName;
  const b=z.object({dni:z.string().regex(/^\d{8}$/),nivel:z.enum(['UNIVERSITARIO','INSTITUTO','ESCOLAR']).optional()}).strict().parse(raw);
  if(kind==='estudiantes'&&!b.nivel)fail(400,'Indica el nivel');
  return this.transaction(async c=>{
   const r=kind==='estudiantes'?await c.query('DELETE FROM padron_estudiantes WHERE dni=$1 AND nivel=$2',[b.dni,b.nivel]):await c.query('DELETE FROM '+TABLE[kind]+' WHERE dni=$1',[b.dni]);
   if(!r.rowCount)fail(404,'Esa persona no está en el padrón');
   await this.audit(c,a.id,'REGISTRY_REMOVE',b.dni,'Padrón '+kind+(b.nivel?' ('+b.nivel.toLowerCase()+')':''));
   return {ok:true};
  });
 }
 /** Vuelve a consultar los padrones para las solicitudes pendientes de un DNI y las decide si ya hay datos. */
 private async revalidate(c:PoolClient,a:Actor,dni:string,kinds:string[]){
  const rows=(await c.query("SELECT ap.*,u.document,u.name FROM applications ap JOIN users u ON u.id=ap.user_id WHERE u.document=$1 AND ap.status='PENDING' AND ap.kind=ANY($2) ORDER BY ap.kind='IDENTITY' DESC,ap.created_at FOR UPDATE OF ap",[dni,kinds])).rows;
  let n=0;
  for(const row of rows){
   if(row.kind!=='IDENTITY'&&!await this.identity(c,row.user_id))continue;
   const v=await checkRegistry(c,{document:row.document,name:row.name},row.kind,row.document_ref);
   if(v.status!=='APPROVED')continue; // un rechazo lo decide el equipo, no el alta
   await c.query("UPDATE applications SET status='REVOKED' WHERE user_id=$1 AND kind=$2 AND status='APPROVED'",[row.user_id,row.kind]);
   await c.query('UPDATE applications SET status=$2,provider=$3,reason=$4,expires_at=$5,reviewed_at=now() WHERE id=$1',[row.id,v.status,v.provider,v.reason,v.expiresAt]);
   await this.audit(c,a.id,'AUTO_'+v.status,row.id,v.reason??'');n++;
  }
  return n;
 }
 async review(a:Actor,id:string,raw:unknown){uuid.parse(id);const b=z.object({status:z.enum(['APPROVED','REJECTED','REVOKED']),reason:z.string().trim().min(5).max(500),expiresAt:z.string().datetime().optional()}).strict().parse(raw);
  if(b.status==='APPROVED'&&(!b.expiresAt||Date.parse(b.expiresAt)<=Date.now()||Date.parse(b.expiresAt)>Date.now()+366*86400000))fail(400,'Vigencia futura de hasta un año requerida');
  return this.transaction(async c=>{const initial=(await c.query('SELECT user_id FROM applications WHERE id=$1',[id])).rows[0];if(!initial)fail(404,'Solicitud no encontrada');
   await c.query('SELECT user_id FROM wallets WHERE user_id=$1 FOR UPDATE',[initial.user_id]);const row=(await c.query('SELECT * FROM applications WHERE id=$1 FOR UPDATE',[id])).rows[0];
   if(row.user_id===a.id)fail(403,'No puedes revisar tu propia solicitud');if(b.status==='REVOKED'?row.status!=='APPROVED':row.status!=='PENDING')fail(409,'Transición de estado no válida');
   if(b.status==='APPROVED'&&row.kind!=='IDENTITY'&&!await this.identity(c,row.user_id))fail(409,'La identidad debe estar vigente');
   if(b.status==='APPROVED')await c.query("UPDATE applications SET status='REVOKED' WHERE user_id=$1 AND kind=$2 AND status='APPROVED'",[row.user_id,row.kind]);
   await c.query("UPDATE applications SET status=$2,reason=$3,reviewed_by=$4,reviewed_at=now(),expires_at=$5,provider=CASE WHEN $2='REVOKED' THEN provider ELSE 'MANUAL' END WHERE id=$1",[id,b.status,b.reason,a.id,b.expiresAt??null]);
   await this.audit(c,a.id,'REVIEW_'+b.status,id,b.reason);return {ok:true,provider:'MANUAL'};
  });
 }
 async audit(c:PoolClient,actor:string,action:string,target:string,detail:string){await c.query('INSERT INTO audit(actor_id,action,target_id,detail) VALUES($1,$2,$3,$4)',[actor,action,target,detail])}
 async credential(a:Actor,raw:unknown){const b=z.object({publicKey:z.string().min(50).max(2048)}).strict().parse(raw);let key;try{key=createPublicKey({key:Buffer.from(b.publicKey,'base64'),type:'spki',format:'der'})}catch{fail(400,'Clave pública inválida')}
  if(key!.asymmetricKeyType!=='ec'||key!.asymmetricKeyDetails?.namedCurve!=='prime256v1')fail(400,'Se requiere EC P-256');
  return this.transaction(async c=>{await c.query('SELECT user_id FROM wallets WHERE user_id=$1 FOR UPDATE',[a.id]);if(!await this.identity(c,a.id))fail(403,'Confirma tu identidad para vincular este celular');
   await c.query('UPDATE credentials SET revoked=true WHERE user_id=$1',[a.id]);const id=randomUUID();await c.query('INSERT INTO credentials(id,user_id,public_key) VALUES($1,$2,$3)',[id,a.id,b.publicKey]);await this.audit(c,a.id,'BIND_DEVICE',id,'Nueva clave pública; credenciales anteriores revocadas');return {id};});
 }
 async revoke(a:Actor,id:string){uuid.parse(id);return this.transaction(async c=>{const row=(await c.query('SELECT user_id FROM credentials WHERE id=$1',[id])).rows[0];if(!row)fail(404,'Credencial no encontrada');if(a.role!=='ADMIN'&&a.id!==row.user_id)fail(403,'Acceso no autorizado');await c.query('SELECT user_id FROM wallets WHERE user_id=$1 FOR UPDATE',[row.user_id]);await c.query('UPDATE credentials SET revoked=true WHERE id=$1',[id]);await this.audit(c,a.id,'REVOKE_CREDENTIAL',id,'Revocación solicitada');return {ok:true}})}
 async challenge(a:Actor){if(!a.operator_id)fail(403,'Lector sin operador');const id=randomUUID(),expires=Date.now()+30000;const payload=`MW1|${id}|${randomBytes(16).toString('hex')}|${a.operator_id}|${expires}`;await this.db.query('INSERT INTO challenges(id,reader_id,operator_id,payload,expires_at) VALUES($1,$2,$3,$4,$5)',[id,a.id,a.operator_id,payload,new Date(expires)]);return {id,payload,expiresAt:expires,operator:a.operator_id}}
 async previous(c:PoolClient,id:string,key:string,fingerprint:string){const row=(await c.query('SELECT * FROM operations WHERE user_id=$1 AND key=$2',[id,key])).rows[0];if(row&&row.fingerprint!==fingerprint)fail(409,'La clave de idempotencia ya corresponde a otra operación');return row?.result}
 async saveOperation(c:PoolClient,id:string,key:string,fingerprint:string,result:unknown){await c.query('INSERT INTO operations(user_id,key,fingerprint,result) VALUES($1,$2,$3,$4)',[id,key,fingerprint,JSON.stringify(result)]);return result}
 async topup(a:Actor,key:string,raw:unknown){requestKey.parse(key);const b=z.object({amount:z.number().int().min(100).max(50000),source:z.enum(['CARD']).optional(),scenario:z.enum(['SUCCESS','REJECTED','TIMEOUT']).default('SUCCESS')}).strict().parse(raw);const fp=digest('topup:'+JSON.stringify(b));let fresh=false;
  const result=await this.transaction(async c=>{const w=(await c.query('SELECT * FROM wallets WHERE user_id=$1 FOR UPDATE',[a.id])).rows[0];if(!w)fail(404,'Billetera no encontrada');const previous=await this.previous(c,a.id,key,fp);if(previous)return previous;fresh=true;
   if(b.scenario==='REJECTED')return this.saveOperation(c,a.id,key,fp,{status:'REJECTED'});
   // Recarga con la tarjeta vinculada: la pasarela aprueba o rechaza antes de tocar el saldo.
   let peer:string|null=null;
   if(b.source==='CARD'){const card=(await c.query('SELECT * FROM cards WHERE user_id=$1',[a.id])).rows[0];if(!card)fail(409,'Vincula una tarjeta para recargar');
    if(card.outcome==='DECLINE')return this.saveOperation(c,a.id,key,fp,{status:'REJECTED',reason:'CARD_DECLINED'});peer='TARJETA '+card.brand+' •••• '+card.last4}
   const balance=w.balance+b.amount;if(balance>1000000)fail(409,'Tu saldo no puede pasar de S/ 10,000');await c.query('UPDATE wallets SET balance=$2 WHERE user_id=$1',[a.id,balance]);
   const profile=await this.profile(c,a.id);const entry=(await c.query("INSERT INTO entries(id,user_id,type,amount,balance_after,profile,peer) VALUES($1,$2,'TOPUP',$3,$4,$5,$6) RETURNING *",[randomUUID(),a.id,b.amount,balance,profile,peer])).rows[0];
   const repaid=await repayFromTopup(c,w,balance,profile);return this.saveOperation(c,a.id,key,fp,{status:'APPROVED',entry,repaid:repaid.paid,balance:repaid.balance});});
  if(b.scenario==='TIMEOUT'&&fresh)fail(504,'Respuesta simulada perdida. Reintenta con la misma clave para consultar el resultado.');return result;
 }
 /**
  * Cobra un viaje con las reglas de tarifa, transbordo y pasaje de emergencia.
  * offline=true: viaje pagado sin conexión que ya se aprobó en el celular; si el saldo real
  * no alcanza, la diferencia queda como pasaje de emergencia y se paga con la próxima recarga.
  */
 async chargeTrip(c:PoolClient,userId:string,w:any,op:string,now:number,offline:boolean):Promise<Record<string,unknown>>{
  if(w.last_operator===op&&w.last_tap&&Math.abs(now-w.last_tap.getTime())<30000)return {status:'REPEATED'};
  const profile=await this.profile(c,userId),pricing=(await c.query('SELECT * FROM pricing')).rows[0],base=op==='A'?pricing.a:pricing.b;const fare=fareAt(profile,base,pricing,now);
  const since=w.window_start?now-w.window_start.getTime():-1;const active=since>=0&&since<7200000;const discount=active&&!w.discount_used&&w.origin_operator!==op&&fare>0?Math.min(50,fare):0;const amount=fare-discount;
  let advance=await advanceFor(c,w,amount);
  if(advance===null){if(!offline)return {status:'INSUFFICIENT',required:amount,balance:w.balance};advance=Math.max(0,amount-w.balance)}
  const balance=w.balance-(amount-advance);
  await c.query('UPDATE wallets SET balance=$2,window_start=$3,origin_operator=$4,discount_used=$5,last_tap=$6,last_operator=$7,debt=debt+$8,debt_since=CASE WHEN $8>0 THEN COALESCE(debt_since,now()) ELSE debt_since END WHERE user_id=$1',[userId,balance,active||amount===0?w.window_start:new Date(now),active||amount===0?w.origin_operator:op,active?(w.discount_used||discount>0):false,new Date(now),op,advance]);
  const entry=(await c.query("INSERT INTO entries(id,user_id,type,amount,balance_after,operator_id,profile,base,profile_discount,transfer_discount,advance,peer,created_at) VALUES($1,$2,'TRIP',$3,$4,$5,$6,$7,$8,$9,$10,$11,$12) RETURNING *",[randomUUID(),userId,amount,balance,op,profile,base,base-fare,discount,advance,offline?'SIN CONEXION':null,new Date(now)])).rows[0];
  return {status:'APPROVED',entry};
 }
 /** Viajes pagados sin conexión: cada uno va firmado por la llave del celular y se cobra una sola vez, en orden. */
 async syncOffline(a:Actor,raw:unknown){
  const b=z.object({tickets:z.array(z.object({id:uuid,credentialId:uuid,operator:z.enum(['A','B']),at:z.number().int().positive(),signature:z.string().min(40).max(300)}).strict()).min(1).max(200)}).strict().parse(raw);
  const results=[];
  for(const t of [...b.tickets].sort((x,y)=>x.at-y.at)){
   results.push(await this.transaction(async c=>{
    const cred=(await c.query('SELECT * FROM credentials WHERE id=$1 AND user_id=$2',[t.credentialId,a.id])).rows[0];if(!cred)return {id:t.id,status:'INVALID'};
    const publicKey=createPublicKey({key:Buffer.from(cred.public_key,'base64'),format:'der',type:'spki'});
    if(!verify('sha256',Buffer.from(`MW-OFF|${t.id}|${t.credentialId}|${t.operator}|${t.at}`),publicKey,Buffer.from(t.signature,'base64')))return {id:t.id,status:'INVALID'};
    if(t.at>Date.now()+300000)return {id:t.id,status:'INVALID'};
    const w=(await c.query('SELECT * FROM wallets WHERE user_id=$1 FOR UPDATE',[a.id])).rows[0];
    const fp=digest('offline:'+JSON.stringify(t));const previous=await this.previous(c,a.id,'off-'+t.id,fp);if(previous)return {id:t.id,...(previous as object)};
    const result=await this.chargeTrip(c,a.id,w,t.operator,t.at,true);await this.saveOperation(c,a.id,'off-'+t.id,fp,result);return {id:t.id,...result};
   }));
  }
  return {results};
 }
 /** Validador del bus de una empresa: la cuenta de lector de ese operador. */
 async validator(operator:string):Promise<Actor>{const op=z.enum(['A','B']).parse(operator);const r=(await this.db.query("SELECT id,email,name,role,operator_id FROM users WHERE role='READER' AND operator_id=$1 ORDER BY created_at LIMIT 1",[op])).rows[0];if(!r)fail(503,(op==='A'?'El Corredor':'El Tren')+' no tiene validador disponible');return r}
 /** Pago desde el celular: el validador del bus emite el desafío y el pasajero lo firma con su llave protegida por huella o PIN. */
 async payChallenge(a:Actor,raw:unknown){const b=z.object({operator:z.enum(['A','B'])}).strict().parse(raw);if(!(await this.db.query('SELECT 1 FROM credentials WHERE user_id=$1 AND NOT revoked',[a.id])).rowCount)fail(409,'Primero vincula este celular');return this.challenge(await this.validator(b.operator))}
 async pay(a:Actor,key:string,raw:unknown){const b=z.object({challengeId:uuid,credentialId:uuid,signature:z.string().min(40).max(300)}).strict().parse(raw);
  const cred=(await this.db.query('SELECT user_id FROM credentials WHERE id=$1',[b.credentialId])).rows[0];if(!cred||cred.user_id!==a.id)fail(403,'Credencial inválida');
  const ch=(await this.db.query('SELECT reader_id FROM challenges WHERE id=$1',[b.challengeId])).rows[0];if(!ch)fail(403,'Desafío inválido');
  const reader=(await this.db.query('SELECT id,email,name,role,operator_id FROM users WHERE id=$1',[ch.reader_id])).rows[0];
  return this.tap(reader,key,b)}
 async tap(reader:Actor,key:string,raw:unknown){requestKey.parse(key);const b=z.object({challengeId:uuid,credentialId:uuid,signature:z.string().min(40).max(300)}).strict().parse(raw);
  // El reintento exacto devuelve el resultado confirmado; los cobros nuevos validan firma, vigencia y revocación.
  return this.transaction(async c=>{const cred0=(await c.query('SELECT user_id FROM credentials WHERE id=$1',[b.credentialId])).rows[0];if(!cred0)fail(403,'Credencial inválida');
   const w=(await c.query('SELECT * FROM wallets WHERE user_id=$1 FOR UPDATE',[cred0.user_id])).rows[0];const cred=(await c.query('SELECT * FROM credentials WHERE id=$1',[b.credentialId])).rows[0];
   const challenge=(await c.query('SELECT * FROM challenges WHERE id=$1 FOR UPDATE',[b.challengeId])).rows[0];if(!challenge||challenge.reader_id!==reader.id)fail(403,'Desafío inválido para este lector');
   const fp=digest(JSON.stringify({reader:reader.id,...b}));const previous=await this.previous(c,cred.user_id,key,fp);if(previous)return previous;
   if(cred.revoked||!await this.identity(c,cred.user_id))fail(403,'Credencial revocada o identidad vencida');if(challenge.consumed||challenge.expires_at.getTime()<=Date.now())fail(409,'Desafío utilizado o vencido');
   const publicKey=createPublicKey({key:Buffer.from(cred.public_key,'base64'),format:'der',type:'spki'});if(!verify('sha256',Buffer.from(challenge.payload),publicKey,Buffer.from(b.signature,'base64')))fail(403,'Firma inválida');
   await c.query('UPDATE challenges SET consumed=true WHERE id=$1',[challenge.id]);const now=Date.now(),op=challenge.operator_id;
   return this.saveOperation(c,cred.user_id,key,fp,await this.chargeTrip(c,cred.user_id,w,op,now,false));
  });
 }
 async admin(){return {pricing:(await this.db.query('SELECT * FROM pricing')).rows[0],totals:(await this.db.query("SELECT type,operator_id,count(*)::int AS count,sum(amount)::bigint AS total FROM entries GROUP BY type,operator_id ORDER BY type,operator_id")).rows,users:(await this.db.query("SELECT id,name,email,role,created_at FROM users WHERE role='USER' ORDER BY created_at DESC LIMIT 200")).rows,applications:(await this.db.query("SELECT a.*,EXISTS(SELECT FROM attachments f WHERE f.application_id=a.id) AS photos,u.name,u.email,CASE WHEN a.status='APPROVED' AND a.expires_at<=now() THEN 'EXPIRED' ELSE a.status END AS effective_status FROM applications a JOIN users u ON a.user_id=u.id ORDER BY a.created_at DESC LIMIT 200")).rows,entries:(await this.db.query('SELECT e.*,u.email FROM entries e JOIN users u ON u.id=e.user_id ORDER BY e.created_at DESC LIMIT 200')).rows,credentials:(await this.db.query('SELECT c.id,c.user_id,c.revoked,u.email FROM credentials c JOIN users u ON u.id=c.user_id ORDER BY c.created_at DESC LIMIT 200')).rows,advances:(await this.db.query('SELECT u.name,u.email,w.debt,w.debt_since,w.advance_blocked,c.brand,c.last4 FROM wallets w JOIN users u ON u.id=w.user_id LEFT JOIN cards c ON c.user_id=w.user_id WHERE w.debt>0 OR w.advance_blocked ORDER BY w.debt_since')).rows,audit:(await this.db.query('SELECT * FROM audit ORDER BY id DESC LIMIT 100')).rows}}
}

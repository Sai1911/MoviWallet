import {randomInt,randomUUID} from 'node:crypto';
import {mkdir,writeFile} from 'node:fs/promises';
import {resolve} from 'node:path';
import {createTransport} from 'nodemailer';
import {z} from 'zod';
import sharp from 'sharp';
import {HttpException} from '@nestjs/common';
import type {WalletService,Actor} from './service';
import {createHash} from 'node:crypto';
const hash=(v:string)=>createHash('sha256').update(v).digest('hex');
const email=z.string().trim().email().max(180).transform(x=>x.toLowerCase());
const purpose=z.enum(['verify','reset']);
export async function sendCode(s:WalletService,raw:unknown){
 const b=z.object({email,purpose}).strict().parse(raw);
 const u=(await s.db.query("SELECT id FROM users WHERE email=$1 AND role='USER'",[b.email])).rows[0];
 if(!u)return {ok:true};
 const code=String(randomInt(10000000,100000000));
 const res=await s.db.query("INSERT INTO codes VALUES($1,$2,$3,now()+interval '10 minutes',0) ON CONFLICT(user_id,purpose) DO UPDATE SET hash=excluded.hash,expires=excluded.expires,tries=0 WHERE codes.expires<now()+interval '9 minutes'",[u.id,b.purpose,hash(u.id+b.purpose+code)]);
 if(!res.rowCount)return {ok:true};
 const subject=b.purpose==='reset'?'Recupera tu cuenta':'Confirma tu correo';
 const text='MoviWallet · '+subject+'\nCódigo de un solo uso válido por 10 minutos\n'+code;
 try{
 if(process.env.SMTP_URL){
 const transport=createTransport(process.env.SMTP_URL);
 await transport.sendMail({to:b.email,from:process.env.MAIL_FROM,subject,text});
 }else{
 const dir=resolve(__dirname,'../../../.local/mail',process.env.MAIL_FOLDER||'local');
 await mkdir(dir,{recursive:true});
 await writeFile(resolve(dir,hash(b.email)+'-'+b.purpose+'.txt'),b.email+'\n'+text,{mode:0o600});
 }
 }catch{await s.db.query('DELETE FROM codes WHERE user_id=$1 AND purpose=$2 AND hash=$3',[u.id,b.purpose,hash(u.id+b.purpose+code)]);throw new HttpException('No se pudo enviar el código',503)}
 return {ok:true}
}
export async function confirmCode(s:WalletService,raw:unknown,derive:(v:string)=>Promise<string>){
 const b=z.object({email,purpose,code:z.string().regex(/^\d{8}$/),password:z.string().min(12).max(128).optional()}).strict().parse(raw);
 if(b.purpose==='reset'&&!b.password)throw new HttpException('Ingresa una contraseña nueva',400);
 const ok=await s.transaction(async c=>{
 const u=(await c.query("SELECT id FROM users WHERE email=$1 AND role='USER' FOR UPDATE",[b.email])).rows[0];
 if(!u)return false;
 const row=(await c.query('UPDATE codes SET tries=tries+1 WHERE user_id=$1 AND purpose=$2 AND expires>now() AND tries<5 RETURNING hash',[u.id,b.purpose])).rows[0];
 if(!row||row.hash!==hash(u.id+b.purpose+b.code))return false;
 await c.query('DELETE FROM codes WHERE user_id=$1 AND purpose=$2',[u.id,b.purpose]);
 if(b.purpose==='reset'){
 await c.query('UPDATE users SET password_hash=$2 WHERE id=$1',[u.id,await derive(b.password!)]);
 await c.query('DELETE FROM sessions WHERE user_id=$1',[u.id]);
 await c.query('UPDATE credentials SET revoked=true WHERE user_id=$1',[u.id]);
 }
 await c.query('UPDATE users SET verified=true WHERE id=$1',[u.id]);
 await s.audit(c,u.id,'EMAIL_'+b.purpose.toUpperCase(),u.id,'Código confirmado');
 return true});
 if(!ok)throw new HttpException({message:'Código incorrecto o vencido'},400);
 return {ok:true}
}
export async function transfer(s:WalletService,a:Actor,key:string,raw:unknown){
 z.string().min(16).max(100).regex(/^[a-zA-Z0-9_-]+$/).parse(key);
 const b=z.object({email,amount:z.number().int().positive().max(1000000)}).strict().parse(raw);
 const fp=hash('transfer:'+JSON.stringify(b));
 return s.transaction(async c=>{
 const receiver=(await c.query("SELECT id FROM users WHERE email=$1 AND role='USER'",[b.email])).rows[0];
 if(!receiver||receiver.id===a.id)throw new HttpException({message:'Elige otra cuenta de pasajero registrada'},400);
 const wallets=(await c.query('SELECT * FROM wallets WHERE user_id IN ($1,$2) ORDER BY user_id FOR UPDATE',[a.id,receiver.id])).rows;
 const previous=await s.previous(c,a.id,key,fp);if(previous)return previous;
 const from=wallets.find(w=>w.user_id===a.id),to=wallets.find(w=>w.user_id===receiver.id);
 if(from.debt>0)throw new HttpException({message:'Primero paga tu pasaje de emergencia'},409);
 if(from.balance<b.amount||to.balance+b.amount>1000000)throw new HttpException({message:from.balance<b.amount?'Saldo insuficiente':'La cuenta de destino supera el límite de saldo'},409);
 const id=randomUUID();
 let entry;
 for(const [w,delta,peer] of [[from,-b.amount,b.email],[to,b.amount,a.email]] as const){
 const balance=w.balance+delta;
 await c.query('UPDATE wallets SET balance=$2 WHERE user_id=$1',[w.user_id,balance]);
 const r=await c.query('INSERT INTO entries(id,user_id,type,amount,balance_after,profile,peer,transfer_id) VALUES($1,$2,$3,$4,$5,$6,$7,$8) RETURNING *',[randomUUID(),w.user_id,delta<0?'SENT':'RECEIVED',b.amount,balance,await s.profile(c,w.user_id),peer,id]);
 if(delta<0)entry=r.rows[0];
 }
 return s.saveOperation(c,a.id,key,fp,{status:'APPROVED',entry});
 });
}
export async function jpeg(data:string){
 try{
 const input=sharp(Buffer.from(data,'base64'),{limitInputPixels:16000000});
 if((await input.metadata()).format!=='jpeg')throw Error();
 return await input.rotate().resize(1280,1280,{fit:'inside',withoutEnlargement:true}).jpeg({quality:82}).toBuffer();
 }catch{throw new HttpException({message:'Selecciona una foto JPEG válida'},400)}
}
export function fareAt(profile:string,base:number,pricing:any,now:number){
 if(['PNP','CONADIS'].includes(profile))return 0;
 const hour=Number(new Intl.DateTimeFormat('en-GB',{timeZone:'America/Lima',hour:'2-digit',hourCycle:'h23'}).format(now));
 if(['UNIVERSITARIO','INSTITUTO'].includes(profile)&&(hour<pricing.start_hour||hour>=pricing.end_hour))return base;
 return ['UNIVERSITARIO','INSTITUTO','ESCOLAR'].includes(profile)?base/2:base;
}

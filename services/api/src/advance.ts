import {randomBytes,randomUUID} from 'node:crypto';
import type {Pool,PoolClient} from 'pg';
import {z} from 'zod';
import {HttpException} from '@nestjs/common';

/**
 * Pasaje de emergencia: si el saldo no alcanza, la API adelanta el pasaje hasta un límite.
 * Requiere identidad aprobada, celular vinculado y una tarjeta. La deuda se paga primero con la
 * siguiente recarga; si no se paga en 72 horas, se cobra a la tarjeta. Sin intereses.
 */
export const ADVANCE_LIMIT=1000;
export const ADVANCE_DAYS_MS=72*3600000;

export const ADVANCE_SCHEMA=`
ALTER TABLE wallets ADD COLUMN IF NOT EXISTS debt integer NOT NULL DEFAULT 0 CHECK(debt>=0);
ALTER TABLE wallets ADD COLUMN IF NOT EXISTS debt_since timestamptz;
ALTER TABLE wallets ADD COLUMN IF NOT EXISTS advance_blocked boolean NOT NULL DEFAULT false;
ALTER TABLE entries ADD COLUMN IF NOT EXISTS advance integer NOT NULL DEFAULT 0;
CREATE TABLE IF NOT EXISTS cards(user_id uuid PRIMARY KEY REFERENCES users(id),token text NOT NULL,brand text NOT NULL,last4 text NOT NULL,exp text NOT NULL,outcome text NOT NULL CHECK(outcome IN ('APPROVE','DECLINE')),created_at timestamptz NOT NULL DEFAULT now());
-- La versión 2 no admite REPAY. Se quita siempre: versiones anteriores de schema.sql la volvían
-- a crear en cada arranque y las recargas con deuda fallaban con «Error interno».
ALTER TABLE entries DROP CONSTRAINT IF EXISTS entry_types_v2;
DO $$ BEGIN
 IF NOT EXISTS(SELECT FROM pg_constraint WHERE conrelid='entries'::regclass AND conname='entry_types_v3') THEN
 ALTER TABLE entries ADD CONSTRAINT entry_types_v3 CHECK(type IN ('TOPUP','TRIP','SENT','RECEIVED','REPAY'));
 END IF;
END $$;
`;

/**
 * Pasarela de pagos local. La API nunca guarda el número completo ni el CVV:
 * solo un token, la marca y los últimos 4 dígitos. Estas tarjetas son las que la
 * pasarela reconoce; la última siempre rechaza el cobro.
 */
const GATEWAY:Record<string,{brand:string,outcome:'APPROVE'|'DECLINE'}>={
 '4242424242424242':{brand:'Visa',outcome:'APPROVE'},
 '5555555555554444':{brand:'Mastercard',outcome:'APPROVE'},
 '4000000000000002':{brand:'Visa',outcome:'DECLINE'},
};

const fail=(status:number,message:string):never=>{throw new HttpException({message},status)};
const luhn=(n:string)=>[...n].reverse().reduce((sum,ch,i)=>{let d=Number(ch);if(i%2){d*=2;if(d>9)d-=9}return sum+d},0)%10===0;

const cardInput=z.object({
 number:z.string().transform(s=>s.replace(/[\s-]/g,'')).pipe(z.string().regex(/^\d{13,19}$/)),
 expMonth:z.number().int().min(1).max(12),
 expYear:z.number().int().min(0).max(2100),
 cvv:z.string().regex(/^\d{3,4}$/),
 holder:z.string().trim().min(2).max(60),
}).strict();

/** Vincula la tarjeta (sirve para recargar y para el pasaje de emergencia). */
export async function linkCard(db:Pool,userId:string,raw:unknown){
 const b=cardInput.parse(raw);
 if(!luhn(b.number))fail(400,'El número de tarjeta no es válido');
 const year=b.expYear<100?2000+b.expYear:b.expYear;
 if(new Date(Date.UTC(year,b.expMonth,1)).getTime()<=Date.now())fail(400,'La tarjeta está vencida');
 const known=GATEWAY[b.number];
 if(!known)fail(422,'Tarjeta no admitida. Revisa los datos o usa otra tarjeta.');
 const card={token:'tok_'+randomBytes(12).toString('hex'),brand:known!.brand,last4:b.number.slice(-4),exp:String(b.expMonth).padStart(2,'0')+'/'+String(year).slice(-2),outcome:known!.outcome};
 await db.query('INSERT INTO cards(user_id,token,brand,last4,exp,outcome) VALUES($1,$2,$3,$4,$5,$6) ON CONFLICT(user_id) DO UPDATE SET token=$2,brand=$3,last4=$4,exp=$5,outcome=$6,created_at=now()',[userId,card.token,card.brand,card.last4,card.exp,card.outcome]);
 await db.query('UPDATE wallets SET advance_blocked=false WHERE user_id=$1 AND debt=0',[userId]);
 return {brand:card.brand,last4:card.last4,exp:card.exp};
}

export async function unlinkCard(db:Pool,userId:string){
 const w=(await db.query('SELECT debt FROM wallets WHERE user_id=$1',[userId])).rows[0];
 if(w?.debt>0)fail(409,'Primero paga tu pasaje de emergencia');
 await db.query('DELETE FROM cards WHERE user_id=$1',[userId]);
 return {ok:true};
}

/** Parte del pasaje que se adelanta (0 si alcanza el saldo); null si no se puede adelantar. */
export async function advanceFor(c:PoolClient,w:any,amount:number):Promise<number|null>{
 if(w.balance>=amount)return 0;
 const short=amount-w.balance;
 if(w.advance_blocked||w.debt+short>ADVANCE_LIMIT)return null;
 if(w.debt>0&&w.debt_since&&Date.now()-new Date(w.debt_since).getTime()>ADVANCE_DAYS_MS)return null;
 const card=(await c.query('SELECT 1 FROM cards WHERE user_id=$1',[w.user_id])).rowCount;
 return card?short:null;
}

/** Después de una recarga: paga primero la deuda. Devuelve el saldo final. */
export async function repayFromTopup(c:PoolClient,w:{user_id:string,debt:number},balance:number,profile:string){
 if(!w.debt||balance<=0)return {balance,paid:0};
 const paid=Math.min(w.debt,balance),debt=w.debt-paid,final=balance-paid;
 await c.query('UPDATE wallets SET balance=$2,debt=$3,debt_since=CASE WHEN $3=0 THEN NULL ELSE debt_since END,advance_blocked=CASE WHEN $3=0 THEN false ELSE advance_blocked END WHERE user_id=$1',[w.user_id,final,debt]);
 await c.query("INSERT INTO entries(id,user_id,type,amount,balance_after,profile,peer,created_at) VALUES($1,$2,'REPAY',$3,$4,$5,'RECARGA',now()+interval '1 millisecond')",[randomUUID(),w.user_id,paid,final,profile]);
 return {balance:final,paid};
}

/** Cobra la deuda a la tarjeta vinculada. */
export async function chargeCard(c:PoolClient,userId:string,audit:(c:PoolClient,actor:string,action:string,target:string,detail:string)=>Promise<void>){
 const w=(await c.query('SELECT * FROM wallets WHERE user_id=$1 FOR UPDATE',[userId])).rows[0];
 if(!w||w.debt===0)return {status:'NOTHING'};
 const card=(await c.query('SELECT * FROM cards WHERE user_id=$1',[userId])).rows[0];
 if(!card||card.outcome==='DECLINE'){
  await c.query('UPDATE wallets SET advance_blocked=true WHERE user_id=$1',[userId]);
  await audit(c,userId,'ADVANCE_CARD_DECLINED',userId,card?'Tarjeta '+card.brand+' •••• '+card.last4+' rechazada':'Sin tarjeta vinculada');
  return {status:'DECLINED'};
 }
 await c.query('UPDATE wallets SET debt=0,debt_since=NULL,advance_blocked=false WHERE user_id=$1',[userId]);
 const entry=(await c.query("INSERT INTO entries(id,user_id,type,amount,balance_after,profile,peer) VALUES($1,$2,'REPAY',$3,$4,'NORMAL',$5) RETURNING *",[randomUUID(),userId,w.debt,w.balance,'TARJETA '+card.brand+' •••• '+card.last4])).rows[0];
 await audit(c,userId,'ADVANCE_CARD_CHARGED',userId,'Cobro de S/ '+(w.debt/100).toFixed(2)+' a '+card.brand+' •••• '+card.last4);
 return {status:'CHARGED',entry};
}

/** Busca deudas con más de 72 horas y las cobra a la tarjeta. */
export async function settleOverdue(db:Pool,run:(fn:(c:PoolClient)=>Promise<unknown>)=>Promise<unknown>,audit:(c:PoolClient,actor:string,action:string,target:string,detail:string)=>Promise<void>,userId?:string){
 const rows=(await db.query("SELECT user_id FROM wallets WHERE debt>0 AND NOT advance_blocked AND debt_since<now()-interval '72 hours'"+(userId?' AND user_id=$1':''),userId?[userId]:[])).rows;
 for(const r of rows)await run(c=>chargeCard(c,r.user_id,audit));
}

export async function advanceInfo(db:Pool|PoolClient,w:any){
 const card=(await db.query('SELECT brand,last4,exp FROM cards WHERE user_id=$1',[w.user_id])).rows[0]??null;
 const due=w.debt_since?new Date(new Date(w.debt_since).getTime()+ADVANCE_DAYS_MS).toISOString():null;
 return {limit:ADVANCE_LIMIT,debt:w.debt,dueAt:due,blocked:w.advance_blocked,available:card&&!w.advance_blocked?Math.max(0,ADVANCE_LIMIT-w.debt):0,card};
}

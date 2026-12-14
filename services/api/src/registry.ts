import {randomUUID} from 'node:crypto';
import {z} from 'zod';
import type {Pool,PoolClient} from 'pg';

/**
 * Padrones locales que cumplen el papel de las entidades externas del sistema:
 * identidad (RENIEC), matrícula universitaria y de institutos (SUNEDU/MINEDU),
 * matrícula escolar (MINEDU), personal policial (PNP) y discapacidad (CONADIS).
 * La API los consulta al recibir una solicitud y decide al instante; si la persona
 * no figura, la solicitud queda para revisión del administrador.
 */
export const REGISTRY_SCHEMA=`
CREATE TABLE IF NOT EXISTS padron_identidad(dni text PRIMARY KEY,nombres text NOT NULL,apellido_paterno text NOT NULL,apellido_materno text NOT NULL,nacimiento date NOT NULL,vigente boolean NOT NULL DEFAULT true);
CREATE TABLE IF NOT EXISTS padron_estudiantes(dni text NOT NULL,nivel text NOT NULL CHECK(nivel IN ('UNIVERSITARIO','INSTITUTO','ESCOLAR')),institucion text NOT NULL,codigo text NOT NULL,vence date NOT NULL,PRIMARY KEY(dni,nivel));
CREATE TABLE IF NOT EXISTS padron_pnp(dni text PRIMARY KEY,carne text NOT NULL,grado text NOT NULL,en_actividad boolean NOT NULL DEFAULT true);
CREATE TABLE IF NOT EXISTS padron_conadis(dni text PRIMARY KEY,carne text NOT NULL,grado text NOT NULL CHECK(grado IN ('LEVE','MODERADA','SEVERA')),vence date NOT NULL);
`;

type Person=[dni:string,nombres:string,paterno:string,materno:string,nacimiento:string];
export const PEOPLE:Person[]=[
 ['45678912','Rosa Elena','Quispe','Huamán','2003-04-12'],
 ['47851236','Luis Alberto','Mendoza','Rojas','2001-09-30'],
 ['70123456','Ana Lucía','Torres','Vega','2010-02-18'],
 ['41239876','Carlos Andrés','Ramírez','Soto','1988-11-05'],
 ['43218765','María del Carmen','Flores','Paredes','1975-06-21'],
 ['46543210','Jorge Luis','Castillo','Núñez','1999-01-09'],
 ['48765432','Valeria','Chávez','Gutiérrez','2004-07-27'],
];
const STUDENTS:[string,string,string,string,string][]=[
 ['45678912','UNIVERSITARIO','Universidad Nacional Mayor de San Marcos','20231045','2027-07-31'],
 ['47851236','INSTITUTO','Instituto SENATI','SEN-88412','2027-03-31'],
 ['70123456','ESCOLAR','I.E. N.º 1049 Juana Alarco de Dammert','ESC-2026-311','2027-03-01'],
 ['48765432','UNIVERSITARIO','Universidad Nacional de Ingeniería','20220877','2025-12-31'],
];
const POLICE:[string,string,string,boolean][]=[['41239876','PNP-3311207','Suboficial de tercera',true]];
const DISABILITY:[string,string,string,string][]=[['43218765','CON-0098812','SEVERA','2028-12-31'],['46543210','CON-0101544','MODERADA','2028-12-31']];

export async function seedRegistry(db:Pool){
 await db.query(REGISTRY_SCHEMA);
 for(const p of PEOPLE)await db.query('INSERT INTO padron_identidad(dni,nombres,apellido_paterno,apellido_materno,nacimiento) VALUES($1,$2,$3,$4,$5) ON CONFLICT DO NOTHING',p);
 for(const s of STUDENTS)await db.query('INSERT INTO padron_estudiantes VALUES($1,$2,$3,$4,$5) ON CONFLICT DO NOTHING',s);
 for(const p of POLICE)await db.query('INSERT INTO padron_pnp VALUES($1,$2,$3,$4) ON CONFLICT DO NOTHING',p);
 for(const d of DISABILITY)await db.query('INSERT INTO padron_conadis VALUES($1,$2,$3,$4) ON CONFLICT DO NOTHING',d);
}

const norm=(s:string)=>s.normalize('NFD').replace(/[̀-ͯ]/g,'').toLowerCase().replace(/[^a-z ]/g,' ').split(/\s+/).filter(Boolean);

export type Verdict={status:'APPROVED'|'REJECTED'|'PENDING',provider:string,reason:string|null,expiresAt:Date|null};
const yearFromNow=()=>new Date(Date.now()+365*86400000);
const manual=(reason:string):Verdict=>({status:'PENDING',provider:'MANUAL',reason,expiresAt:null});

/** Consulta los padrones con el DNI de la cuenta y decide la solicitud. */
export async function verify(c:PoolClient|Pool,user:{document:string,name:string},kind:string,documentRef:string):Promise<Verdict>{
 const dni=user.document;
 const person=(await c.query('SELECT * FROM padron_identidad WHERE dni=$1',[dni])).rows[0];
 if(kind==='IDENTITY'){
  if(!person)return manual('DNI no encontrado en el padrón de identidad. Pasa a revisión del equipo.');
  if(documentRef.replace(/\D/g,'')!==dni)return {status:'REJECTED',provider:'PADRON_IDENTIDAD',reason:'El DNI escrito no coincide con el de tu cuenta.',expiresAt:null};
  if(!person.vigente)return {status:'REJECTED',provider:'PADRON_IDENTIDAD',reason:'El DNI figura como no vigente.',expiresAt:null};
  const words=new Set(norm(user.name));
  const first=norm(person.nombres)[0],surname=norm(person.apellido_paterno)[0];
  if(!words.has(first)||!words.has(surname))return {status:'REJECTED',provider:'PADRON_IDENTIDAD',reason:'El nombre de tu cuenta no coincide con el de tu DNI.',expiresAt:null};
  return {status:'APPROVED',provider:'PADRON_IDENTIDAD',reason:'Identidad confirmada con el padrón de identidad.',expiresAt:yearFromNow()};
 }
 if(['UNIVERSITARIO','INSTITUTO','ESCOLAR'].includes(kind)){
  const rows=(await c.query('SELECT * FROM padron_estudiantes WHERE dni=$1',[dni])).rows;
  if(!rows.length)return manual('Sin registro de matrícula. Pasa a revisión del equipo.');
  const row=rows.find(r=>r.nivel===kind);
  const source=kind==='ESCOLAR'?'PADRON_ESCOLAR':'PADRON_MATRICULA';
  if(!row)return {status:'REJECTED',provider:source,reason:'Tu matrícula vigente no corresponde a este tipo de estudiante.',expiresAt:null};
  if(new Date(row.vence).getTime()<Date.now())return {status:'REJECTED',provider:source,reason:'Tu matrícula en '+row.institucion+' está vencida.',expiresAt:null};
  return {status:'APPROVED',provider:source,reason:'Matrícula vigente en '+row.institucion+'.',expiresAt:new Date(Math.min(new Date(row.vence).getTime()+86399000,yearFromNow().getTime()))};
 }
 if(kind==='PNP'){
  const row=(await c.query('SELECT * FROM padron_pnp WHERE dni=$1',[dni])).rows[0];
  if(!row)return manual('Sin registro policial. Pasa a revisión del equipo.');
  if(!row.en_actividad)return {status:'REJECTED',provider:'PADRON_PNP',reason:'El registro policial no figura en actividad.',expiresAt:null};
  return {status:'APPROVED',provider:'PADRON_PNP',reason:row.grado+' en actividad.',expiresAt:yearFromNow()};
 }
 const row=(await c.query('SELECT * FROM padron_conadis WHERE dni=$1',[dni])).rows[0];
 if(!row)return manual('Sin carné CONADIS registrado. Pasa a revisión del equipo.');
 if(row.grado!=='SEVERA')return {status:'REJECTED',provider:'PADRON_CONADIS',reason:'El pase libre corresponde a discapacidad severa.',expiresAt:null};
 if(new Date(row.vence).getTime()<Date.now())return {status:'REJECTED',provider:'PADRON_CONADIS',reason:'El carné CONADIS está vencido.',expiresAt:null};
 return {status:'APPROVED',provider:'PADRON_CONADIS',reason:'Carné CONADIS '+row.carne+' vigente.',expiresAt:new Date(Math.min(new Date(row.vence).getTime(),yearFromNow().getTime()))};
}

/** Contraseñas fijas de la instalación local; se pueden cambiar en .env. */
export const DEMO={
 admin:{email:'admin@moviwallet.test',password:'MoviAdmin-2026'},
 readerA:{email:'lector.a@moviwallet.test',password:'MoviLectorA-2026'},
 readerB:{email:'lector.b@moviwallet.test',password:'MoviLectorB-2026'},
 passengerPassword:'MoviPasajero-2026',
};

/** Pasajeros listos para presentar. Solo se crean si el correo todavía no existe. */
export const PASSENGERS:{email:string,name:string,dni:string,balance:number,approve:string[]}[]=[
 {email:'rosa@moviwallet.test',name:'Rosa Elena Quispe Huamán',dni:'45678912',balance:2000,approve:['IDENTITY','UNIVERSITARIO']},
 {email:'luis@moviwallet.test',name:'Luis Alberto Mendoza Rojas',dni:'47851236',balance:1000,approve:[]},
 {email:'ana@moviwallet.test',name:'Ana Lucía Torres Vega',dni:'70123456',balance:500,approve:[]},
 {email:'carlos@moviwallet.test',name:'Carlos Andrés Ramírez Soto',dni:'41239876',balance:0,approve:['IDENTITY','PNP']},
 {email:'maria@moviwallet.test',name:'María del Carmen Flores Paredes',dni:'43218765',balance:300,approve:['IDENTITY']},
];

export async function seedPassengers(db:Pool,hash:(p:string)=>Promise<string>){
 for(const p of PASSENGERS){
  const id=randomUUID();
  const created=await db.query("INSERT INTO users(id,email,name,document,password_hash,role,verified) VALUES($1,$2,$3,$4,$5,'USER',true) ON CONFLICT(email) DO NOTHING",[id,p.email,p.name,p.dni,await hash(process.env.DEMO_PASSENGER_PASSWORD||DEMO.passengerPassword)]);
  if(!created.rowCount)continue;
  await db.query('INSERT INTO wallets(user_id,balance) VALUES($1,$2)',[id,p.balance]);
  if(p.balance>0)await db.query("INSERT INTO entries(id,user_id,type,amount,balance_after,profile) VALUES($1,$2,'TOPUP',$3,$3,'NORMAL')",[randomUUID(),id,p.balance]);
  for(const kind of p.approve){
   const v=await verify(db,{document:p.dni,name:p.name},kind,p.dni);
   await db.query('INSERT INTO applications(id,user_id,kind,status,provider,document_ref,evidence,reviewed_at,expires_at,reason) VALUES($1,$2,$3,$4,$5,$6,$7,now(),$8,$9)',
    [randomUUID(),id,kind,v.status,v.provider,p.dni,'Solicitud registrada al crear la cuenta',v.expiresAt,v.reason]);
  }
 }
}

const dni=z.string().regex(/^\d{8}$/,'El DNI tiene 8 dígitos');
const text=z.string().trim().min(2).max(120);
const day=z.string().regex(/^\d{4}-\d{2}-\d{2}$/).refine(s=>!Number.isNaN(Date.parse(s)),'Fecha inválida');
/** Altas desde el panel: un esquema y un upsert por padrón. */
export const REGISTRY_FORMS={
 identidad:{schema:z.object({dni,nombres:text,apellido_paterno:text,apellido_materno:text,nacimiento:day,vigente:z.boolean().default(true)}).strict(),
  sql:'INSERT INTO padron_identidad(dni,nombres,apellido_paterno,apellido_materno,nacimiento,vigente) VALUES($1,$2,$3,$4,$5,$6) ON CONFLICT(dni) DO UPDATE SET nombres=$2,apellido_paterno=$3,apellido_materno=$4,nacimiento=$5,vigente=$6',
  values:(b:any)=>[b.dni,b.nombres,b.apellido_paterno,b.apellido_materno,b.nacimiento,b.vigente],kinds:['IDENTITY','UNIVERSITARIO','INSTITUTO','ESCOLAR','PNP','CONADIS']},
 estudiantes:{schema:z.object({dni,nivel:z.enum(['UNIVERSITARIO','INSTITUTO','ESCOLAR']),institucion:text,codigo:z.string().trim().min(2).max(40),vence:day}).strict(),
  sql:'INSERT INTO padron_estudiantes(dni,nivel,institucion,codigo,vence) VALUES($1,$2,$3,$4,$5) ON CONFLICT(dni,nivel) DO UPDATE SET institucion=$3,codigo=$4,vence=$5',
  values:(b:any)=>[b.dni,b.nivel,b.institucion,b.codigo,b.vence],kinds:['UNIVERSITARIO','INSTITUTO','ESCOLAR']},
 pnp:{schema:z.object({dni,carne:z.string().trim().min(2).max(40),grado:text,en_actividad:z.boolean().default(true)}).strict(),
  sql:'INSERT INTO padron_pnp(dni,carne,grado,en_actividad) VALUES($1,$2,$3,$4) ON CONFLICT(dni) DO UPDATE SET carne=$2,grado=$3,en_actividad=$4',
  values:(b:any)=>[b.dni,b.carne,b.grado,b.en_actividad],kinds:['PNP']},
 conadis:{schema:z.object({dni,carne:z.string().trim().min(2).max(40),grado:z.enum(['LEVE','MODERADA','SEVERA']),vence:day}).strict(),
  sql:'INSERT INTO padron_conadis(dni,carne,grado,vence) VALUES($1,$2,$3,$4) ON CONFLICT(dni) DO UPDATE SET carne=$2,grado=$3,vence=$4',
  values:(b:any)=>[b.dni,b.carne,b.grado,b.vence],kinds:['CONADIS']},
} as const;
export type RegistryName=keyof typeof REGISTRY_FORMS;
export const TABLE:Record<RegistryName,string>={identidad:'padron_identidad',estudiantes:'padron_estudiantes',pnp:'padron_pnp',conadis:'padron_conadis'};

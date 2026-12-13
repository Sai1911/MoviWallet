'use client';
import {useState} from 'react';

type Row=Record<string,any>;

const base=process.env.NEXT_PUBLIC_API_URL??'http://localhost:3001/api/v1';
const money=(n:number)=>'S/ '+(n/100).toFixed(2);
const date=(v:string)=>new Date(v).toLocaleString('es-PE',{dateStyle:'medium',timeStyle:'short'});

const OPERATOR:Record<string,string>={A:'Corredor',B:'Tren'};
const KIND:Record<string,string>={IDENTITY:'Documento de identidad',UNIVERSITARIO:'Universitario',INSTITUTO:'Estudiante de instituto',ESCOLAR:'Escolar',PNP:'Policía en actividad',CONADIS:'Persona con discapacidad (CONADIS)'};
const STATUS:Record<string,{label:string,tone:string,icon:string}>={
 PENDING:{label:'En revisión',tone:'warn',icon:'⏳'},
 APPROVED:{label:'Aprobado',tone:'ok',icon:'✔'},
 REJECTED:{label:'Rechazado',tone:'bad',icon:'✖'},
 EXPIRED:{label:'Vencido',tone:'muted',icon:'⌛'},
 REVOKED:{label:'Anulado',tone:'bad',icon:'⊘'},
};
const SOURCE:Record<string,string>={PADRON_IDENTIDAD:'Padrón de identidad',PADRON_MATRICULA:'Registro de matrícula',PADRON_ESCOLAR:'Registro escolar',PADRON_PNP:'Registro policial',PADRON_CONADIS:'Registro CONADIS',MANUAL:'Revisión del equipo'};
const ENTRY:Record<string,string>={TOPUP:'Recarga',TRIP:'Viaje',SENT:'Envío',RECEIVED:'Recepción',REPAY:'Pago de pasaje de emergencia'};
const AUDIT:Record<string,string>={ADVANCE_CARD_CHARGED:'Cobró un pasaje de emergencia a la tarjeta',ADVANCE_CARD_DECLINED:'La tarjeta rechazó el cobro del pasaje de emergencia',AUTO_APPROVED:'Aprobación automática por padrón',AUTO_REJECTED:'Rechazo automático por padrón',REVIEW_APPROVED:'Aprobó una solicitud',REVIEW_REJECTED:'Rechazó una solicitud',REVIEW_REVOKED:'Anuló una aprobación',PRICING:'Cambió las tarifas',BIND_DEVICE:'Vinculó un celular',REVOKE_CREDENTIAL:'Desvinculó un celular',VIEW_EVIDENCE:'Vio fotos de una solicitud',EMAIL_VERIFY:'Verificó su correo',EMAIL_RESET:'Cambió su contraseña',REGISTRY_ADD:'Agregó una persona a un padrón',REGISTRY_REMOVE:'Quitó una persona de un padrón',PASSWORD_CHANGE:'Cambió su contraseña desde la app'};
/** Íconos de línea propios (se ven igual en todos los sistemas, a diferencia de los emojis). */
const ICONS:Record<string,string>={
 applications:'M4 5h16v14H4zM8 10h4M8 14h8M15 9.5a1.5 1.5 0 1 0 0 .01',
 dashboard:'M4 20V10M10 20V4M16 20v-7M22 20H2',
 entries:'M3 7h18M3 12h18M3 17h12',
 pricing:'M5 17h14V7a3 3 0 0 0-3-3H8a3 3 0 0 0-3 3zM5 12h14M8 20v-3M16 20v-3',
 registry:'M4 6c0-1.7 3.6-3 8-3s8 1.3 8 3-3.6 3-8 3-8-1.3-8-3zM4 6v12c0 1.7 3.6 3 8 3s8-1.3 8-3V6M4 12c0 1.7 3.6 3 8 3s8-1.3 8-3',
 credentials:'M7 2h10v20H7zM11 18h2',
 audit:'M12 8v4l3 2M21 12a9 9 0 1 1-9-9 9 9 0 0 1 9 9',
 refresh:'M20 11a8 8 0 1 0-2.3 5.7M20 4v7h-7',
 download:'M12 4v11M7 10l5 5 5-5M4 20h16',
 logout:'M15 4h4v16h-4M10 8l-4 4 4 4M6 12h10',
};
function Icon({name}:{name:string}){
 return <svg className="icon" viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d={ICONS[name]}/></svg>;
}
const GROUPS:[string,[string,string][]][]=[
 ['Operación',[['applications','Solicitudes'],['dashboard','Resumen y reportes'],['entries','Movimientos']]],
 ['Configuración',[['pricing','Tarifas'],['registry','Padrones'],['credentials','Celulares'],['audit','Auditoría']]],
];
const TITLES:Record<string,[string,string]>={
 applications:['Solicitudes de identidad y beneficios','Se verifican al instante con los padrones. Aquí revisas las que necesitan a una persona.'],
 registry:['Padrones de verificación','Registros que se consultan al confirmar identidad y beneficios.'],
 dashboard:['Resumen de actividad','Totales acumulados por tipo de operación.'],
 pricing:['Tarifas y medio pasaje','Los cambios se aplican al siguiente viaje.'],
 entries:['Movimientos de cuentas','Las 200 operaciones más recientes.'],
 credentials:['Celulares vinculados','Desvincula un celular si se perdió o fue reemplazado.'],
 audit:['Registro de decisiones','Quién hizo cada cambio y por qué.'],
};

type Field={k:string,label:string,type?:'text'|'date'|'select'|'check',options?:[string,string][],hint?:string,pattern?:string};
const DNI:Field={k:'dni',label:'DNI',pattern:'\\d{8}',hint:'8 dígitos. Debe ser el mismo con el que la persona se registra en la app.'};
const yearAhead=()=>new Date(Date.now()+365*86400000).toISOString().slice(0,10);
/** Formularios de alta por padrón. Al guardar, las solicitudes pendientes de ese DNI se validan solas. */
const REGISTRY:Record<string,{title:string,fields:Field[],initial:()=>Row}>={
 identidad:{title:'Identidad',fields:[DNI,{k:'nombres',label:'Nombres',hint:'Como figuran en el DNI. La app compara el primer nombre y el primer apellido.'},{k:'apellido_paterno',label:'Apellido paterno'},{k:'apellido_materno',label:'Apellido materno'},{k:'nacimiento',label:'Fecha de nacimiento',type:'date'},{k:'vigente',label:'DNI vigente',type:'check'}],initial:()=>({nacimiento:'2000-01-01',vigente:true})},
 estudiantes:{title:'Matrícula de estudiantes',fields:[DNI,{k:'nivel',label:'Nivel',type:'select',options:[['UNIVERSITARIO','Universitario'],['INSTITUTO','Estudiante de instituto'],['ESCOLAR','Escolar']]},{k:'institucion',label:'Institución'},{k:'codigo',label:'Código de estudiante'},{k:'vence',label:'Matrícula vigente hasta',type:'date'}],initial:()=>({nivel:'UNIVERSITARIO',vence:yearAhead()})},
 pnp:{title:'Policía en actividad',fields:[DNI,{k:'carne',label:'Carné policial'},{k:'grado',label:'Grado'},{k:'en_actividad',label:'En actividad',type:'check'}],initial:()=>({en_actividad:true})},
 conadis:{title:'CONADIS',fields:[DNI,{k:'carne',label:'Carné CONADIS'},{k:'grado',label:'Grado de discapacidad',type:'select',options:[['LEVE','Leve'],['MODERADA','Moderada'],['SEVERA','Severa']]},{k:'vence',label:'Carné vigente hasta',type:'date'}],initial:()=>({grado:'MODERADA',vence:yearAhead()})},
};

function Badge({status}:{status:string}){
 const s=STATUS[status]??{label:status,tone:'muted',icon:'•'};
 return <span className={'badge '+s.tone}><span aria-hidden="true">{s.icon}</span> {s.label}</span>;
}

export default function Page(){
 const [token,setToken]=useState(''),[email,setEmail]=useState('admin@moviwallet.test'),[password,setPassword]=useState('');
 const [data,setData]=useState<Row|null>(null),[message,setMessage]=useState(''),[tone,setTone]=useState<'ok'|'bad'>('bad');
 const [busy,setBusy]=useState(false),[tab,setTab]=useState('applications');
 const [review,setReview]=useState<Row|null>(null),[reason,setReason]=useState('');
 const [expiry,setExpiry]=useState(new Date(Date.now()+90*86400000).toISOString().slice(0,10));
 const [photos,setPhotos]=useState<Row>({}),[filter,setFilter]=useState('ALL'),[registry,setRegistry]=useState<Row|null>(null);
 const [adding,setAdding]=useState<{kind:string,form:Row}|null>(null);

 function signOut(){setToken('');setData(null);setReview(null);setPhotos({})}
 async function api(path:string,body?:unknown,t=token){
  const r=await fetch(base+path,{method:body===undefined?'GET':'POST',headers:{'Content-Type':'application/json',...(t?{Authorization:'Bearer '+t}:{})},...(body!==undefined?{body:JSON.stringify(body)}:{})});
  const b=await r.json();
  if(!r.ok){if(r.status===401)signOut();throw Error(b.message??'Error del servidor')}
  return b;
 }
 async function download(format:string){
  const r=await fetch(base+'/admin/report/'+format,{headers:{Authorization:'Bearer '+token}});
  if(!r.ok)throw Error('No se pudo descargar el reporte. Vuelve a ingresar e inténtalo otra vez.');
  const link=document.createElement('a');link.href=URL.createObjectURL(await r.blob());link.download='MoviWallet.'+format;link.click();
  setTimeout(()=>URL.revokeObjectURL(link.href),30000);
 }
 async function run(fn:()=>Promise<void>){
  if(busy)return;setBusy(true);setMessage('');
  try{await fn()}catch(e){setTone('bad');setMessage(e instanceof Error?e.message:'No se pudo conectar con el servidor')}finally{setBusy(false)}
 }
 const ok=(text:string)=>{setTone('ok');setMessage(text);setTimeout(()=>setMessage(m=>m===text?'':m),5000)};
 async function refresh(t=token){setData(await api('/admin',undefined,t))}

 const pending=data?.applications?.filter((r:Row)=>r.effective_status==='PENDING').length??0;
 const apps=(data?.applications??[]).filter((r:Row)=>filter==='ALL'||r.effective_status===filter);

 if(!token)return <main className="center">
  <form className="card login" onSubmit={e=>{e.preventDefault();run(async()=>{
   const r=await api('/auth/login',{email,password},'');
   if(r.user.role!=='ADMIN'){await api('/auth/logout',{},r.token);throw Error('Esta cuenta no es administradora')}
   setToken(r.token);setPassword('');await refresh(r.token);
  })}}>
   <div className="logo" aria-hidden="true">M</div>
   <h1>Acceso del administrador</h1>
   <p className="muted">Panel de MoviWallet para revisar solicitudes, tarifas y movimientos.</p>
   {message&&<p role="alert" className={'notice '+tone}>{message}</p>}
   <label>Correo<input type="email" autoComplete="username" value={email} onChange={e=>setEmail(e.target.value)} required/></label>
   <label>Contraseña<input type="password" autoComplete="current-password" value={password} onChange={e=>setPassword(e.target.value)} required/></label>
   <button className="primary wide" disabled={busy}>{busy?'Ingresando…':'Ingresar'}</button>
  </form>
  </main>;

 return <div className="shell">
  <aside className="sidebar">
   <div className="brand"><div className="logo small" aria-hidden="true">M</div><div><strong>MoviWallet</strong><span>Administración</span></div></div>
   <nav aria-label="Secciones">
    {GROUPS.map(([group,items])=><div key={group} className="navgroup"><span className="navlabel">{group}</span>
     {items.map(([key,label])=><button key={key} className="navitem" aria-current={tab===key?'page':undefined} onClick={()=>{setTab(key);setMessage('');if(key==='registry'&&!registry)run(async()=>setRegistry(await api('/admin/registry')))}}>
      <Icon name={key}/><span>{label}</span>{key==='applications'&&pending>0&&<span className="count" aria-label={pending+' pendientes'}>{pending}</span>}
     </button>)}
    </div>)}
   </nav>
   <button className="ghost" onClick={()=>run(async()=>{await api('/auth/logout',{});signOut()})}><Icon name="logout"/>Cerrar sesión</button>
  </aside>

  <main className="content">
   <header className="top">
    <div><h1>{TITLES[tab][0]}</h1><p className="muted">{TITLES[tab][1]}</p></div>
    <button className="secondary" disabled={busy} onClick={()=>run(async()=>{await refresh();ok('Datos actualizados')})}><Icon name="refresh"/>Actualizar</button>
   </header>
   {message&&<p role={tone==='bad'?'alert':'status'} className={'notice '+tone}>{message}<button className="close" aria-label="Cerrar aviso" onClick={()=>setMessage('')}>×</button></p>}
   {busy&&<div className="loading" role="progressbar" aria-label="Cargando"/>}

   {data&&<section className="card">
    {tab==='applications'&&<>
     <div className="filters" role="group" aria-label="Filtrar por estado">
      {[['ALL','Todas'],['PENDING','En revisión'],['APPROVED','Aprobadas'],['REJECTED','Rechazadas']].map(([k,l])=><button key={k} className="chip" aria-pressed={filter===k} onClick={()=>setFilter(k)}>{l} <span className="chipcount">{(data.applications??[]).filter((r:Row)=>k==='ALL'||r.effective_status===k).length}</span></button>)}
     </div>
     <div className="table"><table>
      <thead><tr><th>Persona</th><th>Solicitud</th><th>Detalle</th><th>Estado</th><th>Vigencia</th><th><span className="sr">Acción</span></th></tr></thead>
      <tbody>{apps.map((r:Row)=><tr key={r.id}>
       <td><strong>{r.name}</strong><small className="email" title={r.email}>{r.email}</small></td>
       <td>{KIND[r.kind]??r.kind}<small className="ref">N.º {r.document_ref}</small></td>
       <td>{r.evidence}{r.photos&&<small>Incluye fotos</small>}</td>
       <td><Badge status={r.effective_status}/>{r.reason&&<small>{r.reason}</small>}<small>{SOURCE[r.provider]??''}</small></td>
       <td>{r.expires_at?new Date(r.expires_at).toLocaleDateString('es-PE'):'—'}</td>
       <td>{r.status==='PENDING'&&<button className="primary" disabled={busy} onClick={()=>{setPhotos({});setReview(r);setReason('')}}>Revisar</button>}
        {r.status==='APPROVED'&&<button className="secondary" disabled={busy} onClick={()=>{setPhotos({});setReview(r);setReason('')}}>Gestionar</button>}</td>
      </tr>)}</tbody>
     </table></div>
     {apps.length===0&&<p className="empty">No hay solicitudes en esta vista.</p>}
    </>}

    {tab==='dashboard'&&<>
     <div className="kpis">
      {data.totals.map((r:Row)=><div className="kpi" key={r.type+(r.operator_id??'')}>
       <span className="muted">{ENTRY[String(r.type)]??r.type}{r.operator_id?' · '+(OPERATOR[r.operator_id]??r.operator_id):''}</span>
       <strong>{money(Number(r.total))}</strong>
       <span>{r.count} operaciones</span>
       <progress aria-label={(ENTRY[String(r.type)]??r.type)+': '+r.count+' operaciones'} value={r.count} max={Math.max(1,...data.totals.map((v:Row)=>v.count))}/>
      </div>)}
     </div>
     {!data.totals.length&&<p className="empty">Aún no hay operaciones.</p>}
     <p className="muted">Un envío y su recepción son las dos caras de la misma transferencia.</p>
     <h2 style={{marginTop:24}}>Pasajes de emergencia pendientes</h2>
     {data.advances?.length?<div className="table"><table>
      <thead><tr><th>Persona</th><th>Debe</th><th>Se cobra a la tarjeta</th><th>Tarjeta</th><th>Estado</th></tr></thead>
      <tbody>{data.advances.map((r:Row)=><tr key={r.email}>
       <td><strong>{r.name}</strong><small className="email" title={r.email}>{r.email}</small></td><td>{money(r.debt)}</td>
       <td>{r.debt_since?date(new Date(new Date(r.debt_since).getTime()+72*3600000).toISOString()):'—'}</td>
       <td>{r.brand?r.brand+' •••• '+r.last4:'—'}</td>
       <td>{r.advance_blocked?<span className="badge bad">✖ Cobro rechazado</span>:<span className="badge warn">⏳ Por pagar</span>}</td>
      </tr>)}</tbody></table></div>:<p className="empty">No hay pasajes de emergencia pendientes.</p>}
     <div className="actions">{['xlsx','pdf'].map(f=><button className="secondary" key={f} onClick={()=>run(async()=>{await download(f);ok('Reporte descargado')})}><Icon name="download"/>Descargar {f==='xlsx'?'Excel':'PDF'}</button>)}</div>
    </>}

    {tab==='pricing'&&<form className="form" key={JSON.stringify(data.pricing)} onSubmit={e=>{e.preventDefault();const form=new FormData(e.currentTarget);const n=(k:string)=>Number(form.get(k));run(async()=>{await api('/admin/pricing',{a:Math.round(n('a')*100),b:Math.round(n('b')*100),start_hour:n('start_hour'),end_hour:n('end_hour')});await refresh();ok('Tarifas actualizadas')})}}>
     <div className="grid2">{['a','b'].map(k=><label key={k}>{OPERATOR[k.toUpperCase()]} en soles<input name={k} type="number" min="0.02" max="100" step="0.02" required defaultValue={data.pricing[k]/100}/></label>)}</div>
     <fieldset><legend>Horario de medio pasaje (hora de Lima)</legend>
      <p className="muted">Para universitarios y estudiantes de instituto. Fuera de este horario pagan tarifa completa. Los escolares tienen medio pasaje todo el día.</p>
      <div className="grid2">
       <label>Hora de inicio<input name="start_hour" required type="number" min="0" max="23" defaultValue={data.pricing.start_hour}/></label>
       <label>Hora de fin<input name="end_hour" required type="number" min="1" max="24" defaultValue={data.pricing.end_hour}/><small>Hasta esta hora, sin incluirla.</small></label>
      </div>
     </fieldset>
     <button className="primary" disabled={busy}>Guardar tarifas</button>
    </form>}

    {tab==='entries'&&<div className="table"><table>
     <thead><tr><th>Usuario</th><th>Operación</th><th>Importe</th><th>Saldo después</th><th>Descuento</th><th>Fecha</th></tr></thead>
     <tbody>{data.entries.map((r:Row)=><tr key={r.id}>
      <td>{r.email}</td><td>{ENTRY[r.type]??r.type}{r.operator_id?' · '+(OPERATOR[r.operator_id]??r.operator_id):''}{r.advance>0&&<small>Adelantado {money(r.advance)}</small>}{r.type==='REPAY'&&<small>{r.peer==='RECARGA'?'Con su recarga':'Con '+String(r.peer).replace('TARJETA ','')}</small>}{r.type==='TOPUP'&&r.peer&&<small>Con {String(r.peer).replace('TARJETA ','')}</small>}</td>
      <td className={['TOPUP','RECEIVED'].includes(r.type)?'in':''}>{['TOPUP','RECEIVED'].includes(r.type)?'+ ':'− '}{money(r.amount)}</td>
      <td>{money(r.balance_after)}</td><td>{money(r.profile_discount+r.transfer_discount)}</td><td>{date(r.created_at)}</td>
     </tr>)}</tbody>
    </table></div>}

    {tab==='credentials'&&<div className="table"><table>
     <thead><tr><th>Usuario</th><th>Identificador</th><th>Estado</th><th><span className="sr">Acción</span></th></tr></thead>
     <tbody>{data.credentials.map((r:Row)=><tr key={r.id}>
      <td>{r.email}</td><td><code>{r.id}</code></td><td><Badge status={r.revoked?'REVOKED':'APPROVED'}/></td>
      <td>{!r.revoked&&<button className="danger" disabled={busy} onClick={()=>{if(confirm('¿Revocar este celular? La persona deberá vincularlo otra vez.'))run(async()=>{await api('/credentials/'+r.id+'/revoke',{});await refresh();ok('Celular desvinculado')})}}>Revocar</button>}</td>
     </tr>)}</tbody>
    </table></div>}

    {tab==='audit'&&<div className="table"><table>
     <thead><tr><th>Fecha</th><th>Acción</th><th>Responsable</th><th>Motivo</th></tr></thead>
     <tbody>{data.audit.map((r:Row)=><tr key={r.id}><td>{date(r.created_at)}</td><td>{AUDIT[r.action]??r.action}</td><td><code>{r.actor_id}</code></td><td>{r.detail}</td></tr>)}</tbody>
    </table></div>}


    {tab==='registry'&&registry&&<>
     <p className="muted">Agrega aquí a las personas de cada padrón. Cuando se registren en la app con ese DNI y envíen su solicitud, se aprobará sola; si ya tenían una pendiente, se aprueba al guardar.</p>
     {(()=>{const day=(v:string)=>new Date(v).toLocaleDateString('es-PE',{timeZone:'UTC'});
      const head=(kind:string)=><div className="rowhead"><h2>{REGISTRY[kind].title}</h2><button className="secondary" disabled={busy} onClick={()=>{setMessage('');setAdding({kind,form:REGISTRY[kind].initial()})}}>+ Agregar persona</button></div>;
      const remove=(kind:string,r:Row)=><td><button className="danger small" disabled={busy} aria-label={'Quitar '+r.dni} onClick={()=>{if(confirm('¿Quitar el DNI '+r.dni+' de este padrón? Las aprobaciones ya dadas no cambian.'))run(async()=>{await api('/admin/registry/'+kind+'/remove',{dni:r.dni,...(kind==='estudiantes'?{nivel:r.nivel}:{})});setRegistry(await api('/admin/registry'));ok('Persona quitada del padrón')})}}>Quitar</button></td>;
      const act=<th><span className="sr">Acción</span></th>;
      return <>
      {head('identidad')}
      <div className="table"><table><thead><tr><th>DNI</th><th>Nombres</th><th>Apellidos</th><th>Nacimiento</th><th>Estado</th>{act}</tr></thead>
       <tbody>{registry.identidad.map((r:Row)=><tr key={r.dni}><td>{r.dni}</td><td>{r.nombres}</td><td>{r.apellido_paterno} {r.apellido_materno}</td><td>{day(r.nacimiento)}</td><td>{r.vigente?<span className="badge ok">✔ Vigente</span>:<span className="badge bad">✖ No vigente</span>}</td>{remove('identidad',r)}</tr>)}</tbody></table></div>
      {head('estudiantes')}
      <div className="table"><table><thead><tr><th>DNI</th><th>Nivel</th><th>Institución</th><th>Código</th><th>Vence</th>{act}</tr></thead>
       <tbody>{registry.estudiantes.map((r:Row)=><tr key={r.dni+r.nivel}><td>{r.dni}</td><td>{KIND[r.nivel]}</td><td>{r.institucion}</td><td>{r.codigo}</td><td>{day(r.vence)}</td>{remove('estudiantes',r)}</tr>)}</tbody></table></div>
      {head('pnp')}
      <div className="table"><table><thead><tr><th>DNI</th><th>Carné</th><th>Grado</th><th>Estado</th>{act}</tr></thead>
       <tbody>{registry.pnp.map((r:Row)=><tr key={r.dni}><td>{r.dni}</td><td>{r.carne}</td><td>{r.grado}</td><td>{r.en_actividad?<span className="badge ok">✔ En actividad</span>:<span className="badge bad">✖ En retiro</span>}</td>{remove('pnp',r)}</tr>)}</tbody></table></div>
      {head('conadis')}
      <div className="table"><table><thead><tr><th>DNI</th><th>Carné</th><th>Grado</th><th>Vence</th>{act}</tr></thead>
       <tbody>{registry.conadis.map((r:Row)=><tr key={r.dni}><td>{r.dni}</td><td>{r.carne}</td><td>{r.grado.charAt(0)+r.grado.slice(1).toLowerCase()}</td><td>{day(r.vence)}</td>{remove('conadis',r)}</tr>)}</tbody></table></div>
      </>})()}
    </>}
    {tab!=='applications'&&Array.isArray(data[tab])&&data[tab].length===0&&<p className="empty">Aún no hay registros.</p>}
   </section>}
   </main>

  {adding&&<div className="modal" role="dialog" aria-modal="true" aria-labelledby="add-title" onKeyDown={e=>{if(e.key==='Escape')setAdding(null)}}><form className="card" onSubmit={e=>{e.preventDefault();run(async()=>{
    const r=await api('/admin/registry/'+adding.kind,adding.form);setAdding(null);setRegistry(await api('/admin/registry'));await refresh();
    ok(r.revalidated===1?'Persona guardada. Se aprobó 1 solicitud pendiente.':r.revalidated>1?'Persona guardada. Se aprobaron '+r.revalidated+' solicitudes pendientes.':'Persona guardada. Cuando se registre y envíe su solicitud, se aprobará sola.');
   })}}>
   <h2 id="add-title">Agregar a {REGISTRY[adding.kind].title}</h2>
   {message&&<p role="alert" className={'notice '+tone}>{message}</p>}
   {REGISTRY[adding.kind].fields.map(f=>{const set=(v:unknown)=>setAdding(a=>a&&{...a,form:{...a.form,[f.k]:v}});const v=adding.form[f.k];
    if(f.type==='check')return <label key={f.k} className="check"><input type="checkbox" checked={!!v} onChange={e=>set(e.target.checked)}/> {f.label}</label>;
    if(f.type==='select')return <label key={f.k}>{f.label}<select value={v??''} onChange={e=>set(e.target.value)}>{f.options!.map(([val,l])=><option key={val} value={val}>{l}</option>)}</select></label>;
    return <label key={f.k}>{f.label}<input type={f.type==='date'?'date':'text'} required value={v??''} pattern={f.pattern} inputMode={f.k==='dni'?'numeric':undefined} maxLength={f.k==='dni'?8:120} autoFocus={f.k==='dni'} onChange={e=>set(f.k==='dni'?e.target.value.replace(/\D/g,''):e.target.value)}/>{f.hint&&<small>{f.hint}</small>}</label>})}
   <div className="actions"><button className="primary" disabled={busy}>{busy?'Guardando…':'Guardar'}</button><button type="button" className="ghost" onClick={()=>setAdding(null)}>Cancelar</button></div>
  </form></div>}
  {review&&<div className="modal" role="dialog" aria-modal="true" aria-labelledby="review-title" onKeyDown={e=>{if(e.key==='Escape')setReview(null)}}><form className="card" onSubmit={e=>e.preventDefault()}>
   <h2 id="review-title">{review.status==='PENDING'?'Revisar':'Gestionar'}: {KIND[review.kind]??review.kind}</h2>
   <dl className="facts">
    <dt>Persona</dt><dd>{review.name}<small>{review.email}</small></dd>
    <dt>Documento</dt><dd>{review.document_ref}</dd>
    <dt>Detalle</dt><dd>{review.evidence}</dd>
    <dt>Estado</dt><dd><Badge status={review.effective_status}/></dd>
   </dl>
   {review.photos&&photos.id!==review.id&&<button type="button" className="secondary" onClick={()=>run(async()=>setPhotos({id:review.id,...await api('/admin/photos/'+review.id)}))}>Ver fotografías</button>}
   {photos.id===review.id&&<div className="photos">{['documentPhoto','portrait'].map(k=>photos[k]&&<figure key={k}><img alt={k==='portrait'?'Foto del rostro':'Foto del documento'} src={'data:image/jpeg;base64,'+photos[k]}/><figcaption>{k==='portrait'?'Rostro':'Documento'}</figcaption></figure>)}</div>}
   <label>Motivo de la decisión<textarea autoFocus required minLength={5} maxLength={500} value={reason} onChange={e=>setReason(e.target.value)} placeholder="Ej.: Datos legibles y vigentes"/><small>La persona verá este motivo en su app.</small></label>
   {review.provider&&<p className="muted">Origen: {SOURCE[review.provider]??review.provider}</p>}
   {review.status==='PENDING'&&<label>Vigencia hasta<input type="date" value={expiry} onChange={e=>setExpiry(e.target.value)}/></label>}
   <div className="actions">
    {(review.status==='PENDING'?['APPROVED','REJECTED']:['REVOKED']).map(status=><button key={status} className={status==='APPROVED'?'primary':'danger'} disabled={busy||reason.trim().length<5} onClick={()=>run(async()=>{
     await api('/admin/applications/'+review.id+'/review',{status,reason,...(status==='APPROVED'?{expiresAt:new Date(expiry+'T23:59:59Z').toISOString()}:{})});
     setReview(null);await refresh();ok('Decisión guardada');
    })}>{{APPROVED:'Aprobar',REJECTED:'Rechazar',REVOKED:'Revocar'}[status]}</button>)}
    <button type="button" className="ghost" onClick={()=>setReview(null)}>Cancelar</button>
   </div>
  </form></div>}
 </div>;
}

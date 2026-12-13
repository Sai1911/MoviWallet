'use client';
import {useState} from 'react';

type Row=Record<string,any>;

const base=process.env.NEXT_PUBLIC_API_URL??'http://localhost:3001/api/v1';
const money=(n:number)=>'S/ '+(n/100).toFixed(2);
const date=(v:string)=>new Date(v).toLocaleString('es-PE',{dateStyle:'medium',timeStyle:'short'});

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
const AUDIT:Record<string,string>={ADVANCE_CARD_CHARGED:'Cobró un pasaje de emergencia a la tarjeta',ADVANCE_CARD_DECLINED:'La tarjeta rechazó el cobro del pasaje de emergencia',AUTO_APPROVED:'Aprobación automática por padrón',AUTO_REJECTED:'Rechazo automático por padrón',REVIEW_APPROVED:'Aprobó una solicitud',REVIEW_REJECTED:'Rechazó una solicitud',REVIEW_REVOKED:'Anuló una aprobación',PRICING:'Cambió las tarifas',BIND_DEVICE:'Vinculó un celular',REVOKE_CREDENTIAL:'Desvinculó un celular',VIEW_EVIDENCE:'Vio fotos de una solicitud',EMAIL_VERIFY:'Verificó su correo',EMAIL_RESET:'Cambió su contraseña'};
const TABS:[string,string,string][]=[
 ['applications','Solicitudes','🪪'],['dashboard','Resumen y reportes','📊'],['pricing','Tarifas','🚌'],
 ['entries','Movimientos','💳'],['credentials','Credenciales','📱'],['registry','Padrones','🗃'],['audit','Auditoría','🗂'],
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
 const ok=(text:string)=>{setTone('ok');setMessage(text)};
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
    {TABS.map(([key,label,icon])=><button key={key} className="navitem" aria-pressed={tab===key} onClick={()=>{setTab(key);if(key==='registry'&&!registry)run(async()=>setRegistry(await api('/admin/registry')))}}>
     <span aria-hidden="true">{icon}</span><span>{label}</span>{key==='applications'&&pending>0&&<span className="count" aria-label={pending+' pendientes'}>{pending}</span>}
    </button>)}
   </nav>
   <button className="ghost" onClick={()=>run(async()=>{await api('/auth/logout',{});signOut()})}>Cerrar sesión</button>
  </aside>

  <main className="content">
   <header className="top">
    <div><h1>{TITLES[tab][0]}</h1><p className="muted">{TITLES[tab][1]}</p></div>
    <button className="secondary" disabled={busy} onClick={()=>run(async()=>{await refresh();ok('Datos actualizados')})}><span aria-hidden="true">↻ </span>Actualizar</button>
   </header>
   {message&&<p role={tone==='bad'?'alert':'status'} className={'notice '+tone}>{message}<button className="close" aria-label="Cerrar aviso" onClick={()=>setMessage('')}>×</button></p>}
   {busy&&<div className="loading" role="progressbar" aria-label="Cargando"/>}

   {data&&<section className="card">
    {tab==='applications'&&<>
     <div className="filters" role="group" aria-label="Filtrar por estado">
      {[['ALL','Todas'],['PENDING','En revisión'],['APPROVED','Aprobadas'],['REJECTED','Rechazadas']].map(([k,l])=><button key={k} className="chip" aria-pressed={filter===k} onClick={()=>setFilter(k)}>{l}</button>)}
     </div>
     <div className="table"><table>
      <thead><tr><th>Persona</th><th>Solicitud</th><th>Detalle</th><th>Estado</th><th>Vigencia</th><th><span className="sr">Acción</span></th></tr></thead>
      <tbody>{apps.map((r:Row)=><tr key={r.id}>
       <td><strong>{r.name}</strong><small>{r.email}</small></td>
       <td>{KIND[r.kind]??r.kind}<small>N.º {r.document_ref}</small></td>
       <td>{r.evidence}{r.photos&&<small>📎 Incluye fotos</small>}</td>
       <td><Badge status={r.effective_status}/>{r.reason&&<small>{r.reason}</small>}<small>{SOURCE[r.provider]??''}</small></td>
       <td>{r.expires_at?new Date(r.expires_at).toLocaleDateString('es-PE'):'—'}</td>
       <td>{['PENDING','APPROVED'].includes(r.status)&&<button className="primary" disabled={busy} onClick={()=>{setPhotos({});setReview(r);setReason('')}}>Revisar</button>}</td>
      </tr>)}</tbody>
     </table></div>
     {apps.length===0&&<p className="empty">No hay solicitudes en esta vista.</p>}
    </>}

    {tab==='dashboard'&&<>
     <div className="kpis">
      {data.totals.map((r:Row)=><div className="kpi" key={r.type+(r.operator_id??'')}>
       <span className="muted">{ENTRY[String(r.type)]??r.type}{r.operator_id?' · Empresa '+r.operator_id:''}</span>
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
       <td><strong>{r.name}</strong><small>{r.email}</small></td><td>{money(r.debt)}</td>
       <td>{r.debt_since?date(new Date(new Date(r.debt_since).getTime()+72*3600000).toISOString()):'—'}</td>
       <td>{r.brand?r.brand+' •••• '+r.last4:'—'}</td>
       <td>{r.advance_blocked?<span className="badge bad">✖ Cobro rechazado</span>:<span className="badge warn">⏳ Por pagar</span>}</td>
      </tr>)}</tbody></table></div>:<p className="empty">No hay pasajes de emergencia pendientes.</p>}
     <div className="actions">{['xlsx','pdf'].map(f=><button className="secondary" key={f} onClick={()=>run(async()=>{await download(f);ok('Reporte descargado')})}><span aria-hidden="true">⬇ </span>Descargar {f==='xlsx'?'Excel':'PDF'}</button>)}</div>
    </>}

    {tab==='pricing'&&<form className="form" key={JSON.stringify(data.pricing)} onSubmit={e=>{e.preventDefault();const form=new FormData(e.currentTarget);const n=(k:string)=>Number(form.get(k));run(async()=>{await api('/admin/pricing',{a:Math.round(n('a')*100),b:Math.round(n('b')*100),start_hour:n('start_hour'),end_hour:n('end_hour')});await refresh();ok('Tarifas actualizadas')})}}>
     <div className="grid2">{['a','b'].map(k=><label key={k}>Empresa {k.toUpperCase()} en soles<input name={k} type="number" min="0.02" max="100" step="0.02" required defaultValue={data.pricing[k]/100}/></label>)}</div>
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
      <td>{r.email}</td><td>{ENTRY[r.type]??r.type}{r.operator_id?' · Empresa '+r.operator_id:''}{r.advance>0&&<small>Adelantado {money(r.advance)}</small>}{r.type==='REPAY'&&<small>{r.peer==='RECARGA'?'Con su recarga':'Con '+String(r.peer).replace('TARJETA ','')}</small>}<small>{r.id}</small></td>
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
     <h2>Identidad</h2>
     <div className="table"><table><thead><tr><th>DNI</th><th>Nombres</th><th>Apellidos</th><th>Nacimiento</th></tr></thead>
      <tbody>{registry.identidad.map((r:Row)=><tr key={r.dni}><td>{r.dni}</td><td>{r.nombres}</td><td>{r.apellido_paterno} {r.apellido_materno}</td><td>{new Date(r.nacimiento).toLocaleDateString('es-PE',{timeZone:'UTC'})}</td></tr>)}</tbody></table></div>
     <h2>Matrícula de estudiantes</h2>
     <div className="table"><table><thead><tr><th>DNI</th><th>Nivel</th><th>Institución</th><th>Código</th><th>Vence</th></tr></thead>
      <tbody>{registry.estudiantes.map((r:Row)=><tr key={r.dni+r.nivel}><td>{r.dni}</td><td>{KIND[r.nivel]}</td><td>{r.institucion}</td><td>{r.codigo}</td><td>{new Date(r.vence).toLocaleDateString('es-PE',{timeZone:'UTC'})}</td></tr>)}</tbody></table></div>
     <h2>Policía en actividad</h2>
     <div className="table"><table><thead><tr><th>DNI</th><th>Carné</th><th>Grado</th><th>Estado</th></tr></thead>
      <tbody>{registry.pnp.map((r:Row)=><tr key={r.dni}><td>{r.dni}</td><td>{r.carne}</td><td>{r.grado}</td><td>{r.en_actividad?<span className="badge ok">✔ En actividad</span>:<span className="badge bad">✖ En retiro</span>}</td></tr>)}</tbody></table></div>
     <h2>CONADIS</h2>
     <div className="table"><table><thead><tr><th>DNI</th><th>Carné</th><th>Grado</th><th>Vence</th></tr></thead>
      <tbody>{registry.conadis.map((r:Row)=><tr key={r.dni}><td>{r.dni}</td><td>{r.carne}</td><td>{r.grado.charAt(0)+r.grado.slice(1).toLowerCase()}</td><td>{new Date(r.vence).toLocaleDateString('es-PE',{timeZone:'UTC'})}</td></tr>)}</tbody></table></div>
    </>}
    {tab!=='applications'&&Array.isArray(data[tab])&&data[tab].length===0&&<p className="empty">Aún no hay registros.</p>}
   </section>}
   </main>

  {review&&<div className="modal" role="dialog" aria-modal="true" aria-labelledby="review-title"><form className="card" onSubmit={e=>e.preventDefault()}>
   <h2 id="review-title">Revisar: {KIND[review.kind]??review.kind}</h2>
   <dl className="facts">
    <dt>Persona</dt><dd>{review.name}<small>{review.email}</small></dd>
    <dt>Documento</dt><dd>{review.document_ref}</dd>
    <dt>Detalle</dt><dd>{review.evidence}</dd>
    <dt>Estado</dt><dd><Badge status={review.effective_status}/></dd>
   </dl>
   {review.photos&&photos.id!==review.id&&<button type="button" className="secondary" onClick={()=>run(async()=>setPhotos({id:review.id,...await api('/admin/photos/'+review.id)}))}>Ver fotografías</button>}
   {photos.id===review.id&&<div className="photos">{['documentPhoto','portrait'].map(k=>photos[k]&&<figure key={k}><img alt={k==='portrait'?'Foto del rostro':'Foto del documento'} src={'data:image/jpeg;base64,'+photos[k]}/><figcaption>{k==='portrait'?'Rostro':'Documento'}</figcaption></figure>)}</div>}
   <label>Motivo de la decisión<textarea required minLength={5} maxLength={500} value={reason} onChange={e=>setReason(e.target.value)} placeholder="Ej.: Datos legibles y vigentes"/><small>La persona verá este motivo en su app.</small></label>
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

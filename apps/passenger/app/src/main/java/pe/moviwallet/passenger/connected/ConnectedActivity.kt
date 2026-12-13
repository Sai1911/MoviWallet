package pe.moviwallet.passenger.connected

import android.os.Bundle
import pe.moviwallet.passenger.ui.components.*
import androidx.compose.ui.Alignment
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.draw.scale
import android.nfc.NfcAdapter
import android.nfc.cardemulation.CardEmulation
import android.content.ComponentName
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.biometric.BiometricPrompt
import androidx.biometric.BiometricManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.UUID
import pe.moviwallet.passenger.ui.theme.MoviWalletTheme

class ConnectedActivity:FragmentActivity(){
 private lateinit var session:SecureSession
 private var base by mutableStateOf("http://10.0.2.2:3001")
 private var token by mutableStateOf("")
 private var credential by mutableStateOf("")
 private var wallet by mutableStateOf<JSONObject?>(null)
 private var message by mutableStateOf("")
 private var mood by mutableStateOf(MoviMood.IDLE)
 private var busy by mutableStateOf(false)
 private var pending by mutableStateOf<JSONObject?>(null)
 private var doc by mutableStateOf<String?>(null)
 private var portrait by mutableStateOf<String?>(null)
 private var dialog by mutableStateOf("")
 private var destination by mutableStateOf("")
 private var amountText by mutableStateOf("")
 private var filter by mutableStateOf("Todos")
 private var confirmSend by mutableStateOf(false)
 private val documentPicker=registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()){uri->uri?.let{photo(it,false)}}
 private val portraitPicker=registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()){uri->uri?.let{photo(it,true)}}
 private fun photo(uri:android.net.Uri,face:Boolean)=task{
  val data=withContext(Dispatchers.IO){
   val options=android.graphics.BitmapFactory.Options().apply{inJustDecodeBounds=true}
   contentResolver.openInputStream(uri)?.use{android.graphics.BitmapFactory.decodeStream(it,null,options)}
   require(options.outWidth>0&&options.outHeight>0){"No se pudo leer la imagen"}
   options.inJustDecodeBounds=false
   while(maxOf(options.outWidth,options.outHeight)/options.inSampleSize.coerceAtLeast(1)>1280)options.inSampleSize=options.inSampleSize.coerceAtLeast(1)*2
   val bitmap=contentResolver.openInputStream(uri)?.use{android.graphics.BitmapFactory.decodeStream(it,null,options)}?:error("Selecciona otra imagen")
   val bytes=java.io.ByteArrayOutputStream()
   try{bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG,78,bytes)}finally{bitmap.recycle()}
   require(bytes.size()<=800000){"Selecciona una foto más pequeña"}
   android.util.Base64.encodeToString(bytes.toByteArray(),android.util.Base64.NO_WRAP)
  }
  if(face)portrait=data else doc=data
  message="Foto adjunta"
 }
 private fun transfer(body:JSONObject)=task{
  if(pending==null){pending=body;pendingKey=UUID.randomUUID().toString();save()}
  check(pending?.has("email")==true)
  try{api("/transfers",pending,pendingKey)}catch(e:ApiError){
   if(e.status==400||e.status==409){pending=null;pendingKey="";save()}
   throw e
  }
  pending=null;pendingKey="";save();destination="";amountText="";dialog=""
  wallet=api("/wallet");message="Transferencia realizada";mood=MoviMood.HAPPY
 }
 private fun movement(e:JSONObject)=when(e.getString("type")){
  "TOPUP"->"Recarga"
  "SENT"->"Envío a "+e.optString("peer")
  "RECEIVED"->"Recibido de "+e.optString("peer")
  else->"Viaje "+e.optString("operator_id")
 }
 @Composable private fun actions(){
  if(dialog.isBlank())return
  var address by remember(dialog){mutableStateOf(if(dialog=="verify")accountEmail else "")}
  var code by remember(dialog){mutableStateOf("")}
  var password by remember(dialog){mutableStateOf("")}
  val purpose=dialog
  val amount=runCatching {amountText.trim().replace(',','.').toBigDecimal().movePointRight(2).intValueExact()}.getOrDefault(0)
  AlertDialog(onDismissRequest={if(!busy){dialog="";confirmSend=false}},title={Text(when(purpose){"send"->"Enviar saldo";"verify"->"Verificar correo";else->"Recuperar contraseña"})},text={
   Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
    if(purpose=="send"){
     if(confirmSend)Text("Vas a enviar "+money(amount)+" a "+destination+". Revisa la dirección antes de confirmar.")
     else{
      OutlinedTextField(destination,{destination=it.trim()},label={Text("Correo de destino")},singleLine=true)
      OutlinedTextField(amountText,{amountText=it.take(10)},label={Text("Monto en soles")},singleLine=true)
     }
    }else{
     OutlinedTextField(address,{address=it.trim()},enabled=purpose!="verify"&&!busy,label={Text("Correo de tu cuenta")},singleLine=true)
     TextButton(enabled=!busy&&address.isNotBlank(),onClick={task{
      api("/auth/code",JSONObject().put("email",address).put("purpose",purpose))
      message="Si la cuenta existe, recibirás un código válido por 10 minutos. Espera un minuto antes de pedir otro."
     }}){Text("Solicitar código")}
     OutlinedTextField(code,{code=it.filter(Char::isDigit).take(8)},label={Text("Código de 8 dígitos")},singleLine=true)
     if(purpose=="reset")OutlinedTextField(password,{password=it},label={Text("Nueva contraseña, mínimo 12 caracteres")},visualTransformation=PasswordVisualTransformation(),singleLine=true)
    }
    if(message.isNotBlank())Text(message)
   }
  },confirmButton={TextButton(enabled=!busy&&if(purpose=="send")amount in 1..1000000&&destination.contains("@")&&pending==null else code.length==8&&(purpose!="reset"||password.length>=12),onClick={
   if(purpose=="send"){
    if(confirmSend){confirmSend=false;dialog="";transfer(JSONObject().put("email",destination).put("amount",amount))}
    else confirmSend=true
   }else task{
    val b=JSONObject().put("email",address).put("purpose",purpose).put("code",code)
    if(purpose=="reset")b.put("password",password)
    api("/auth/confirm",b);dialog=""
    if(purpose=="verify")wallet=api("/wallet") else {credential="";save()}
    message=if(purpose=="verify")"Correo verificado" else "Contraseña actualizada. Ingresa con la nueva contraseña."
   }
  }){Text(if(purpose=="send"&&!confirmSend)"Revisar" else "Confirmar")}},dismissButton={TextButton(enabled=!busy,onClick={dialog="";confirmSend=false}){Text("Cancelar")}})
 }
 private var pendingKey=""
 private var accountEmail=""
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);session=SecureSession(this);val saved=session.load();base=saved.optString("base",base);token=saved.optString("token");credential=saved.optString("credential");pending=saved.optJSONObject("pending");pendingKey=saved.optString("pendingKey");accountEmail=saved.optString("email");setContent { MoviWalletTheme { Screen() } };if(token.isNotBlank())refresh()}
 override fun onResume(){super.onResume();NfcAdapter.getDefaultAdapter(this)?.let { runCatching {CardEmulation.getInstance(it).setPreferredService(this,ComponentName(this,PassService::class.java))} }}
 override fun onPause(){super.onPause();NfcAdapter.getDefaultAdapter(this)?.let {runCatching {CardEmulation.getInstance(it).unsetPreferredService(this)}}}
 override fun onStop(){super.onStop();PassGate.close()}
 private fun save(){session.save(JSONObject().put("base",base).put("token",token).put("credential",credential).put("pending",pending).put("pendingKey",pendingKey).put("email",accountEmail))}
 private suspend fun api(path:String,body:JSONObject?=null,key:String?=null)=withContext(Dispatchers.IO){LocalApi.request(base,path,token,body,key)}
 private fun task(block:suspend()->Unit){if(busy)return;busy=true;message="";mood=MoviMood.IDLE;lifecycleScope.launch {try{block()}catch(e:Exception){mood=MoviMood.WORRIED;if(e is ApiError&&e.status==401){token="";wallet=null;PassGate.close();save()};message=e.message?:"No se pudo conectar"}finally{busy=false}}}
 private fun refresh()=task{wallet=api("/wallet")
  val ids=wallet!!.getJSONArray("credentials")
  if(credential.isNotBlank()&&(0 until ids.length()).none{val item=ids.getJSONObject(it);item.getString("id")==credential&&!item.getBoolean("revoked")}){credential="";PassGate.close();save()}
  message="Saldo y solicitudes actualizados"}
 private fun auth(register:Boolean,name:String,document:String,email:String,password:String)=task{
  check(pending==null||accountEmail==email.trim().lowercase()) { "Ingresa con la misma cuenta para confirmar tu operación pendiente" };val b=JSONObject().put("email",email.trim()).put("password",password);if(register)b.put("name",name.trim()).put("document",document.trim())
  val result=api(if(register)"/auth/register" else "/auth/login",b)
  if(result.getJSONObject("user").getString("role")!="USER") {withContext(Dispatchers.IO){LocalApi.request(base,"/auth/logout",result.getString("token"),JSONObject())};error("Utiliza una cuenta de pasajero")}
  if(accountEmail!=email.trim().lowercase())credential="";accountEmail=email.trim().lowercase();token=result.getString("token");save();wallet=api("/wallet")
 }
 private fun topup(amount:Int,scenario:String)=task {
  if(pending==null){pending=JSONObject().put("amount",amount).put("scenario",scenario);pendingKey=UUID.randomUUID().toString();save()}
  val result=try{api("/topups",pending,pendingKey)}catch(e:ApiError){if(e.status==400||e.status==409){pending=null;pendingKey="";save()};throw e};pending=null;pendingKey="";save();wallet=api("/wallet");mood=if(result.optString("status")=="APPROVED")MoviMood.HAPPY else MoviMood.WORRIED;message=if(result.optString("status")=="APPROVED")"Recarga aprobada" else "Recarga rechazada, sin abono"
 }
 private fun bind()=task{val publicKey=PassKeys.publicKey();val r=api("/credentials",JSONObject().put("publicKey",publicKey));credential=r.getString("id");save();wallet=api("/wallet");message="Dispositivo vinculado. Las credenciales anteriores se revocaron."}
 private fun unlock(){
  if(credential.isBlank()){message="Vincula primero el dispositivo";return}
  if(NfcAdapter.getDefaultAdapter(this)?.isEnabled!=true){message="Activa NFC en un dispositivo compatible. El emulador no realiza NFC físico.";return}
  if(BiometricManager.from(this).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)!=BiometricManager.BIOMETRIC_SUCCESS){message="Configura una huella o biometría fuerte en los ajustes del teléfono. ";return}
  val prompt=BiometricPrompt(this,ContextCompat.getMainExecutor(this),object:BiometricPrompt.AuthenticationCallback(){override fun onAuthenticationSucceeded(result:BiometricPrompt.AuthenticationResult){PassGate.open(credential);message="Pase habilitado 30 segundos. Mantén esta pantalla abierta y acerca el teléfono al lector."};override fun onAuthenticationError(code:Int,error:CharSequence){PassGate.close();message=error.toString()}})
  prompt.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("Autorizar pase MoviWallet").setSubtitle("La biometría protege el pase, no verifica tu DNI").setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG).setNegativeButtonText("Cancelar").build())
 }
 @Composable private fun MoviAction(onClick:()->Unit, enabled:Boolean=true, modifier:Modifier=Modifier, content:@Composable RowScope.()->Unit) {
  val interactions=remember { MutableInteractionSource() }
  val pressed by interactions.collectIsPressedAsState()
  val scale by animateFloatAsState(if(pressed&&!rememberReducedMotion())0.96f else 1f,label="Pulsación")
  Button(onClick=onClick,enabled=enabled,modifier=modifier.scale(scale).heightIn(min=48.dp),interactionSource=interactions,contentPadding=PaddingValues(horizontal=12.dp,vertical=8.dp),content=content)
 }
 private fun benefitName(kind:String)=when(kind){
  "IDENTITY"->"Documento de identidad"
  "UNIVERSITARIO"->"Universitario"
  "INSTITUTO"->"Estudiante de instituto"
  "ESCOLAR"->"Escolar"
  "PNP"->"Policía en actividad"
  "CONADIS"->"Discapacidad severa (CONADIS)"
  else->"Pasaje completo"
 }
 private fun statusName(status:String)=when(status){
  "PENDING"->"En revisión"
  "APPROVED"->"Aprobado"
  "REJECTED"->"Rechazado"
  "EXPIRED"->"Vencido"
  "REVOKED"->"Revocado"
  else->"Por confirmar"
 }
 @Composable private fun Screen(){
  var register by remember { mutableStateOf(false) };var name by remember{mutableStateOf("")};var document by remember{mutableStateOf("")};var email by remember{mutableStateOf(accountEmail)};var password by remember{mutableStateOf("")};var tab by remember{mutableStateOf("Billetera")};var kind by remember{mutableStateOf("IDENTITY")};var reference by remember{mutableStateOf("")};var evidence by remember{mutableStateOf("")};val scenario="SUCCESS";var connectionSettings by remember{mutableStateOf(false)};var serviceInfo by remember{mutableStateOf(false)};var receipt by remember{mutableStateOf<JSONObject?>(null)}
  actions()
  Scaffold { padding-> Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
   Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
    Mascot(when{busy->MoviMood.WAITING;mood!=MoviMood.IDLE->mood;token.isBlank()->MoviMood.WAVE;else->MoviMood.IDLE},64.dp)
    Text("MoviWallet",style=MaterialTheme.typography.headlineMedium)
   }
   TextButton(onClick={serviceInfo=true}){Text("Información del servicio")}
   if(message.isNotBlank())Text(message,color=MaterialTheme.colorScheme.primary)
   if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
   if(token.isBlank()){
    TextButton(onClick={connectionSettings=!connectionSettings}){Text("Configurar conexión")};if(connectionSettings){OutlinedTextField(base,{base=it.trim()},label={Text("Servidor local (URL)")},modifier=Modifier.fillMaxWidth(),singleLine=true,enabled=pending==null)}
    if(connectionSettings)Text("Usa la dirección del servidor de tu equipo.",style=MaterialTheme.typography.bodySmall)
    if(register){OutlinedTextField(name,{name=it},label={Text("Nombre completo")},modifier=Modifier.fillMaxWidth());OutlinedTextField(document,{document=it},label={Text("DNI, 8 dígitos")},modifier=Modifier.fillMaxWidth())}
    OutlinedTextField(email,{email=it},label={Text("Correo")},modifier=Modifier.fillMaxWidth(),singleLine=true)
    OutlinedTextField(password,{password=it},label={Text("Contraseña, mínimo 12 caracteres")},visualTransformation=PasswordVisualTransformation(),modifier=Modifier.fillMaxWidth(),singleLine=true)
    MoviAction(onClick={auth(register,name,document,email,password);password=""},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text(if(register)"Crear cuenta" else "Ingresar")}
    TextButton(onClick={message="";dialog="reset"}){Text("Olvidé mi contraseña")}
    TextButton(onClick={register=!register}){Text(if(register)"Ya tengo cuenta" else "Registrar cuenta")}

   }else{
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){TextButton(onClick={refresh()},enabled=!busy){Text("Actualizar")};TextButton(onClick={task{check(pending==null){"Confirma primero tu operación pendiente"};api("/auth/logout",JSONObject());token="";wallet=null;credential="";session.clear()}}){Text("Salir")}}
    Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){listOf("Billetera","Identidad","Pase").forEach { t->FilterChip(selected=tab==t,onClick={tab=t},label={Text(t)}) }}
    when(tab){
     "Billetera"->{
      if(wallet==null){Text(if(busy)"Consultando tu saldo…" else "Saldo no disponible. Pulsa Actualizar.")}else{pe.moviwallet.passenger.ui.components.BalanceCard(wallet!!.getJSONObject("wallet").getInt("balance"),accountEmail,benefitName(wallet!!.optString("profile")))}

      Text("¿Cuánto quieres recargar?",style=MaterialTheme.typography.titleMedium)
      Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){listOf(500,1000,2000).forEach { amount->MoviAction(onClick={topup(amount,scenario)},enabled=!busy&&pending==null&&wallet!=null){Text(money(amount))}}}
      OutlinedButton(enabled=!busy&&pending==null&&wallet!=null,onClick={message="";dialog="send"}){Text("Enviar saldo")}
      if(pending?.has("email")==true){
       Text("Hay un envío sin confirmar. Consulta su resultado antes de enviar de nuevo.")
       MoviAction(enabled=!busy,onClick={pending?.let{transfer(it)}}){Text("Consultar envío pendiente")}
      }else if(pending!=null){Text("Hay una recarga sin confirmar. Consulta el resultado antes de volver a recargar.");MoviAction(onClick={topup(1000,scenario)},enabled=!busy){Text("Consultar recarga pendiente")}}
      Text("Historial",style=MaterialTheme.typography.titleLarge)
      androidx.compose.foundation.lazy.LazyRow(horizontalArrangement=Arrangement.spacedBy(6.dp)){
       items(4){index->val label=listOf("Todos","Recargas","Viajes","Envíos y recibidos")[index]
        FilterChip(selected=filter==label,onClick={filter=label},label={Text(label)})}
      }
      val entries=wallet?.optJSONArray("entries");if(entries==null||entries.length()==0)Text("Todavía no hay movimientos.")
      for(i in 0 until (entries?.length()?:0)){val e=entries!!.getJSONObject(i);if(filter!=when(e.getString("type")){"TOPUP"->"Recargas";"TRIP"->"Viajes";else->"Envíos y recibidos"}&&filter!="Todos")continue;OutlinedCard(onClick={receipt=e},modifier=Modifier.fillMaxWidth()){Column(Modifier.padding(14.dp)){Text("${movement(e)} · ${money(e.getInt("amount"))}");Text("Saldo final: ${money(e.getInt("balance_after"))}")}}}
     }
     "Identidad"->{
      Text(wallet?.optString("name").orEmpty(),style=MaterialTheme.typography.titleLarge)
      Text(accountEmail)
      if(wallet?.optBoolean("verified")==true)Text("Correo verificado") else TextButton(onClick={message="";dialog="verify"}){Text("Verificar correo")}
      Text(if(wallet?.optBoolean("identityApproved")==true)"Documento aprobado" else "Documento pendiente de aprobación",style=MaterialTheme.typography.titleMedium)
      Text("Solicita primero la revisión de tu documento de identidad. Después puedes solicitar un beneficio. Un administrador revisará tu solicitud y su vigencia.")
      Column{listOf("IDENTITY","UNIVERSITARIO","INSTITUTO","ESCOLAR","PNP","CONADIS").forEach{v->FilterChip(selected=kind==v,onClick={kind=v},label={Text(benefitName(v))})}}
      if(kind in listOf("ESCOLAR","INSTITUTO","UNIVERSITARIO")) Text("Medio pasaje · 50 % de descuento. Indica el número de tu carné o constancia de matrícula vigente.")
      OutlinedTextField(reference,{reference=it},label={Text("Referencia del documento")},modifier=Modifier.fillMaxWidth())
      OutlinedTextField(evidence,{evidence=it},label={Text("Detalle de la solicitud, mínimo 10 caracteres")},modifier=Modifier.fillMaxWidth())
      Text("Usa imágenes ficticias. Solo administración puede consultar los adjuntos.")
      OutlinedButton(enabled=!busy,onClick={if(doc==null)documentPicker.launch("image/*") else doc=null}){Text(if(doc==null)"Adjuntar documento" else "Quitar documento")}
      OutlinedButton(enabled=!busy,onClick={if(portrait==null)portraitPicker.launch("image/*") else portrait=null}){Text(if(portrait==null)"Adjuntar retrato" else "Quitar retrato")}
      MoviAction(onClick={task{api("/applications",JSONObject().put("kind",kind).put("documentRef",reference).put("evidence",evidence).put("documentPhoto",doc).put("portrait",portrait));doc=null;portrait=null;wallet=api("/wallet");mood=MoviMood.HAPPY;message="Solicitud enviada para revisión";reference="";evidence=""}},enabled=!busy){Text("Enviar solicitud")}
      val list=wallet?.optJSONArray("applications");for(i in 0 until (list?.length()?:0)){val a=list!!.getJSONObject(i);Text("${benefitName(a.getString("kind"))} · ${statusName(a.getString("effective_status"))}");Text(a.optString("reason","").takeUnless{it=="null"}?:"")}
     }
     "Pase"->{
      wallet?.optJSONObject("pricing")?.let{p->
       Text("Empresa A · "+money(p.getInt("a"))+"     Empresa B · "+money(p.getInt("b")))
       Text("Medio pasaje universitario y de instituto de "+p.getInt("start_hour")+":00 a "+p.getInt("end_hour")+":00, hora de Lima. El beneficio escolar se aplica todo el día.")
       Text("Al cambiar de empresa antes de 120 minutos, ahorras S/ 0.50 una vez.")
      }
      wallet?.getJSONObject("wallet")?.let{w->
       val started=w.optString("window_start")
       val end=runCatching{java.time.Instant.parse(started).plusSeconds(7200)}.getOrNull()
       if(end!=null&&end.isAfter(java.time.Instant.now())){
        val until=end.atZone(java.time.ZoneId.of("America/Lima")).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
        Text(if(w.optBoolean("discount_used"))"Ya usaste el descuento de este periodo." else "Descuento disponible hasta las "+until+" al cambiar de empresa. Primer viaje en "+w.optString("origin_operator")+".")
       }
      }
      Text("Pase NFC con biometría",style=MaterialTheme.typography.titleLarge)
      Text("Autoriza el viaje con tu huella o reconocimiento facial y acerca el celular al lector. El pasaje se calcula según la empresa y tus beneficios.")
      Text(if(credential.isBlank())"Dispositivo sin vincular" else "Celular vinculado")
      MoviAction(onClick={bind()},enabled=!busy&&wallet?.optBoolean("identityApproved")==true){Text("Vincular este dispositivo")}
      MoviAction(onClick={unlock()},enabled=!busy&&credential.isNotBlank()){Text("Autorizar pase con biometría")}
      Text("Después del viaje, pulsa Actualizar para consultar el saldo y el comprobante. Necesitas dos teléfonos NFC y la app MoviWallet Lector.")
      OutlinedButton(onClick={task{if(credential.isNotBlank())api("/credentials/$credential/revoke",JSONObject());PassKeys.rotate();credential="";save();wallet=api("/wallet");message="Credencial revocada. Vuelve a vincular para generar una nueva clave."}},enabled=!busy&&credential.isNotBlank()){Text("Revocar y renovar clave")}
     }
    }
   }
  }}
  LaunchedEffect(token){if(token.isBlank()){tab="Billetera";filter="Todos";doc=null;portrait=null;reference="";evidence="";destination="";amountText="";receipt=null;confirmSend=false;dialog=""}}
  if(serviceInfo)AlertDialog(onDismissRequest={serviceInfo=false},title={Text("Información del servicio")},text={Text("Las recargas de esta instalación no generan cargos bancarios. La revisión de documentos es manual, sin conexión oficial con RENIEC, SUNEDU, MINEDU, PNP o CONADIS. Utiliza datos ficticios. La biometría protege el pase en tu teléfono; no acredita tu identidad civil.\n\nNiveles de saldo: bajo, menos de S/ 5; medio, desde S/ 5 hasta S/ 9.99; óptimo, desde S/ 10. Los colores, símbolos y barras expresan el mismo nivel; no garantizan una cantidad de viajes.")},confirmButton={TextButton(onClick={serviceInfo=false}){Text("Entendido")}})
  receipt?.let { e->AlertDialog(onDismissRequest={receipt=null},title={Text("Comprobante")},text={Text("${movement(e)}\n${e.getString("id")}\n${e.getString("created_at")}\nImporte: ${money(e.getInt("amount"))}\nDescuento de perfil: ${money(e.getInt("profile_discount"))}\nTransbordo: ${money(e.getInt("transfer_discount"))}\nSaldo después: ${money(e.getInt("balance_after"))}")},confirmButton={TextButton(onClick={receipt=null}){Text("Cerrar")}}) }
 }
 private fun money(cents:Int)="S/ %.2f".format(java.util.Locale.US,cents/100.0)
}

package pe.moviwallet.reader

import android.os.Bundle
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.IsoDep
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.util.UUID

private class ApiError(val status:Int,message:String):Exception(message)
private enum class Kind{OK,WARN,ERROR}
private data class Outcome(val kind:Kind,val title:String,val detail:String,val extra:String?=null)
private val Brand=Color(0xFF2457F5)
private val Muted=Color(0xFF4A536E)
class MainActivity:ComponentActivity(),NfcAdapter.ReaderCallback {
    private var base by mutableStateOf("http://10.0.2.2:3001")
    private var email by mutableStateOf("lector.a@moviwallet.test")
    private var token by mutableStateOf("")
    private var operator by mutableStateOf("")
    private var message by mutableStateOf("")
    private var outcome by mutableStateOf<Outcome?>(null)
    private var busy by mutableStateOf(false)
    private var latencyMs by mutableStateOf<Long?>(null)
    private var challenge by mutableStateOf<JSONObject?>(null)
    private var pending by mutableStateOf<JSONObject?>(null)
    private val prefs by lazy { getSharedPreferences("reader_pending",MODE_PRIVATE) }
    private val session by lazy { ReaderSession(this) }
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        pending=prefs.getString("pending",null)?.let { runCatching {JSONObject(it)}.getOrNull() }
        pending?.let {base=it.getString("base");email=it.getString("email")}
        // Si Android cerró la app, recupera la sesión cifrada para no pedir la contraseña otra vez.
        if (savedInstanceState == null && pending == null) session.load().takeIf { it.has("token") }?.let {
            base = it.optString("base", base); email = it.optString("email", email)
            token = it.optString("token"); operator = it.optString("operator")
        }
        savedInstanceState?.let {
            // Conserva la sesión del lector si Android recrea la pantalla (pantalla dividida, rotación).
            if(pending==null){base=it.getString("base",base);email=it.getString("email",email)}
            token=it.getString("token","");operator=it.getString("operator","")
        }
        setContent { MaterialTheme { Screen() } }
    }
    /** Guarda la sesión cifrada (o la borra si se cerró) para que sobreviva si Android cierra la app. */
    private fun persist(){
        if(token.isBlank()) session.clear()
        else session.save(JSONObject().put("base",base).put("email",email).put("token",token).put("operator",operator))
    }
    override fun onStop(){super.onStop();persist()}
    override fun onSaveInstanceState(outState:Bundle){
        super.onSaveInstanceState(outState)
        outState.putString("base",base);outState.putString("email",email);outState.putString("token",token);outState.putString("operator",operator)
    }
    override fun onResume(){super.onResume();NfcAdapter.getDefaultAdapter(this)?.enableReaderMode(this,this,NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK,null)}
    override fun onPause(){NfcAdapter.getDefaultAdapter(this)?.disableReaderMode(this);challenge=null;super.onPause()}
    private suspend fun api(path:String,body:JSONObject,key:String?=null):JSONObject=withContext(Dispatchers.IO){
        val connection=URI(base.trimEnd('/')+"/api/v1"+path).toURL().openConnection() as HttpURLConnection
        try {
            connection.requestMethod="POST";connection.connectTimeout=8000;connection.readTimeout=12000;connection.instanceFollowRedirects=false
            connection.setRequestProperty("Content-Type","application/json");if(token.isNotBlank())connection.setRequestProperty("Authorization","Bearer $token")
            if(key!=null)connection.setRequestProperty("Idempotency-Key",key)
            connection.doOutput=true;connection.outputStream.use {it.write(body.toString().toByteArray())}
            val status=connection.responseCode;val content=(if(status in 200..299)connection.inputStream else connection.errorStream)?.bufferedReader()?.use{it.readText()}?:"{}"
            val result=runCatching {JSONObject(content)}.getOrDefault(JSONObject())
            if(status !in 200..299)throw ApiError(status,result.optString("message","Error HTTP $status"))
            result
        } finally {connection.disconnect()}
    }
    private fun task(block:suspend()->Unit){if(busy)return;busy=true;lifecycleScope.launch {try{block()}catch(e:Exception){if(e is ApiError&&e.status==401){token="";challenge=null};message=e.message?:"No se pudo conectar"}finally{busy=false}}}
    private fun persist(value:JSONObject?){
        // Persistir antes de enviar evita perder la clave ante cierre del proceso.
        check(prefs.edit().apply {if(value==null)remove("pending") else putString("pending",value.toString())}.commit()) {"No se pudo guardar el cobro pendiente"}
        pending=value
    }
    private suspend fun submit(){
        val p=pending?:return
        check(p.getString("email")==email.trim().lowercase()&&p.getString("base")==base){"Ingresa con la misma cuenta de lector para terminar el cobro anterior"}
        val started=android.os.SystemClock.elapsedRealtime()
        try {
            val result=api("/taps",p.getJSONObject("body"),p.getString("key"))
            persist(null)
            val entry=result.optJSONObject("entry")
            fun money(cents:Int)="S/ %.2f".format(java.util.Locale.US,cents/100.0)
            outcome=when(result.optString("status")) {
                "APPROVED"->Outcome(Kind.OK,if(entry!!.optInt("advance")>0)"Viaje aprobado · pasaje de emergencia" else "Viaje aprobado","Cobro ${money(entry.getInt("amount"))} · Saldo ${money(entry.getInt("balance_after"))}",if(entry.optInt("advance")>0)"Adelantado ${money(entry.optInt("advance"))} · Comprobante ${entry.getString("id")}" else "Comprobante ${entry.getString("id")}")
                "REPEATED"->Outcome(Kind.WARN,"Ya se cobró este viaje","No se cobró otra vez.")
                "INSUFFICIENT"->Outcome(Kind.ERROR,"Saldo insuficiente","Necesita ${money(result.getInt("required"))}. No se cobró nada.")
                else->Outcome(Kind.WARN,"Resultado recibido","Revisa el historial del pasajero.")
            }
            message=""
        }catch(e:ApiError){
            // Un 401 requiere volver a ingresar; un error de red/5xx conserva el reintento.
            if(e.status in 400..499&&e.status!=401)persist(null)
            throw e
        }finally{
            latencyMs=android.os.SystemClock.elapsedRealtime()-started
        }
    }
    override fun onTagDiscovered(tag:Tag){
        lifecycleScope.launch {
            val c=challenge
            if(busy||token.isBlank()||c==null||pending!=null)return@launch
            busy=true;challenge=null
            try {
                val response=withContext(Dispatchers.IO){
                    val iso=IsoDep.get(tag)?:error("Este teléfono no es compatible. Pide al pasajero que use MoviWallet.")
                    try {
                        iso.connect();iso.timeout=5000
                        val aid=byteArrayOf(0xF0.toByte(),0x4D,0x4F,0x56,0x49,0x57,0x41,0x4C,0x4C,0x45,0x54)
                        fun payload(response:ByteArray):ByteArray {
                            check(response.size>=2&&response[response.size-2]==0x90.toByte()&&response.last()==0.toByte()) {"El pasajero debe confirmar con su huella antes de acercar el teléfono."}
                            return response.copyOf(response.size-2)
                        }
                        payload(iso.transceive(byteArrayOf(0,0xA4.toByte(),4,0,aid.size.toByte())+aid))
                        val bytes=c.getString("payload").toByteArray(Charsets.UTF_8)
                        require(bytes.size<=240)
                        String(payload(iso.transceive(byteArrayOf(0x80.toByte(),0x10,0,0,bytes.size.toByte())+bytes)),Charsets.UTF_8)
                    }finally{runCatching {iso.close()}}
                }
                val pieces=response.split('|');require(pieces.size==2)
                val body=JSONObject().put("challengeId",c.getString("id")).put("credentialId",pieces[0]).put("signature",pieces[1])
                persist(JSONObject().put("body",body).put("key",UUID.randomUUID().toString()).put("email",email.trim().lowercase()).put("base",base))
                submit()
            }catch(e:Exception){if(e is ApiError&&e.status==401)token="";message=e.message?:"Lectura interrumpida. Toca Cobrar pasaje otra vez."}finally{busy=false}
        }
    }
    @Composable private fun Screen(){
        var password by remember {mutableStateOf("")}
        var showServer by remember {mutableStateOf(false)}
        Scaffold(containerColor=Color(0xFFF4F6FB)) {padding->Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){
                Box(Modifier.size(52.dp).background(Brand,RoundedCornerShape(16.dp)),contentAlignment=Alignment.Center){Icon(Icons.Filled.Contactless,null,tint=Color.White,modifier=Modifier.size(30.dp))}
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)){
                    Text("MoviWallet Lector",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold,modifier=Modifier.semantics{heading()})
                    Text(if(token.isBlank())"Validador de pasajes" else "Empresa $operator",style=MaterialTheme.typography.bodyLarge,color=Muted)
                }
            }
            outcome?.let { ResultCard(it) }
            if(message.isNotBlank())Surface(color=Color(0xFFE8EEFF),shape=RoundedCornerShape(16.dp),modifier=Modifier.fillMaxWidth()){
                Row(Modifier.padding(14.dp),verticalAlignment=Alignment.CenterVertically){
                    Icon(Icons.Filled.Info,null,tint=Brand);Spacer(Modifier.width(10.dp))
                    Text(message,style=MaterialTheme.typography.bodyLarge,color=Color(0xFF1739B8),modifier=Modifier.weight(1f).semantics{liveRegion=LiveRegionMode.Polite})
                    IconButton(onClick={message=""}){Icon(Icons.Filled.Close,contentDescription="Cerrar aviso",tint=Brand)}
                }
            }
            if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
            if(token.isBlank()){
                Panel{
                    Text("Ingresa con la cuenta del lector",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold)
                    OutlinedTextField(email,{email=it.trim()},label={Text("Correo del lector")},modifier=Modifier.fillMaxWidth(),singleLine=true,enabled=pending==null,shape=RoundedCornerShape(16.dp))
                    OutlinedTextField(password,{password=it},label={Text("Contraseña")},visualTransformation=PasswordVisualTransformation(),modifier=Modifier.fillMaxWidth(),singleLine=true,shape=RoundedCornerShape(16.dp))
                    Big("Ingresar",Icons.Filled.Login,enabled=!busy&&password.isNotBlank()){val pass=password;password="";task{
                        val result=api("/auth/login",JSONObject().put("email",email).put("password",pass));val user=result.getJSONObject("user")
                        token=result.getString("token")
                        if(user.getString("role")!="READER"){api("/auth/logout",JSONObject());token="";error("Esta cuenta no es de un lector")}
                        persist()
                        operator=user.getString("operator");message="Lector listo para la Empresa $operator"
                    }}
                    TextButton(onClick={showServer=!showServer},modifier=Modifier.heightIn(min=48.dp)){Icon(Icons.Filled.Settings,null);Spacer(Modifier.width(6.dp));Text("Conexión")}
                    if(showServer)OutlinedTextField(base,{base=it.trim()},label={Text("Dirección del servidor")},modifier=Modifier.fillMaxWidth(),singleLine=true,enabled=pending==null,shape=RoundedCornerShape(16.dp))
                }
            }else{
                val waiting=challenge!=null
                Surface(shape=RoundedCornerShape(28.dp),color=if(waiting)Brand else Color(0xFF0B1F4B),modifier=Modifier.fillMaxWidth()){
                    Column(Modifier.padding(24.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(12.dp)){
                        Icon(if(waiting)Icons.Filled.Contactless else Icons.Filled.DirectionsBus,null,tint=Color.White,modifier=Modifier.size(72.dp))
                        Text(if(waiting)"Acerque su celular" else "Listo para cobrar",style=MaterialTheme.typography.headlineMedium,color=Color.White,fontWeight=FontWeight.Bold,textAlign=TextAlign.Center,modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
                        Text(if(waiting)"El pasajero confirma con su huella y acerca el teléfono." else "Toca el botón cuando llegue un pasajero.",style=MaterialTheme.typography.bodyLarge,color=Color.White,textAlign=TextAlign.Center)
                        if(!waiting)Big("Cobrar pasaje",Icons.Filled.Contactless,enabled=!busy&&pending==null,container=Color.White,content=Brand){task{
                            check(NfcAdapter.getDefaultAdapter(this@MainActivity)?.isEnabled==true){"Activa NFC en los ajustes de este teléfono para cobrar."}
                            outcome=null
                            challenge=api("/reader/challenges",JSONObject());message=""
                        }}
                    }
                }
                if(pending!=null)Panel(Color(0xFFFFF3DD)){
                    Text("El último cobro no terminó. Consulta el resultado antes de cobrar otro.",style=MaterialTheme.typography.bodyLarge,color=Color(0xFF7A3E00))
                    Big("Consultar cobro pendiente",Icons.Filled.Refresh,enabled=!busy,container=Color(0xFF7A3E00)){task{submit()}}
                }
                latencyMs?.let { Text("Respuesta del servidor: $it ms",style=MaterialTheme.typography.bodyMedium,color=Muted) }
                OutlinedButton(onClick={task{api("/auth/logout",JSONObject());token="";challenge=null;outcome=null;message="Sesión cerrada"}},enabled=!busy,modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),shape=RoundedCornerShape(18.dp)){Icon(Icons.Filled.Logout,null);Spacer(Modifier.width(8.dp));Text("Cerrar sesión")}
            }
        }}
    }
    @Composable private fun Panel(color:Color=Color.White,content:@Composable ColumnScope.()->Unit){
        Surface(color=color,shape=RoundedCornerShape(22.dp),modifier=Modifier.fillMaxWidth()){Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(12.dp),content=content)}
    }
    @Composable private fun Big(text:String,icon:androidx.compose.ui.graphics.vector.ImageVector,enabled:Boolean,container:Color=Brand,content:Color=Color.White,onClick:()->Unit){
        Button(onClick=onClick,enabled=enabled,modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),shape=RoundedCornerShape(18.dp),colors=ButtonDefaults.buttonColors(containerColor=container,contentColor=content)){
            Icon(icon,null);Spacer(Modifier.width(10.dp));Text(text,style=MaterialTheme.typography.titleMedium)
        }
    }
    /** Resultado grande y con ícono para leerlo de un vistazo, sin depender solo del color. */
    @Composable private fun ResultCard(o:Outcome){
        val (bg,icon)=when(o.kind){Kind.OK->Color(0xFF0B6B4F) to Icons.Filled.CheckCircle;Kind.WARN->Color(0xFF8A4B00) to Icons.Filled.Warning;Kind.ERROR->Color(0xFFAE2A36) to Icons.Filled.Cancel}
        Surface(color=bg,shape=RoundedCornerShape(24.dp),modifier=Modifier.fillMaxWidth().semantics(mergeDescendants=true){liveRegion=LiveRegionMode.Assertive}){
            Row(Modifier.padding(20.dp),verticalAlignment=Alignment.CenterVertically){
                Icon(icon,null,tint=Color.White,modifier=Modifier.size(56.dp));Spacer(Modifier.width(14.dp))
                Column{
                    Text(o.title,style=MaterialTheme.typography.headlineSmall,color=Color.White,fontWeight=FontWeight.Bold)
                    Text(o.detail,style=MaterialTheme.typography.titleMedium,color=Color.White)
                    o.extra?.let{Text(it,style=MaterialTheme.typography.bodyMedium,color=Color.White)}
                }
            }
        }
    }
}

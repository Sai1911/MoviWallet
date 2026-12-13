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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.util.UUID

private class ApiError(val status:Int,message:String):Exception(message)
class MainActivity:ComponentActivity(),NfcAdapter.ReaderCallback {
    private var base by mutableStateOf("http://10.0.2.2:3001")
    private var email by mutableStateOf("lector.a@moviwallet.test")
    private var token by mutableStateOf("")
    private var operator by mutableStateOf("")
    private var message by mutableStateOf("")
    private var busy by mutableStateOf(false)
    private var latencyMs by mutableStateOf<Long?>(null)
    private var challenge by mutableStateOf<JSONObject?>(null)
    private var pending by mutableStateOf<JSONObject?>(null)
    private val prefs by lazy { getSharedPreferences("reader_pending",MODE_PRIVATE) }
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        pending=prefs.getString("pending",null)?.let { runCatching {JSONObject(it)}.getOrNull() }
        pending?.let {base=it.getString("base");email=it.getString("email")}
        setContent { MaterialTheme { Screen() } }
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
        check(p.getString("email")==email.trim().lowercase()&&p.getString("base")==base){"Ingresa con el mismo lector y servidor del cobro pendiente"}
        val started=android.os.SystemClock.elapsedRealtime()
        try {
            val result=api("/taps",p.getJSONObject("body"),p.getString("key"))
            persist(null)
            val entry=result.optJSONObject("entry")
            fun money(cents:Int)="S/ %.2f".format(java.util.Locale.US,cents/100.0)
            message=when(result.optString("status")) {
                "APPROVED"->"Viaje aprobado\nCobro: ${money(entry!!.getInt("amount"))}\nSaldo: ${money(entry.getInt("balance_after"))}\nComprobante: ${entry.getString("id")}"
                "REPEATED"->"Lectura repetida: no se cobró otro viaje."
                "INSUFFICIENT"->"Saldo insuficiente. Necesitas ${money(result.getInt("required"))}. No se realizó el cobro."
                else->"Resultado recibido. Consulta el historial del pasajero."
            }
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
                    val iso=IsoDep.get(tag)?:error("Acerca el teléfono pasajero compatible con HCE")
                    try {
                        iso.connect();iso.timeout=5000
                        val aid=byteArrayOf(0xF0.toByte(),0x4D,0x4F,0x56,0x49,0x57,0x41,0x4C,0x4C,0x45,0x54)
                        fun payload(response:ByteArray):ByteArray {
                            check(response.size>=2&&response[response.size-2]==0x90.toByte()&&response.last()==0.toByte()) {"Pase bloqueado. Autoriza con biometría y vuelve a preparar el viaje."}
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
            }catch(e:Exception){if(e is ApiError&&e.status==401)token="";message=e.message?:"Lectura interrumpida. Vuelve a preparar el viaje."}finally{busy=false}
        }
    }
    @Composable private fun Screen(){
        var password by remember {mutableStateOf("")}
        Scaffold {padding->Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(24.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
            Text("MoviWallet Lector",style=MaterialTheme.typography.headlineMedium)
            Text("Validación de viajes")
            latencyMs?.let { Text("Última consulta al servidor: $it ms") }
            if(message.isNotBlank())Text(message)
            if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
            if(token.isBlank()){
                OutlinedTextField(base,{base=it.trim()},label={Text("Servidor local (URL)")},modifier=Modifier.fillMaxWidth(),singleLine=true,enabled=pending==null)
                OutlinedTextField(email,{email=it.trim()},label={Text("Correo del lector")},modifier=Modifier.fillMaxWidth(),singleLine=true,enabled=pending==null)
                OutlinedTextField(password,{password=it},label={Text("Contraseña del lector")},visualTransformation=PasswordVisualTransformation(),modifier=Modifier.fillMaxWidth(),singleLine=true)
                Button(onClick={val pass=password;password="";task{
                    val result=api("/auth/login",JSONObject().put("email",email).put("password",pass));val user=result.getJSONObject("user")
                    token=result.getString("token")
                    if(user.getString("role")!="READER"){api("/auth/logout",JSONObject());token="";error("Se requiere una cuenta de lector")}
                    operator=user.getString("operator");message="Lector autorizado para operador $operator"
                }},enabled=!busy){Text("Ingresar como lector")}
            }else{
                Text("Operador $operator",style=MaterialTheme.typography.headlineLarge)
                Text("El operador está asignado a tu cuenta por el servidor.")
                Button(onClick={task{
                    check(NfcAdapter.getDefaultAdapter(this@MainActivity)?.isEnabled==true){"Este teléfono necesita NFC activado"}
                    challenge=api("/reader/challenges",JSONObject());message="Desafío preparado por 30 segundos. El pasajero debe autorizar con biometría y acercar ambos teléfonos."
                }},enabled=!busy&&pending==null){Text("Preparar viaje NFC")}
                if(challenge!=null)Text("Esperando el teléfono pasajero…")
                if(pending!=null){Text("Cobro pendiente de confirmación. No prepares otro viaje hasta consultar el resultado.");Button(onClick={task{submit()}},enabled=!busy){Text("Consultar cobro pendiente")}}
                TextButton(onClick={task{api("/auth/logout",JSONObject());token="";challenge=null;message="Sesión cerrada"}},enabled=!busy){Text("Cerrar sesión")}
            }
            Text("Mantén ambas pantallas encendidas. En el pasajero abre Billetera conectada → Pase. Un reintento conserva la misma clave para no cobrar dos veces.")
        }}
    }
}

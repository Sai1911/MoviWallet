package pe.moviwallet.passenger.connected

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class ApiError(val status: Int, message: String): Exception(message)
object LocalApi {
    fun request(base:String, path:String, token:String="", body:JSONObject?=null, key:String?=null):JSONObject {
        val url=URI(base.trimEnd('/')+"/api/v1"+path).toURL()
        require(url.protocol in listOf("http","https")) { "Dirección de servidor inválida" }
        val c=url.openConnection() as HttpURLConnection
        try {
            c.connectTimeout=8000; c.readTimeout=12000; c.instanceFollowRedirects=false
            c.requestMethod=if(body==null) "GET" else "POST"
            c.setRequestProperty("Content-Type","application/json")
            if(token.isNotBlank()) c.setRequestProperty("Authorization","Bearer $token")
            key?.let { c.setRequestProperty("Idempotency-Key",it) }
            if(body!=null){c.doOutput=true;c.outputStream.use { it.write(body.toString().toByteArray()) }}
            val code=c.responseCode
            val raw=(if(code in 200..299)c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            val result=runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
            if(code !in 200..299)throw ApiError(code,result.optString("message","No se pudo completar la solicitud"))
            return result
        } finally { c.disconnect() }
    }
}
/** Sesión cifrada con una clave AES privada del Android Keystore. No almacena contraseñas. */
class SecureSession(context:Context) {
    private val prefs=context.getSharedPreferences("connected_session",0)
    private fun key():SecretKey {
        val store=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("movi-session",null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder("movi-session",KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    fun save(value:JSONObject){val cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key());val bytes=cipher.iv+cipher.doFinal(value.toString().toByteArray());check(prefs.edit().putString("data",Base64.encodeToString(bytes,Base64.NO_WRAP)).commit()) { "No se pudo guardar la sesión" }}
    fun load():JSONObject=runCatching { val bytes=Base64.decode(prefs.getString("data",null)?:return JSONObject(),Base64.NO_WRAP);val cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,bytes.copyOfRange(0,12)));JSONObject(String(cipher.doFinal(bytes.copyOfRange(12,bytes.size)))) }.getOrElse { JSONObject() }
    fun clear(){prefs.edit().clear().apply();PassGate.close()}
}

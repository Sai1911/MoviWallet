package pe.moviwallet.passenger.connected

import android.nfc.cardemulation.HostApduService
import android.os.Bundle
import android.os.Build
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.Signature
import java.security.spec.ECGenParameterSpec

object PassKeys {
    const val ALIAS="movi-nfc-v1"
    fun store()=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    fun publicKey():String {
        val ks=store()
        if(!ks.containsAlias(ALIAS)) {
            val spec=KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_SIGN).setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1")).setDigests(KeyProperties.DIGEST_SHA256).setUserAuthenticationRequired(true)
            // Huella/rostro, o el PIN/patrón del celular como alternativa (Android 11+).
            if(Build.VERSION.SDK_INT>=30)spec.setUserAuthenticationParameters(30,KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
            else { @Suppress("DEPRECATION") spec.setUserAuthenticationValidityDurationSeconds(30) }
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC,"AndroidKeyStore").apply { initialize(spec.build()) }.generateKeyPair()
        }
        return Base64.encodeToString(store().getCertificate(ALIAS).publicKey.encoded,Base64.NO_WRAP)
    }
    fun rotate(){store().deleteEntry(ALIAS);PassGate.close()}
    fun sign(payload:String):ByteArray { val s=Signature.getInstance("SHA256withECDSA");s.initSign(store().getKey(ALIAS,null) as java.security.PrivateKey);s.update(payload.toByteArray(Charsets.UTF_8));return s.sign() }
}
object PassGate {
    @Volatile var until=0L
    @Volatile var credential=""
    @Volatile var lastResult=""
    fun open(id:String){credential=id;until=SystemClock.elapsedRealtime()+30000;lastResult="Pase habilitado durante 30 segundos"}
    fun close(){until=0;credential=""}
    @Synchronized fun reply(payload:String):ByteArray {
        require(SystemClock.elapsedRealtime()<until&&credential.isNotBlank()) { "Autoriza el pase con biometría" }
        val parts=payload.split('|');require(parts.size==5&&parts[0]=="MW1"&&parts[3] in listOf("A","B"))
        val expires=parts[4].toLong();require(expires>System.currentTimeMillis()&&expires<=System.currentTimeMillis()+45000)
        val signature=PassKeys.sign(payload);val result=(credential+"|"+Base64.encodeToString(signature,Base64.NO_WRAP)).toByteArray()
        close();lastResult="Firma enviada. Consulta el resultado en el lector y actualiza tu saldo.";return result
    }
}
class PassService:HostApduService() {
    private var selected=false
    override fun processCommandApdu(commandApdu:ByteArray?,extras:Bundle?):ByteArray {
        val cmd=commandApdu?:return byteArrayOf(0x6F,0)
        return try {
            if(cmd.size>=5&&cmd[0]==0.toByte()&&cmd[1]==0xA4.toByte()) {
                val aid=byteArrayOf(0xF0.toByte(),0x4D,0x4F,0x56,0x49,0x57,0x41,0x4C,0x4C,0x45,0x54)
                selected=cmd.size>=5+aid.size&&(cmd[4].toInt() and 255)==aid.size&&cmd.copyOfRange(5,5+aid.size).contentEquals(aid)
                if(selected)byteArrayOf(0x90.toByte(),0) else byteArrayOf(0x6A,0x82.toByte())
            } else if(selected&&cmd.size>=5&&cmd[0]==0x80.toByte()&&cmd[1]==0x10.toByte()) {
                val len=cmd[4].toInt() and 255;require(cmd.size==5+len&&len in 1..240)
                PassGate.reply(String(cmd,5,len,Charsets.UTF_8))+byteArrayOf(0x90.toByte(),0)
            } else byteArrayOf(0x6D,0)
        } catch(_:Exception){byteArrayOf(0x69,0x85.toByte())}
    }
    override fun onDeactivated(reason:Int){selected=false}
}

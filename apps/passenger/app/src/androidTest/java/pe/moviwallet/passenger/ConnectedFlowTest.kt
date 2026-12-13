package pe.moviwallet.passenger

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import pe.moviwallet.passenger.connected.*
import java.util.UUID

class ConnectedFlowTest {
    @get:Rule val compose=createEmptyComposeRule()
    private fun waitFor(text:String){compose.waitUntil(20000){compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()}}
    @Test fun serverTopupAndSessionSurviveActivityRecreation(){
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName.endsWith(".qa"))
        val base="http://10.0.2.2:3001"
        val auth=LocalApi.request(base,"/auth/register",body=JSONObject().put("email","android-${UUID.randomUUID()}@example.test").put("name","Prueba Android").put("document","00000000").put("password","Prueba-Android-2026"))
        val session=SecureSession(context)
        LocalApi.request(base,"/cards",auth.getString("token"),JSONObject().put("number","4242424242424242").put("expMonth",12).put("expYear",30).put("cvv","123").put("holder","Prueba Android"))
        session.save(JSONObject().put("base",base).put("token",auth.getString("token")))
        ActivityScenario.launch<ConnectedActivity>(android.content.Intent(InstrumentationRegistry.getInstrumentation().targetContext,ConnectedActivity::class.java).putExtra(ConnectedActivity.SKIP_LOCK,true)).use { activity->
            waitFor("Saldo y solicitudes actualizados")
            compose.onNodeWithText("S/ 0.00").assertExists()
            compose.onAllNodesWithText("Recargar")[0].performClick()
            compose.onNodeWithText("Visa •••• 4242").assertExists()
            compose.onNodeWithText("S/ 10").performClick()
            compose.onNodeWithText("Recargar S/ 10.00").performScrollTo().performClick()
            waitFor("Recarga aprobada")
            activity.recreate()
            waitFor("Saldo y solicitudes actualizados")
            compose.onAllNodesWithText("S/ 10.00")[0].assertExists()
            compose.onNodeWithText("Mi cuenta").performClick()
            compose.onNodeWithText("Confirmar mi identidad").performScrollTo().performClick()
            compose.onNodeWithText("Foto del frente de tu DNI").assertExists()
            // La cámara no se puede abrir en la prueba: se cargan dos fotos JPEG generadas aquí.
            val bytes=java.io.ByteArrayOutputStream()
            android.graphics.Bitmap.createBitmap(64,40,android.graphics.Bitmap.Config.ARGB_8888).apply{eraseColor(android.graphics.Color.GRAY)}.compress(android.graphics.Bitmap.CompressFormat.JPEG,80,bytes)
            val jpeg=android.util.Base64.encodeToString(bytes.toByteArray(),android.util.Base64.NO_WRAP)
            activity.onActivity { it.state.doc=jpeg }
            compose.onNodeWithText("Sí, continuar").performScrollTo().performClick()
            activity.onActivity { it.state.portrait=jpeg }
            compose.onNodeWithText("Sí, continuar").performScrollTo().performClick()
            compose.onNodeWithText("Verificar mi identidad").performScrollTo().performClick()
            waitFor("Tu verificación está en revisión")
            compose.onNodeWithText("Entendido").performScrollTo().performClick()
            compose.onNodeWithText("Identidad en revisión").assertExists()
            compose.onNode(hasText("Documento de identidad") and hasText("En revisión")).performScrollTo().assertExists()
        }
        val wallet=LocalApi.request(base,"/wallet",auth.getString("token"))
        assertEquals(1000,wallet.getJSONObject("wallet").getInt("balance"))
        assertFalse(wallet.getBoolean("identityApproved"))
        LocalApi.request(base,"/auth/logout",auth.getString("token"),JSONObject())
        session.clear()
    }
    @Test fun sessionStoredEncryptedAndCleared(){
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName.endsWith(".qa"))
        val session=SecureSession(context);val secret=UUID.randomUUID().toString()
        session.save(JSONObject().put("token",secret))
        assertEquals(secret,session.load().getString("token"))
        assertFalse(context.getSharedPreferences("connected_session",0).getString("data","")!!.contains(secret))
        session.clear();assertFalse(session.load().has("token"))
    }
    @Test fun hceRejectsUnknownAidAndLockedPass(){
        PassGate.close()
        lateinit var service:PassService
        InstrumentationRegistry.getInstrumentation().runOnMainSync { service=PassService() }
        assertArrayEquals(byteArrayOf(0x6A,0x82.toByte()),service.processCommandApdu(byteArrayOf(0,0xA4.toByte(),4,0,1,0),null))
        val aid=byteArrayOf(0xF0.toByte(),0x4D,0x4F,0x56,0x49,0x57,0x41,0x4C,0x4C,0x45,0x54)
        assertArrayEquals(byteArrayOf(0x90.toByte(),0),service.processCommandApdu(byteArrayOf(0,0xA4.toByte(),4,0,aid.size.toByte())+aid,null))
        assertArrayEquals(byteArrayOf(0x69,0x85.toByte()),service.processCommandApdu(byteArrayOf(0x80.toByte(),0x10,0,0,1,65),null))
    }
    @Test fun lostTopupSurvivesExpiredSessionAndLogin(){
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName.endsWith(".qa"))
        val base="http://10.0.2.2:3001";val email="recovery-${UUID.randomUUID()}@example.test";val password="Prueba-Recuperacion-2026"
        val auth=LocalApi.request(base,"/auth/register",body=JSONObject().put("email",email).put("name","Prueba Recuperación").put("document","00000000").put("password",password))
        val body=JSONObject().put("amount",1000).put("scenario","TIMEOUT");val key=UUID.randomUUID().toString()
        try {LocalApi.request(base,"/topups",auth.getString("token"),body,key);fail("Debe perderse la respuesta simulada")}catch(e:ApiError){assertEquals(504,e.status)}
        val session=SecureSession(context)
        session.save(JSONObject().put("base",base).put("email",email).put("token","expired-test-token").put("pending",body).put("pendingKey",key))
        ActivityScenario.launch<ConnectedActivity>(android.content.Intent(InstrumentationRegistry.getInstrumentation().targetContext,ConnectedActivity::class.java).putExtra(ConnectedActivity.SKIP_LOCK,true)).use {
            waitFor("Ingresar")
            compose.onNodeWithText("Contraseña").performScrollTo().performTextInput(password)
            compose.onNodeWithText("Ingresar").performScrollTo().performClick()
            waitFor("Consultar recarga pendiente")
            compose.onNodeWithText("Consultar recarga pendiente").performScrollTo().performClick()
            waitFor("Recarga aprobada")
        }
        val wallet=LocalApi.request(base,"/wallet",auth.getString("token"))
        assertEquals(1000,wallet.getJSONObject("wallet").getInt("balance"))
        assertEquals(1,wallet.getJSONArray("entries").length())
        session.clear()
    }

    @Test fun sendAndReceiveFromConnectedWallet(){
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName.endsWith(".qa"))
        val base="http://10.0.2.2:3001"
        fun register()=LocalApi.request(base,"/auth/register",body=JSONObject().put("email","x${UUID.randomUUID()}@example.test").put("name","Pasajero QA").put("document","00000000").put("password","Prueba-Android-2026"))
        val a=register();val b=register();val email=b.getJSONObject("user").getString("email")
        LocalApi.request(base,"/topups",a.getString("token"),JSONObject().put("amount",1000),UUID.randomUUID().toString())
        val session=SecureSession(context)
        session.save(JSONObject().put("base",base).put("token",a.getString("token")).put("email",a.getJSONObject("user").getString("email")))
        try{
            ActivityScenario.launch<ConnectedActivity>(android.content.Intent(InstrumentationRegistry.getInstrumentation().targetContext,ConnectedActivity::class.java).putExtra(ConnectedActivity.SKIP_LOCK,true)).use {
                waitFor("Saldo y solicitudes actualizados")
                compose.onNodeWithText("Enviar saldo").performScrollTo().performClick()
                compose.onNodeWithText("Correo de destino").performTextInput(email)
                compose.onNodeWithText("Monto en soles").performTextInput("3,25")
                compose.onNodeWithText("Revisar").performClick()
                compose.onNodeWithText("Confirmar").performClick()
                waitFor("Transferencia realizada")
                compose.onNodeWithText("S/ 6.75").assertExists()
                compose.onNodeWithText("Envío a "+email,substring=true).performScrollTo().performClick()
                compose.onNodeWithText("Comprobante").assertExists()
            }
            assertEquals(325,LocalApi.request(base,"/wallet",b.getString("token")).getJSONObject("wallet").getInt("balance"))
        }finally{session.clear()}
    }
}

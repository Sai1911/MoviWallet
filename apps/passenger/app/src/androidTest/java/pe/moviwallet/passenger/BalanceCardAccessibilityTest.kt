package pe.moviwallet.passenger

import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import pe.moviwallet.passenger.ui.components.BalanceCard
import java.io.File

class BalanceCardAccessibilityTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun levelsRemainReadableWithoutColorAndUpdateAfterBalanceChanges() {
        val balance = mutableIntStateOf(200)
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            activity.onActivity { it.setContent { MaterialTheme {
                Box(Modifier.fillMaxSize().padding(20.dp)) {
                    BalanceCard(balance.intValue, "Mi tarjeta", "Regular", Modifier.testTag("balance-card"))
                }
            } } }
            listOf(Triple(200, "Saldo bajo", "bajo"), Triple(750, "Saldo medio", "medio"), Triple(1500, "Saldo óptimo", "optimo")).forEach { (value, label, file) ->
                compose.runOnIdle { balance.intValue = value }
                compose.onNodeWithText(label).assertIsDisplayed()
                val context = InstrumentationRegistry.getInstrumentation().targetContext
                check(context.packageName.endsWith(".qa"))
                val folder = File(context.getExternalFilesDir(null), "balance-captures").apply { mkdirs() }
                File(folder, "$file.png").outputStream().use { output ->
                    compose.onNodeWithTag("balance-card").captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, output)
                }
            }
            compose.runOnIdle { balance.intValue = 0 }
            compose.onNodeWithText("Saldo bajo").assertIsDisplayed()
            compose.onNodeWithText("S/ 0.00").assertIsDisplayed()
        }
    }

    @Test fun largeTextOnNarrowCardKeepsStatusAndBalanceVisible() {
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            activity.onActivity { it.setContent { MaterialTheme {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                    BalanceCard(500, "Mi tarjeta", "Regular", Modifier.width(280.dp))
                }
            } } }
            compose.onNodeWithText("Saldo medio").assertIsDisplayed()
            compose.onNodeWithText("S/ 5.00").assertIsDisplayed()
            compose.onNodeWithText("Mi tarjeta").assertIsDisplayed()
        }
    }
}

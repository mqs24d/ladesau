package de.ladesau.app

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import de.ladesau.domain.model.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AndroidPreferencesStoreTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private fun freshStore() = AndroidPreferencesStore(context)

    @Test fun `am Anfang ist nichts gewählt, danach überlebt die Auswahl einen Neustart`() = runBlocking {
        assertEquals(Preferences(), freshStore().load())
        val chosen = Preferences(operatorFilter = OperatorFilter(setOf("EWE Go", "EnBW")), preferredOperators = PreferredOperators(setOf("Muster")))
        freshStore().save(chosen)
        assertEquals(chosen, freshStore().load())
        freshStore().save(Preferences())
        assertEquals(Preferences(), freshStore().load())
    }

    @Test fun `die Leistung wird nicht gespeichert`() = runBlocking {
        freshStore().save(Preferences(need = ChargingNeed.DEFAULT.copy(minPower = Power.kilowatts(150))))
        assertEquals(ChargingNeed.DEFAULT, freshStore().load().need)
    }

    @Test fun `was frühere Versionen gespeichert haben, gilt weiter`() = runBlocking {
        context.getSharedPreferences("filter", Context.MODE_PRIVATE).edit().putStringSet("betreiber", setOf("EnBW")).commit()
        context.getSharedPreferences("bevorzugt", Context.MODE_PRIVATE).edit().putStringSet("betreiber", setOf("Muster")).commit()
        assertEquals(Preferences(operatorFilter = OperatorFilter(setOf("EnBW")), preferredOperators = PreferredOperators(setOf("Muster"))), freshStore().load())
    }
}

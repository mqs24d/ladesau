package de.ladesau.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import de.ladesau.domain.model.OperatorFilter
import de.ladesau.domain.model.PreferredOperators
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AndroidPreferredOperatorsStoreTest {
    private fun freshStore() = AndroidPreferredOperatorsStore(ApplicationProvider.getApplicationContext())

    @Test fun `am Anfang ist kein Betreiber bevorzugt, danach überlebt die Auswahl einen Neustart`() = runBlocking {
        assertEquals(PreferredOperators.NONE, freshStore().load())
        freshStore().save(PreferredOperators(setOf("EWE Go", "EnBW")))
        assertEquals(PreferredOperators(setOf("EWE Go", "EnBW")), freshStore().load())
        assertEquals("der Betreiberfilter bleibt davon unberührt", OperatorFilter.ALL, AndroidOperatorFilterStore(ApplicationProvider.getApplicationContext()).load())
        freshStore().save(PreferredOperators.NONE)
        assertEquals(PreferredOperators.NONE, freshStore().load())
    }
}

package de.ladesau.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import de.ladesau.domain.model.OperatorFilter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AndroidOperatorFilterStoreTest {
    private fun freshStore() = AndroidOperatorFilterStore(ApplicationProvider.getApplicationContext())

    @Test fun `am Anfang sind alle Betreiber zu sehen, danach überlebt die Auswahl einen Neustart`() = runBlocking {
        assertEquals(OperatorFilter.ALL, freshStore().load())
        freshStore().save(OperatorFilter(setOf("EWE Go", "EnBW")))
        assertEquals(OperatorFilter(setOf("EWE Go", "EnBW")), freshStore().load())
        freshStore().save(OperatorFilter.ALL)
        assertEquals(OperatorFilter.ALL, freshStore().load())
    }
}

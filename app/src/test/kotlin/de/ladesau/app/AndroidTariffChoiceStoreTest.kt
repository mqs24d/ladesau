package de.ladesau.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import de.ladesau.domain.model.TariffId
import de.ladesau.presentation.MyTariffs
import de.ladesau.source.tariffs.BundledTariffSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AndroidTariffChoiceStoreTest {
    private fun freshStore() = AndroidTariffChoiceStore(ApplicationProvider.getApplicationContext())

    @Test fun `am Anfang ist nichts gewählt`() = runBlocking {
        assertEquals(emptySet<TariffId>(), freshStore().load())
    }

    @Test fun `die Auswahl überlebt einen Neustart, auch das Abwählen`() = runBlocking {
        freshStore().save(setOf(TariffId("a"), TariffId("b")))
        assertEquals(setOf(TariffId("a"), TariffId("b")), freshStore().load())
        freshStore().save(setOf(TariffId("b")))
        assertEquals(setOf(TariffId("b")), freshStore().load())
        freshStore().save(emptySet())
        assertEquals(emptySet<TariffId>(), freshStore().load())
    }

    @Test fun `mit der mitgelieferten Tarifliste ist die Auswahl nach dem Neustart wieder da`() = runBlocking {
        fun start() = MyTariffs(BundledTariffSource(), freshStore()).also { runBlocking { it.load() } }
        val first = start()
        assertEquals("vorausgewählt ist nichts", emptyList<Any>(), first.state.value.mine)
        val some = first.state.value.available!!.take(2)
        some.forEach { first.choose(it.id, true) }
        assertEquals(some, start().state.value.mine)
    }
}

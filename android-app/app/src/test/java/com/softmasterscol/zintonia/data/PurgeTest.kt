package com.softmasterscol.zintonia.data

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PurgeTest {
    private val m3u = "#EXTM3U\n" + (1..5).joinToString("") { "#EXTINF:-1 group-title=\"G\",Canal $it\nhttp://x.example/$it.m3u8\n" }

    @Test fun removedChannelsDoNotComeBack() = runBlocking {
        val server = MockWebServer()
        repeat(3) { server.enqueue(MockResponse().setBody(m3u)) }
        server.start()
        Repo.init(ApplicationProvider.getApplicationContext())
        assertEquals(5, Repo.addList("Prueba", server.url("/lista.m3u").toString()))

        // Revisión: 1 caído, 1 congelado, 1 lento.
        val u = { i: Int -> "http://x.example/$i.m3u8" }
        Repo.applyCheck((1..5).map(u), mapOf(u(1) to "CAÍDO", u(2) to "CONGELADO", u(3) to "LENTO"))
        assertEquals(2, Repo.purgeDead())
        assertEquals(3, Repo.channels.size)
        assertTrue(Repo.isDead(u(3)))          // el lento se queda
        assertEquals(3, Repo.lists.first().count)

        // Al actualizar la lista, los eliminados no vuelven.
        assertEquals(3, Repo.download(Repo.lists.first()))
        assertEquals(listOf("Canal 3", "Canal 4", "Canal 5"), Repo.channels.map { it.name })

        // Recuperar: vuelven todos.
        Repo.restoreRemoved()
        assertEquals(5, Repo.channels.size)
        assertTrue(Repo.removed.isEmpty())
        server.shutdown()
    }
}

package com.softmasterscol.zintonia.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.net.URLEncoder
import java.util.Calendar

/** Las mismas pruebas de la versión web (tests/test-lib.js), ahora para la app nativa. */
class LibTest {
    private val sample: List<Channel> by lazy {
        val f = listOf(File("../../pruebas/lista-prueba.m3u"), File("../pruebas/lista-prueba.m3u")).first { it.exists() }
        M3u.parse(f.readText(), "l1").channels
    }

    private fun names(q: String, g: String = "") = Search.search(sample, q, g).items.map { it.ch.name }

    @Test fun parseSampleList() {
        assertEquals(4, sample.size)
        assertEquals("Deportes, Fútbol", sample[1].group)
        assertEquals("Infantil", sample[3].group)
        assertEquals("1", sample[0].num)
    }

    @Test fun searchIgnoresAccentsAndTypos() {
        assertEquals(listOf("ESPN Fútbol Colombia"), names("futbol"))
        assertEquals(listOf("ESPN Fútbol Colombia"), names("colombia espn"))
        assertEquals(listOf("Canal Uno Noticias"), names("noticas"))
        assertEquals(listOf("Canal Uno Noticias"), names("noticias uno"))
        assertEquals(listOf("Canal Uno Noticias"), names("notcias"))
        assertEquals(listOf("Caricaturas Niños"), names("infantil"))
        assertEquals(listOf("Caricaturas Niños"), names("ninos"))
        assertEquals(listOf("Cine Acción HD"), names("", "Películas"))
        assertEquals(listOf("ESPN Fútbol Colombia"), names("2"))
    }

    @Test fun connectionOptionsPerChannel() {
        val m3u = listOf(
            "#EXTM3U",
            "#EXTINF:-1 tvg-chno=\"7\" group-title=\"Noticias\",Canal A",
            "#EXTVLCOPT:http-user-agent=VLC/3.0",
            "#EXTVLCOPT:http-referrer=http://ref.example/",
            "http://srv.example/live/a.ts",
            "#EXTINF:-1 group-title=\"Noticias\",Canal B",
            "http://srv.example/live/b.m3u8|User-Agent=Mi%20App&Referer=http://r.example/",
            "#EXTINF:-1 user-agent=\"UA-Atributo\",Canal C",
            "http://srv.example/c",
            "#EXTINF:-1,Canal D",
            "http://srv.example/d"
        ).joinToString("\n")
        val c = M3u.parse(m3u, "l2").channels
        assertEquals(4, c.size)
        assertEquals("7", c[0].num)
        assertEquals("VLC/3.0", c[0].ua)
        assertEquals("http://ref.example/", c[0].ref)
        assertEquals("http://srv.example/live/b.m3u8", c[1].url)
        assertEquals("Mi App", c[1].ua)
        assertEquals("http://r.example/", c[1].ref)
        assertEquals("UA-Atributo", c[2].ua)
        assertEquals("", c[3].ua)
        assertEquals("", c[3].ref)
    }

    @Test fun oldSavedUrls() {
        val u = "http://s.com/x.m3u8#zh=" + URLEncoder.encode("Mozilla/5.0 X\nhttps://a.com/", "UTF-8").replace("+", "%20")
        val (url, ua, ref) = WebMigration.oldUrl(u)
        assertEquals("http://s.com/x.m3u8", url)
        assertEquals("Mozilla/5.0 X", ua)
        assertEquals("https://a.com/", ref)
    }

    @Test fun designHelpers() {
        assertEquals("HD", Text.qualityTag("Cine Acción HD"))
        assertEquals("FHD", Text.qualityTag("Gol Max FHD"))
        assertEquals("4K", Text.qualityTag("Estrenos UHD"))
        assertEquals("", Text.qualityTag("HDTV Noticias"))
        assertEquals("", Text.qualityTag("Shadow"))
        val cal = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 6, 19, 5, 0) }
        val now = cal.timeInMillis
        assertEquals("hace 8 min", Text.since(now - 8 * 60000, now))
        assertEquals("hace 3 h", Text.since(now - 3 * 3600000, now))
        assertEquals("ayer", Text.since(now - 30 * 3600000L, now))
        val clock = Text.clock(cal)
        assertEquals("7:05", clock.time)
        assertEquals("p. m.", clock.ampm)
        assertEquals("dom, 6 dic", clock.date)
        val night = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 7, 0, 30, 0) }
        assertEquals("12:30", Text.clock(night).time)
    }
}

package com.softmasterscol.zintonia.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

@RunWith(RobolectricTestRunner::class)
class EpgTest {
    // Así viene la guía de Colombia (epgshare01).
    private val xml = """<?xml version='1.0' encoding='utf-8'?>
<tv>
  <channel id="Canal.1.co"><display-name lang="es">Canal 1</display-name></channel>
  <channel id="Caracol.co"><display-name lang="es">Caracol</display-name></channel>
  <channel id="RCN.co"><display-name lang="es">RCN</display-name></channel>
  <channel id="City.TV.co"><display-name lang="es">City TV</display-name></channel>
  <channel id="RCN.HDTV.2.(RCNHD2).co"><display-name lang="es">RCN HDTV 2 (RCNHD2)</display-name></channel>
  <programme start="20261210120000 +0000" stop="20261210130000 +0000" channel="Caracol.co"><title lang="es">Noticias Caracol</title></programme>
  <programme start="20261210130000 +0000" stop="20261210140000 +0000" channel="Caracol.co"><title lang="es">Día a Día &amp; más</title></programme>
  <programme start="20261210070000 -0500" stop="20261210080000 -0500" channel="RCN.co"><title>Noticias RCN</title></programme>
</tv>"""

    private fun build(bytes: ByteArray, from: Long): Epg.Data {
        val b = Epg.Builder(from)
        Epg.parse(bytes.inputStream(), b)
        return b.build()
    }

    @Test fun readsTimesWithOffset() {
        assertEquals(Epg.time("20261210120000 +0000"), Epg.time("20261210070000 -0500"))
        assertEquals(1796904000000L, Epg.time("20261210120000 +0000"))
    }

    @Test fun parsesPlainAndGzip() {
        val from = Epg.time("20261210123000 +0000")
        val gz = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(xml.toByteArray()) } }.toByteArray()
        for (d in listOf(build(xml.toByteArray(), from), build(gz, from))) {
            val p = d.progs["Caracol.co"]!!
            assertEquals(2, p.size)
            assertEquals("Día a Día & más", p[1].title)
            assertEquals(1, d.progs["RCN.co"]!!.size)
        }
    }

    @Test fun dropsFinishedPrograms() {
        val d = build(xml.toByteArray(), Epg.time("20261210133000 +0000"))
        assertEquals(listOf("Día a Día & más"), d.progs["Caracol.co"]!!.map { it.title })
        assertTrue(d.progs["RCN.co"] == null)
    }

    @Test fun namesMatchLikeTheLists() {
        val d = build(xml.toByteArray(), 0)
        fun id(name: String) = d.byKey[Epg.key(name)]?.firstOrNull()
        assertEquals("Caracol.co", id("Caracol TV (1080p)"))
        assertEquals("RCN.co", id("Canal RCN (1080p)"))
        assertEquals("Canal.1.co", id("Canal 1 (Colombia) (1080p)"))
        assertEquals("City.TV.co", id("Citytv Bogota (1080p)"))
        assertEquals("RCN.HDTV.2.(RCNHD2).co", id("RCN HD2 (1080p)"))
        // Que no se confundan canales distintos.
        assertEquals(null, id("Caracol Internacional (1080p)"))
        assertEquals(null, id("Caracol HD2 (1080p)"))
        assertNotEquals(Epg.key("RCN Novelas"), Epg.key("RCN"))
        assertNotEquals(Epg.key("Canal TRO + (1080p)"), Epg.key("Canal TRO"))
    }

    @Test fun countryFromList() {
        assertEquals("co", M3u.country("", "Canal1.co@SD"))
        assertEquals("al", M3u.country("AL", "Kanali7.al"))
        assertEquals("", M3u.country("", "Pluto123"))
    }
}

package com.softmasterscol.zintonia.data

import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

class CheckerTest {
    private val server = MockWebServer()
    private val client = OkHttpClient()
    private fun ts(packets: Int) = Buffer().write(ByteArray(188 * packets) { i -> if (i % 188 == 0) 0x47 else 0x11 })
    private fun iso(ms: Long) = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(ms))
    private fun media(vararg segs: String, extra: String = "") =
        "#EXTM3U\n#EXT-X-TARGETDURATION:6\n$extra" + segs.joinToString("") { "#EXTINF:6,\n$it\n" }

    @Before fun up() {
        val old = System.currentTimeMillis() - 3 * 3600_000L
        var calls = 0
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path?.substringBefore('?')) {
                "/master.m3u8" -> MockResponse().setBody("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=5000000\nhd/index.m3u8\n#EXT-X-STREAM-INF:BANDWIDTH=800000\nsd/index.m3u8\n")
                "/sd/index.m3u8" -> MockResponse().setBody(media("seg1.ts", "seg2.ts"))
                "/sd/seg2.ts" -> MockResponse().setBody(ts(100))
                "/hd/index.m3u8" -> MockResponse().setResponseCode(404)
                "/empty.m3u8" -> MockResponse().setBody("#EXTM3U\n#EXT-X-ENDLIST\n")
                "/live.ts" -> MockResponse().setBody(ts(400))
                "/broken.m3u8" -> MockResponse().setBody(media("missing.ts"))
                // Servidor caído que igual responde 200 con una página.
                "/html.m3u8" -> MockResponse().setBody(media("page.ts"))
                "/page.ts" -> MockResponse().setBody("<html><body>Stream not found</body></html>" + " ".repeat(500))
                "/html.ts" -> MockResponse().setBody("<!DOCTYPE html><html>Error 403</html>" + " ".repeat(40000))
                // Segmento disfrazado de imagen PNG (el reproductor no lo abre).
                "/png.m3u8" -> MockResponse().setBody(media("img.ts"))
                "/img.ts" -> MockResponse().setBody(Buffer().write(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte()) + ByteArray(2000) + ts(50).readByteArray()))
                "/drm.m3u8" -> MockResponse().setBody(media("a.ts", extra = "#EXT-X-KEY:METHOD=SAMPLE-AES,URI=\"skd://x\",KEYFORMAT=\"com.apple.streamingkeydelivery\"\n"))
                "/frozen.m3u8" -> MockResponse().setBody(media("f.ts", extra = "#EXT-X-PROGRAM-DATE-TIME:${iso(old)}\n"))
                // Hora del servidor atrasada, pero la lista sí avanza: está en vivo.
                "/badclock.m3u8" -> { calls++; MockResponse().setBody("#EXTM3U\n#EXT-X-TARGETDURATION:2\n#EXT-X-PROGRAM-DATE-TIME:${iso(old)}\n#EXTINF:2,\nsd/seg2.ts?n=$calls\n") }
                "/fresh.m3u8" -> MockResponse().setBody(media("sd/seg2.ts", extra = "#EXT-X-PROGRAM-DATE-TIME:${iso(System.currentTimeMillis() - 10_000)}\n"))
                "/hevc.m3u8" -> MockResponse().setBody("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=900000,CODECS=\"hvc1.1.6.L93.B0,mp4a.40.2\"\nsd/index.m3u8\n")
                // 2 segundos de video que tarda más de 2 segundos en llegar.
                "/slow.m3u8" -> MockResponse().setBody("#EXTM3U\n#EXTINF:2,\nslow.ts\n")
                "/slow.ts" -> MockResponse().setBody(ts(2000)).throttleBody(64 * 1024, 1, TimeUnit.SECONDS)
                "/aes.m3u8" -> MockResponse().setBody(media("enc.ts", extra = "#EXT-X-KEY:METHOD=AES-128,URI=\"key.bin\"\n"))
                "/key.bin" -> MockResponse().setBody(Buffer().write(ByteArray(16)))
                "/enc.ts" -> MockResponse().setBody(Buffer().write(ByteArray(4000) { (it * 7).toByte() }))
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.start()
    }

    @After fun down() = server.shutdown()

    private fun check(p: String, hevc: Boolean = true) = Checker.check(client, server.url(p).toString(), hevc = hevc)

    @Test fun masterUsesLightestQuality() = assertEquals(Verdict.OK, check("/master.m3u8"))
    @Test fun notFoundIsDead() = assertFalse(Checker.isAlive(client, server.url("/nope.m3u8").toString()))
    @Test fun emptyPlaylistIsDead() = assertEquals(Verdict.DEAD, check("/empty.m3u8"))
    @Test fun missingSegmentIsDead() = assertEquals(Verdict.DEAD, check("/broken.m3u8"))
    @Test fun rawStreamIsAlive() = assertTrue(Checker.isAlive(client, server.url("/live.ts").toString()))
    @Test fun errorPageIsNotVideo() {
        assertEquals(Verdict.DEAD, check("/html.m3u8"))
        assertEquals(Verdict.DEAD, check("/html.ts"))
    }
    @Test fun imageDisguisedSegmentIsDead() = assertEquals(Verdict.DEAD, check("/png.m3u8"))
    @Test fun drmIsLocked() = assertEquals(Verdict.LOCKED, check("/drm.m3u8"))
    @Test fun oldPlaylistIsFrozen() {
        assertEquals(Verdict.FROZEN, check("/frozen.m3u8"))
        assertEquals(Verdict.OK, check("/fresh.m3u8"))
        assertEquals(Verdict.OK, check("/badclock.m3u8"))
    }
    @Test fun hevcWithoutDecoder() {
        assertEquals(Verdict.UNSUPPORTED, check("/hevc.m3u8", hevc = false))
        assertEquals(Verdict.OK, check("/hevc.m3u8", hevc = true))
    }
    @Test fun slowSegmentIsSlow() = assertEquals(Verdict.SLOW, check("/slow.m3u8"))
    @Test fun aes128WithKeyIsOk() = assertEquals(Verdict.OK, check("/aes.m3u8"))
    @Test fun mediaSniffing() {
        assertTrue(Checker.isMedia(ts(3).readByteArray()))
        assertTrue(Checker.isMedia("ID3".toByteArray() + ByteArray(20)))
        assertTrue(Checker.isMedia(byteArrayOf(0, 0, 0, 24) + "ftypisom".toByteArray() + ByteArray(20)))
        assertFalse(Checker.isMedia("<html><head></head><body>no</body></html>".toByteArray()))
        assertFalse(Checker.isMedia("{\"error\":\"forbidden\"}...........".toByteArray()))
        assertTrue(Checker.isPlaylist("\uFEFF\n#EXTM3U\n".toByteArray()))
    }
}

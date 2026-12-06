package com.softmasterscol.zintonia.data

import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CheckerTest {
    private val server = MockWebServer()
    private val client = OkHttpClient()
    private val ts = Buffer().write(ByteArray(188 * 4) { 0x47 })

    @Before fun up() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/master.m3u8" -> MockResponse().setBody("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nhd/index.m3u8\n")
                "/hd/index.m3u8" -> MockResponse().setBody("#EXTM3U\n#EXTINF:6,\nseg1.ts\n#EXTINF:6,\nseg2.ts\n")
                "/hd/seg2.ts" -> MockResponse().setBody(ts.clone())
                "/empty.m3u8" -> MockResponse().setBody("#EXTM3U\n#EXT-X-ENDLIST\n")
                "/live.ts" -> MockResponse().setBody(ts.clone())
                "/broken.m3u8" -> MockResponse().setBody("#EXTM3U\n#EXTINF:6,\nmissing.ts\n")
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.start()
    }

    @After fun down() = server.shutdown()

    private fun url(p: String) = server.url(p).toString()

    @Test fun masterToVariantToSegmentIsAlive() = assertTrue(Checker.isAlive(client, url("/master.m3u8")))
    @Test fun notFoundIsDead() = assertFalse(Checker.isAlive(client, url("/nope.m3u8")))
    @Test fun emptyPlaylistIsDead() = assertFalse(Checker.isAlive(client, url("/empty.m3u8")))
    @Test fun missingSegmentIsDead() = assertFalse(Checker.isAlive(client, url("/broken.m3u8")))
    @Test fun rawStreamIsAlive() = assertTrue(Checker.isAlive(client, url("/live.ts")))
}

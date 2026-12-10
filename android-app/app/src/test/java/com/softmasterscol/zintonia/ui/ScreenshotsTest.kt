package com.softmasterscol.zintonia.ui

import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.softmasterscol.zintonia.data.Channel
import com.softmasterscol.zintonia.data.M3uList
import com.softmasterscol.zintonia.data.Recent
import com.softmasterscol.zintonia.data.Repo
import com.softmasterscol.zintonia.player.ZPlayer
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Capturas de cada pantalla para revisar el diseño sin televisor. Solo corre con -Pcapturas. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1280dp-h720dp-land-mdpi")
class ScreenshotsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun fill() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        Repo.init(ctx)
        val groups = listOf("Noticias", "Deportes", "Películas", "Infantil", "Música", "Documentales", "Colombia", "México")
        val chs = (1..60).map { i ->
            val g = groups[i % groups.size]
            Channel("l1", i.toString(), "$g ${listOf("Uno", "HD", "Plus", "24 horas", "FHD", "Max")[i % 6]} $i", g, "http://x.example/$i.m3u8", "")
        }
        Repo.importLegacy(
            listOf(M3uList("l1", "Mi lista", "http://proveedor.example/lista.m3u", 60, System.currentTimeMillis() - 3600000)),
            listOf(chs[2].url, chs[5].url, chs[9].url),
            listOf(4, 7, 11).map { val c = chs[it]; Recent(c.name, c.group, c.url, c.num, c.logo, "", "", System.currentTimeMillis() - it * 600000L) },
            0, "all"
        )
        runBlocking { Repo.importLegacyChannels("l1", chs) }
        Repo.applyCheck(chs.map { it.url }, mapOf(chs[1].url to "CAÍDO", chs[3].url to "LENTO", chs[6].url to "CONGELADO"))
        Repo.loading = false
        // Guía de ejemplo: programas para los primeros canales.
        val now = System.currentTimeMillis()
        val b = com.softmasterscol.zintonia.data.Epg.Builder(now)
        for (i in 1..8) {
            val g = groups[i % groups.size]
            val id = "C$i.co"
            b.channel(id, listOf(chs[i - 1].name))
            b.prog(id, now - 20 * 60000L, now + 40 * 60000L, listOf("Noticias de la mañana", "Fútbol: Millonarios vs Nacional", "La película de la tarde", "Dibujos animados")[i % 4])
            b.prog(id, now + 40 * 60000L, now + 100 * 60000L, "$g en la noche")
        }
        com.softmasterscol.zintonia.data.Epg.apply(b.build())
    }

    private fun shot(name: String, player: ZPlayer, setup: () -> Unit) {
        rule.runOnUiThread { setup(); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
        repeat(15) { rule.mainClock.advanceTimeBy(100) }
        rule.mainClock.advanceTimeBy(100)
        val v = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { v.draw(android.graphics.Canvas(bmp)) }
        val dir = File(System.getProperty("zshotsDir") ?: "capturas").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun screens() {
        assumeTrue(System.getProperty("zshots") == "1")
        fill()
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val player = ZPlayer(ctx)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) { ZintoniaApp(player) }
        }
        shot("1-inicio", player) { Nav.go(Screen.Home) }
        shot("2-tv-en-vivo", player) { Nav.go(Screen.Live) }
        shot("3-buscar", player) { Nav.searchQuery = "DEPORTES"; Nav.go(Screen.Search) }
        shot("4-favoritos", player) { Nav.go(Screen.Favs) }
        shot("5-mis-listas", player) { Nav.go(Screen.Lists) }
        shot("6-agregar", player) { Nav.go(Screen.Add) }
        shot("7-pantalla-completa", player) { Nav.go(Screen.Live); player.playFull(Repo.channels[3], Repo.channels, 3) }
    }
}

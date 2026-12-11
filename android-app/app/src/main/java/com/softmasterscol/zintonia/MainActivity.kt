package com.softmasterscol.zintonia

import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.lifecycle.lifecycleScope
import com.softmasterscol.zintonia.data.Epg
import com.softmasterscol.zintonia.data.M3uList
import com.softmasterscol.zintonia.data.Repo
import com.softmasterscol.zintonia.data.WebMigration
import com.softmasterscol.zintonia.player.ZPlayer
import com.softmasterscol.zintonia.ui.ZintoniaApp
import com.softmasterscol.zintonia.ui.handleKey
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

class MainActivity : ComponentActivity() {
    private lateinit var player: ZPlayer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        Repo.init(applicationContext)
        Epg.init(applicationContext)
        player = ZPlayer(this)

        setContent {
            // Todo se diseña para una pantalla de 1280 x 720 y se escala a la del televisor.
            // Se usa el lado que más limita: en pantallas alargadas (radios de carro 1920 x 720,
            // 1024 x 600) no se corta nada abajo; sobra ancho, y las columnas se estiran.
            val conf = LocalConfiguration.current
            val dm = resources.displayMetrics
            val widthPx = maxOf(dm.widthPixels, (conf.screenWidthDp * dm.density).toInt())
            val heightPx = maxOf(dm.heightPixels, (conf.screenHeightDp * dm.density).toInt())
            val density = Density(minOf(widthPx / 1280f, heightPx / 720f), 1f)
            CompositionLocalProvider(LocalDensity provides density) {
                ZintoniaApp(player)
            }
        }

        lifecycleScope.launch { startup() }
        // La guía avanza sola: "Ahora" cambia sin tocar nada.
        lifecycleScope.launch { while (true) { delay(30_000); Epg.tick() } }
        // Con la app abierta por días, la guía se renueva cada 12 horas (refresh revisa la edad).
        lifecycleScope.launch { while (true) { delay(3600_000); try { Epg.refresh() } catch (_: Exception) { } } }
    }

    /** Al abrir: pasar los datos de la versión anterior (solo una vez), leer las listas y actualizar las que falten. */
    private suspend fun startup() {
        if (!Repo.flag("migrated")) {
            val legacy = suspendCoroutine { cont -> WebMigration.read(this) { cont.resume(it) } }
            if (legacy != null && Repo.lists.isEmpty()) {
                Repo.importLegacy(legacy.lists, legacy.favs, legacy.recents, legacy.aspect, legacy.liveGroup)
                for ((id, chs) in legacy.channels) if (chs.isNotEmpty()) Repo.importLegacyChannels(id, chs)
                if (legacy.seeded) Repo.setFlag("seeded")
            }
            Repo.setFlag("migrated")
        }
        val missing = try { Repo.loadSaved() } catch (e: Exception) { Repo.lists }
        lifecycleScope.launch { try { Epg.load() } catch (_: Exception) { } }

        Repo.loading = false
        Repo.updating = true
        // 1.3.0: las listas guardadas antes no tenían tvg-id ni país (sirven para la guía). Se descargan otra vez una vez.
        val again = if (!Repo.flag("tvgIds")) Repo.lists.filter { l -> missing.none { it.id == l.id } } else emptyList()
        // Primera vez: una lista de prueba en español para que la app no arranque vacía.
        if (Repo.lists.isEmpty() && !Repo.flag("seeded")) {
            Repo.setFlag("seeded")
            try { Repo.addList("Español (prueba)", SEED_URL) } catch (_: Exception) { }
        }
        // Canales nacionales de Colombia: se agrega una sola vez (también a quien ya tenía la app).
        // Si el usuario la quita, no vuelve a aparecer.
        // Si falla la descarga (sin internet), se intenta otra vez la próxima vez que se abra.
        if (!Repo.flag("seedCo")) {
            if (Repo.lists.any { it.url == SEED_CO_URL }) Repo.setFlag("seedCo")
            else try { Repo.addList("Colombia", SEED_CO_URL); Repo.setFlag("seedCo") } catch (_: Exception) { }
        }
        // Listas abiertas del mundo (1.3.0): se agregan una sola vez, igual que Colombia.
        seedList("seedFreeTv", "Free-TV (mundo)", SEED_FREETV_URL)
        seedList("seedIptvAll", "iptv-org (todos)", SEED_IPTV_ALL_URL)
        for (l: M3uList in missing + again) {
            try { Repo.download(l) } catch (_: Exception) { }
        }
        Repo.setFlag("tvgIds")
        Repo.updating = false

        // Guías de programación de Colombia: se agregan una sola vez (si la quitan, no vuelve).
        if (!Repo.flag("seedEpgCo")) { Epg.CO_URLS.forEach { Epg.seed(it) }; Repo.setFlag("seedEpgCo") }
        try { Epg.refresh() } catch (_: Exception) { }
    }

    /** Agrega una lista precargada una sola vez. Si falla (sin internet), se intenta la próxima vez que se abra. */
    private suspend fun seedList(flag: String, name: String, url: String) {
        if (Repo.flag(flag)) return
        if (Repo.lists.any { it.url == url }) { Repo.setFlag(flag); return }
        try { Repo.addList(name, url); Repo.setFlag(flag) } catch (_: Exception) { }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (handleKey(event, player, this)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onStart() {
        super.onStart()
        player.onAppStart()
    }

    override fun onStop() {
        player.onAppStop()
        super.onStop()
    }

    override fun onDestroy() {
        if (isFinishing) player.release()
        super.onDestroy()
    }

    companion object {
        const val SEED_URL = "https://cdn.jsdelivr.net/gh/iptv-org/iptv@gh-pages/languages/spa.m3u"
        const val SEED_CO_URL = "https://cdn.jsdelivr.net/gh/iptv-org/iptv@gh-pages/countries/co.m3u"
        const val SEED_FREETV_URL = "https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8"
        const val SEED_IPTV_ALL_URL = "https://iptv-org.github.io/iptv/index.m3u"
    }
}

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
import com.softmasterscol.zintonia.data.M3uList
import com.softmasterscol.zintonia.data.Repo
import com.softmasterscol.zintonia.data.WebMigration
import com.softmasterscol.zintonia.player.ZPlayer
import com.softmasterscol.zintonia.ui.ZintoniaApp
import com.softmasterscol.zintonia.ui.handleKey
import kotlinx.coroutines.launch
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

class MainActivity : ComponentActivity() {
    private lateinit var player: ZPlayer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        Repo.init(applicationContext)
        player = ZPlayer(this)

        setContent {
            // Todo se diseña para una pantalla de 1280 x 720 y se escala a la del televisor.
            val conf = LocalConfiguration.current
            val dm = resources.displayMetrics
            val widthPx = maxOf(dm.widthPixels, (conf.screenWidthDp * dm.density).toInt())
            val density = Density(widthPx / 1280f, 1f)
            CompositionLocalProvider(LocalDensity provides density) {
                ZintoniaApp(player)
            }
        }

        lifecycleScope.launch { startup() }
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

        Repo.loading = false
        Repo.updating = true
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
        for (l: M3uList in missing) {
            try { Repo.download(l) } catch (_: Exception) { }
        }
        Repo.updating = false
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
    }
}

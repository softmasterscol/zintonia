package com.softmasterscol.zintonia.data

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import org.json.JSONArray
import org.json.JSONObject

/**
 * Las versiones 0.x de Zintonia eran una página web (Capacitor) que guardaba todo en el localStorage
 * de http://localhost. Al actualizar a la app nativa se leen esos datos una sola vez, para que nadie
 * pierda sus listas, favoritos ni canales vistos.
 */
object WebMigration {
    class Legacy(
        val lists: List<M3uList>,
        val channels: Map<String, List<Channel>>,
        val favs: List<String>,
        val recents: List<Recent>,
        val aspect: Int,
        val liveGroup: String,
        val seeded: Boolean
    )

    private const val JS = """<!doctype html><html><body><script>
      var out = {};
      try {
        for (var i = 0; i < localStorage.length; i++) {
          var k = localStorage.key(i);
          if (k && k.indexOf('z.') === 0) { out[k.substring(2)] = localStorage.getItem(k); }
        }
      } catch (e) {}
      ZM.done(JSON.stringify(out));
    </script></body></html>"""

    /** cb recibe null si no había nada que pasar (o no se pudo leer). Siempre se llama una vez. */
    @SuppressLint("SetJavaScriptEnabled")
    fun read(ctx: Context, cb: (Legacy?) -> Unit) {
        val main = Handler(Looper.getMainLooper())
        var finished = false
        var web: WebView? = null
        fun finish(v: Legacy?) {
            if (finished) return
            finished = true
            main.post {
                try { web?.destroy() } catch (e: Exception) { /* nada */ }
                web = null
                cb(v)
            }
        }
        try {
            val w = WebView(ctx.applicationContext)
            web = w
            w.settings.javaScriptEnabled = true
            w.settings.domStorageEnabled = true
            w.addJavascriptInterface(object {
                @JavascriptInterface
                fun done(json: String) { finish(parse(json)) }
            }, "ZM")
            w.loadDataWithBaseURL("http://localhost/", JS, "text/html", "utf-8", null)
            main.postDelayed({ finish(null) }, 8000)
        } catch (e: Throwable) {
            // Equipos sin WebView: no hay datos viejos que leer.
            finish(null)
        }
    }

    // La versión 0.3.2 a 0.3.4 guardaba agente y referer pegados al enlace: enlace#zh=agente%0Areferer
    internal fun oldUrl(u: String): Triple<String, String, String> {
        val i = u.indexOf("#zh=")
        if (i < 0) return Triple(u, "", "")
        val p = try { java.net.URLDecoder.decode(u.substring(i + 4), "UTF-8").split('\n') } catch (e: Exception) { emptyList() }
        return Triple(u.substring(0, i), p.getOrElse(0) { "" }, p.getOrElse(1) { "" })
    }

    fun parse(json: String): Legacy? = try {
        val all = JSONObject(json)
        fun value(k: String): String? = if (all.has(k)) all.getString(k) else null
        val listsArr = value("lists")?.let { JSONArray(it) } ?: JSONArray()
        val lists = ArrayList<M3uList>()
        val channels = HashMap<String, List<Channel>>()
        for (i in 0 until listsArr.length()) {
            val o = listsArr.getJSONObject(i)
            val id = o.optString("id")
            if (id.isEmpty() || o.optString("url").isEmpty()) continue
            lists.add(M3uList(id, o.optString("name", "Mi lista"), o.optString("url"), o.optInt("count"), o.optLong("updated")))
            // Filas guardadas: [nombre, grupo, enlace, número, logo, agente, referer]
            val rows = value("ch.$id")?.let { try { JSONArray(it) } catch (e: Exception) { null } } ?: continue
            val chs = ArrayList<Channel>(rows.length())
            for (r in 0 until rows.length()) {
                val a = rows.optJSONArray(r) ?: continue
                val (url, ua0, ref0) = oldUrl(a.optString(2))
                chs.add(Channel(id, a.optString(3), a.optString(0), a.optString(1), url, a.optString(4),
                    a.optString(5).ifEmpty { ua0 }, a.optString(6).ifEmpty { ref0 }))
            }
            if (chs.isNotEmpty()) channels[id] = chs
        }
        val favArr = value("fav")?.let { JSONArray(it) } ?: JSONArray()
        val favs = (0 until favArr.length()).map { oldUrl(favArr.optString(it)).first }.filter { it.isNotEmpty() }
        val recArr = value("recent")?.let { JSONArray(it) } ?: JSONArray()
        val recents = (0 until recArr.length()).mapNotNull {
            val o = recArr.optJSONObject(it) ?: return@mapNotNull null
            val (url, ua0, ref0) = oldUrl(o.optString("url"))
            if (url.isEmpty()) null
            else Recent(o.optString("name"), o.optString("group"), url, o.optString("num"), o.optString("logo"),
                o.optString("ua").ifEmpty { ua0 }, o.optString("ref").ifEmpty { ref0 }, o.optLong("at"))
        }
        val aspect = value("aspect")?.toIntOrNull() ?: 0
        val liveGroup = value("liveGroup")?.let { try { JSONArray("[$it]").getString(0) } catch (e: Exception) { null } } ?: "all"
        val seeded = value("seeded") == "true"
        if (lists.isEmpty() && favs.isEmpty() && recents.isEmpty() && !seeded) null
        else Legacy(lists, channels, favs, recents, aspect, liveGroup, seeded)
    } catch (e: Exception) {
        null
    }
}

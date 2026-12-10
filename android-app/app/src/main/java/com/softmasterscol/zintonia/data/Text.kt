package com.softmasterscol.zintonia.data

import java.text.Normalizer
import java.util.Calendar

/** Utilidades de texto: búsqueda sin tildes, iniciales, calidad en el nombre, "hace..." y reloj. */
object Text {
    private val marks = Regex("\\p{Mn}+")

    /** Minúsculas y sin tildes, conservando la longitud (sirve para resaltar coincidencias). */
    fun norm(s: String): String {
        var ascii = true
        for (c in s) if (c.code > 127) { ascii = false; break }
        if (ascii) return s.lowercase()
        val out = StringBuilder(s.length)
        for (c in s) {
            if (c.code <= 127) { out.append(c.lowercaseChar()); continue }
            val base = marks.replace(Normalizer.normalize(c.toString(), Normalizer.Form.NFD), "")
            out.append(if (base.length == 1) base[0].lowercaseChar() else c.lowercaseChar())
        }
        return out.toString()
    }

    fun initials(name: String): String {
        val words = name.replace(Regex("[^A-Za-z0-9À-ſ ]"), " ").trim().split(Regex("\\s+"))
        val out = StringBuilder()
        for (w in words) {
            if (out.length >= 2) break
            if (w.isNotEmpty()) out.append(w[0].uppercaseChar())
        }
        return if (out.isEmpty()) "?" else out.toString()
    }

    private val quality = Regex("(^|[^a-z0-9])(4k|uhd|fhd|hd|sd)([^a-z0-9]|$)", RegexOption.IGNORE_CASE)

    /** Calidad que dice el nombre del canal ("ESPN HD", "Cine 4K"...). Vacío si no dice. */
    fun qualityTag(name: String): String {
        val m = quality.find(name) ?: return ""
        val q = m.groupValues[2].uppercase()
        return if (q == "UHD") "4K" else q
    }

    /** "hace 5 min", "hace 2 h", "ayer"... */
    fun since(ts: Long, now: Long = System.currentTimeMillis()): String {
        if (ts <= 0) return ""
        val m = Math.round((now - ts) / 60000.0)
        return when {
            m < 1 -> "hace un momento"
            m < 60 -> "hace $m min"
            m < 1440 -> "hace ${Math.round(m / 60.0)} h"
            m < 2880 -> "ayer"
            else -> "hace ${Math.round(m / 1440.0)} días"
        }
    }

    private val days = arrayOf("dom", "lun", "mar", "mié", "jue", "vie", "sáb")
    private val months = arrayOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")

    data class Clock(val time: String, val ampm: String, val date: String)

    /** Hora corta de un programa: "7:30 p. m.". */
    fun hm(ts: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = ts }
        val k = clock(c)
        return k.time + " " + k.ampm
    }

    /** Hora y fecha para la barra superior: "7:32" "p. m." "sáb, 3 oct". */
    fun clock(c: Calendar = Calendar.getInstance()): Clock {
        var h = c.get(Calendar.HOUR_OF_DAY)
        val m = c.get(Calendar.MINUTE)
        val ampm = if (h < 12) "a. m." else "p. m."
        h %= 12
        if (h == 0) h = 12
        return Clock(
            "$h:" + (if (m < 10) "0" else "") + m,
            ampm,
            days[c.get(Calendar.DAY_OF_WEEK) - 1] + ", " + c.get(Calendar.DAY_OF_MONTH) + " " + months[c.get(Calendar.MONTH)]
        )
    }
}

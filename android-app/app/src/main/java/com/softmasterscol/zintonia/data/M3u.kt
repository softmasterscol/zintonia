package com.softmasterscol.zintonia.data

import java.io.BufferedReader
import java.net.URLDecoder

/** Lector de listas M3U, línea por línea (aguanta listas enormes sin cargarlas completas en memoria). */
object M3u {
    class Result(val channels: List<Channel>, val looksLikeM3u: Boolean)

    private class Inf(val name: String, val attrs: Map<String, String>, var group: String)

    private val attrRe = Regex("([A-Za-z0-9_\\-]+)=\"([^\"]*)\"")

    private fun splitInf(line: String): Inf {
        var inQ = false
        var comma = -1
        for (i in 8 until line.length) {
            val c = line[i]
            if (c == '"') inQ = !inQ
            else if (c == ',' && !inQ) { comma = i; break }
        }
        val head = if (comma < 0) line.substring(8) else line.substring(8, comma)
        val name = if (comma < 0) "" else line.substring(comma + 1).trim()
        val attrs = HashMap<String, String>()
        for (m in attrRe.findAll(head)) attrs[m.groupValues[1].lowercase()] = m.groupValues[2]
        return Inf(name, attrs, attrs["group-title"] ?: "")
    }

    private fun decode(v: String): String = try { URLDecoder.decode(v, "UTF-8") } catch (e: Exception) { v }

    class UrlOptions(val url: String, val ua: String, val ref: String)

    /** Estilo Kodi: http://servidor/canal.ts|User-Agent=VLC&Referer=http://... */
    fun splitUrlOptions(raw: String): UrlOptions {
        val bar = raw.indexOf('|')
        if (bar < 0) return UrlOptions(raw, "", "")
        var ua = ""
        var ref = ""
        for (part in raw.substring(bar + 1).split('&')) {
            val eq = part.indexOf('=')
            if (eq < 0) continue
            val k = part.substring(0, eq).trim().lowercase()
            val v = decode(part.substring(eq + 1))
            if (k == "user-agent") ua = v else if (k == "referer" || k == "referrer") ref = v
        }
        return UrlOptions(raw.substring(0, bar).trim(), ua, ref)
    }

    fun parse(text: String, listId: String): Result = parse(text.reader().buffered(), listId)

    /** País del canal: tvg-country ("CO", "CO;VE") o la terminación del tvg-id ("Canal1.co@SD"). */
    internal fun country(tvgCountry: String, tvgId: String): String {
        val c = tvgCountry.split(';', ',', ' ').firstOrNull { it.length == 2 }
        if (c != null) return c.lowercase()
        val id = tvgId.substringBefore('@')
        val dot = id.lastIndexOf('.')
        return if (dot > 0 && id.length - dot == 3) id.substring(dot + 1).lowercase() else ""
    }

    fun parse(reader: BufferedReader, listId: String): Result {
        val out = ArrayList<Channel>()
        var cur: Inf? = null
        var n = 0
        var optUa = ""
        var optRef = ""
        var looks = false
        while (true) {
            val raw = reader.readLine() ?: break
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#EXTM3U")) { looks = true; continue }
            if (line.startsWith("#EXTINF")) { looks = true; cur = splitInf(line); continue }
            if (line.startsWith("#EXTGRP:")) {
                if (cur != null && cur.group.isEmpty()) cur.group = line.substring(8).trim()
                continue
            }
            if (line.startsWith("#EXTVLCOPT:")) {
                val low = line.lowercase()
                if (low.startsWith("#extvlcopt:http-user-agent=")) optUa = line.substring(27).trim()
                else if (low.startsWith("#extvlcopt:http-referrer=")) optRef = line.substring(25).trim()
                continue
            }
            if (line[0] == '#') continue
            n++
            val u = splitUrlOptions(line)
            val c = cur
            var name = if (c != null) c.name.ifEmpty { c.attrs["tvg-name"] ?: "" } else ""
            if (name.isEmpty()) name = "Canal $n"
            val ua = u.ua.ifEmpty { optUa }.ifEmpty { c?.attrs?.get("user-agent") ?: c?.attrs?.get("http-user-agent") ?: "" }
            val ref = u.ref.ifEmpty { optRef }.ifEmpty { c?.attrs?.get("http-referrer") ?: c?.attrs?.get("referrer") ?: "" }
            val tvgId = c?.attrs?.get("tvg-id")?.trim() ?: ""
            out.add(
                Channel(
                    listId = listId,
                    num = c?.attrs?.get("tvg-chno")?.takeIf { it.isNotEmpty() } ?: n.toString(),
                    name = name,
                    group = c?.group?.takeIf { it.isNotEmpty() } ?: "Sin grupo",
                    url = u.url,
                    logo = c?.attrs?.get("tvg-logo") ?: "",
                    ua = ua,
                    ref = ref,
                    tvgId = tvgId,
                    country = country(c?.attrs?.get("tvg-country") ?: "", tvgId)
                )
            )
            cur = null
            optUa = ""
            optRef = ""
        }
        return Result(out, looks)
    }
}

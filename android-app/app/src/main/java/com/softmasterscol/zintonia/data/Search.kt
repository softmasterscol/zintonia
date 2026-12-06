package com.softmasterscol.zintonia.data

/**
 * Búsqueda tolerante (el diferencial de Zintonia): sin tildes, con un error de escritura,
 * en cualquier orden y por nombre, grupo o número.
 */
object Search {
    class Word(val w: String, val start: Int)

    class Hit(val ch: Channel, val score: Int, val ranges: List<IntRange>)

    class Result(val items: List<Hit>, val total: Int)

    fun words(s: String): List<Word> {
        val out = ArrayList<Word>(4)
        var i = 0
        while (i < s.length) {
            while (i < s.length && s[i].isWhitespace()) i++
            if (i >= s.length) break
            val start = i
            while (i < s.length && !s[i].isWhitespace()) i++
            out.add(Word(s.substring(start, i), start))
        }
        return out
    }

    fun lev(a: String, b: String): Int {
        val m = a.length
        val n = b.length
        var prev = IntArray(n + 1) { it }
        var cur = IntArray(n + 1)
        for (i in 1..m) {
            cur[0] = i
            for (j in 1..n) {
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            val t = prev; prev = cur; cur = t
        }
        return prev[n]
    }

    private class Score(val s: Int, val off: Int)

    // 3 empieza igual, 2 lo contiene, 1 casi igual (un error).
    private fun wordScore(t: String, w: String): Score? {
        if (w.startsWith(t)) return Score(3, 0)
        val p = w.indexOf(t)
        if (t.length >= 3 && p > 0) return Score(2, p)
        if (t.length >= 4 && w.length >= 3) {
            for (k in -1..1) {
                val l = t.length + k
                if (l >= 3 && l <= w.length && lev(t, w.substring(0, l)) <= 1) return Score(1, 0)
            }
        }
        return null
    }

    private class Best(val s: Int, val start: Int, val len: Int, val name: Boolean)

    /** group = nombre del grupo para filtrar (vacío = todos). */
    fun search(channels: List<Channel>, query: String, group: String = "", limit: Int = 200): Result {
        val tokens = Text.norm(query).trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val found = ArrayList<Hit>()
        for (ch in channels) {
            if (group.isNotEmpty() && ch.group != group) continue
            if (tokens.isEmpty()) { found.add(Hit(ch, 0, emptyList())); continue }
            var score = 0
            val ranges = ArrayList<IntRange>()
            var ok = true
            for (t in tokens) {
                var best: Best? = null
                for (w in ch.words) {
                    val sc = wordScore(t, w.w) ?: continue
                    if (best == null || sc.s > best.s) best = Best(sc.s, w.start + sc.off, minOf(t.length, w.w.length - sc.off), true)
                }
                if (best == null || best.s < 3) {
                    for (w in ch.groupWords) {
                        val sc = wordScore(t, w.w) ?: continue
                        if (best == null || sc.s > best.s) best = Best(sc.s, 0, 0, false)
                    }
                    if (t.all { it.isDigit() } && ch.num.startsWith(t) && (best == null || best.s < 3)) best = Best(3, 0, 0, false)
                }
                if (best == null) { ok = false; break }
                score += best.s
                if (best.name) ranges.add(best.start until best.start + best.len)
            }
            if (ok) found.add(Hit(ch, score, ranges))
        }
        found.sortWith(compareByDescending<Hit> { it.score }.thenBy { it.ch.num.toIntOrNull() ?: 0 })
        return Result(if (found.size > limit) found.subList(0, limit) else found, found.size)
    }
}

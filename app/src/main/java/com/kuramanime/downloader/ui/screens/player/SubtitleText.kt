package com.kuramanime.downloader.ui.screens.player

/**
 * Parser subtitle teks ringan untuk lapisan subtitle milik pemutar.
 *
 * Media3 bisa merender subtitle dari berkas, tetapi tidak punya kontrol delay.
 * Dengan membaca SRT/VTT/ASS menjadi cue biasa, tombol sinkronisasi bisa
 * menggeser waktu teks tanpa memuat ulang berkas atau membangun ulang pemutar.
 */
internal data class SubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String
)

internal fun parseSubtitleContent(fileName: String, content: String): List<SubtitleCue> {
    if (content.isBlank()) return emptyList()
    val extension = fileName.substringAfterLast('.', "").lowercase()
    return when (extension) {
        "srt", "vtt", "webvtt" -> parseSrtOrVtt(content)
        "ssa", "ass" -> parseSsa(content)
        // Sebagian penyedia menghapus ekstensi dari nama dokumen, jadi isi
        // berkas ikut dikenali sebagai cadangan.
        else -> when {
            content.contains("-->") -> parseSrtOrVtt(content)
            content.lineSequence().any {
                it.startsWith("Dialogue:", ignoreCase = true)
            } -> parseSsa(content)
            else -> emptyList()
        }
    }
}

/** Cue yang terlihat pada [positionMs] setelah [offsetMs] diterapkan. */
internal fun activeSubtitleCue(
    cues: List<SubtitleCue>,
    positionMs: Long,
    offsetMs: Long
): SubtitleCue? {
    if (cues.isEmpty()) return null
    val target = positionMs + offsetMs
    // Cue yang tumpang tindih lazim di berkas asli; cue yang paling akhir mulai
    // dipakai supaya teks tidak berkedip.
    var match: SubtitleCue? = null
    for (cue in cues) {
        if (cue.startMs > target) break
        if (target in cue.startMs..cue.endMs) match = cue
    }
    return match
}

private val SrtTime = Regex("""(\d{1,3}):(\d{2}):(\d{2})[.,](\d{1,3})""")
private val VttShortTime = Regex("""(\d{1,2}):(\d{2})[.,](\d{1,3})""")
private val HtmlTag = Regex("<[^>]*>")
private val SsaTag = Regex("""\{[^}]*\}""")

private fun parseSrtOrVtt(content: String): List<SubtitleCue> {
    val normalized = content
        .removePrefix("\uFEFF")
        .replace("\r\n", "\n")
        .replace('\r', '\n')
    val blocks = normalized.split(Regex("""\n[ \t]*\n"""))
    val cues = mutableListOf<SubtitleCue>()
    for (block in blocks) {
        val lines = block.lines()
        val timeIndex = lines.indexOfFirst { it.contains("-->") }
        if (timeIndex < 0) continue
        val times = lines[timeIndex].split("-->")
        if (times.size != 2) continue
        val start = parseTime(times[0].trim())
        // WebVTT boleh menambahkan pengaturan cue setelah waktu selesai.
        val end = parseTime(times[1].trim().substringBefore(' '))
        if (start == null || end == null || end <= start) continue
        val text = lines.drop(timeIndex + 1)
            .joinToString("\n")
            .replace(HtmlTag, "")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .trim()
        if (text.isNotEmpty()) cues += SubtitleCue(start, end, text)
    }
    return cues.sortedBy { it.startMs }
}

private fun parseTime(raw: String): Long? {
    SrtTime.find(raw)?.let { match ->
        val (hours, minutes, seconds, fraction) = match.destructured
        return toMs(hours, minutes, seconds, fraction)
    }
    VttShortTime.find(raw)?.let { match ->
        val (minutes, seconds, fraction) = match.destructured
        return toMs("0", minutes, seconds, fraction)
    }
    return null
}

private fun toMs(hours: String, minutes: String, seconds: String, fraction: String): Long {
    val millis = fraction.padEnd(3, '0').take(3).toLong()
    return hours.toLong() * 3_600_000 +
        minutes.toLong() * 60_000 +
        seconds.toLong() * 1_000 +
        millis
}

private fun parseSsa(content: String): List<SubtitleCue> {
    val cues = mutableListOf<SubtitleCue>()
    content.lineSequence()
        .filter { it.startsWith("Dialogue:", ignoreCase = true) }
        .forEach { line ->
            // Dialogue: layer,start,end,style,name,marginL,marginR,marginV,effect,text
            val parts = line.substringAfter(':').split(',', limit = 10)
            if (parts.size < 10) return@forEach
            val start = parseSsaTime(parts[1].trim()) ?: return@forEach
            val end = parseSsaTime(parts[2].trim()) ?: return@forEach
            if (end <= start) return@forEach
            val text = parts[9]
                .replace(SsaTag, "")
                .replace("\\N", "\n")
                .replace("\\n", "\n")
                .trim()
            if (text.isNotEmpty()) cues += SubtitleCue(start, end, text)
        }
    return cues.sortedBy { it.startMs }
}

private fun parseSsaTime(raw: String): Long? {
    val match = Regex("""(\d{1,2}):(\d{2}):(\d{2})[.,](\d{1,3})""").find(raw) ?: return null
    val (hours, minutes, seconds, fraction) = match.destructured
    return toMs(hours, minutes, seconds, fraction)
}

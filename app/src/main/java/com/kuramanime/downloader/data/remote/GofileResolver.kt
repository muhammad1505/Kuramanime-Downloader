package com.kuramanime.downloader.data.remote

import com.kuramanime.downloader.data.log.FileLogger
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/**
 * Resolver Gofile: halaman folder -> akun tamu -> API contents -> tautan CDN.
 *
 * API Gofile menolak permintaan tanpa header `X-Website-Token`, yaitu SHA-256
 * dari user-agent, bahasa, token akun, slot waktu 4 jam, dan salt milik situs.
 * Salt diambil dari `https://gofile.io/js/wt.obf.js` dan disimpan sebagai
 * cadangan bila skrip tidak bisa dibaca. Tautan akhir hanya bisa diambil dengan
 * cookie `accountToken` akun tamu, jadi cookie itu ikut dikembalikan.
 *
 * Alur ini mengikuti `GofileResolver` pada proyek SamehadakuDL.
 */
internal class GofileResolver(
    private val client: OkHttpClient,
    private val logger: FileLogger
) {
    private val tokenLock = Any()

    @Volatile
    private var guestToken: String? = null

    @Volatile
    private var workingSalt: String? = null

    @Volatile
    private var discoveredSalts: List<String> = emptyList()

    @Volatile
    private var discoveredSaltsAt = 0L

    fun resolve(url: String): ResolvedMedia {
        val contentId = contentIdOf(url) ?: throw SiteException("Tautan Gofile tidak dikenali.")

        var token = obtainGuestToken()
            ?: throw SiteException(
                "Tidak bisa membuat sesi tamu Gofile (limit atau jaringan). Coba lagi nanti."
            )

        val bundled = (listOfNotNull(workingSalt) + KNOWN_SALTS).distinct()
        var attempt: Attempt = trySalts(contentId, token, bundled)

        if (attempt is Attempt.BadToken) {
            val fresh = discoverSalts(force = false).filter { it !in bundled }
            if (fresh.isNotEmpty()) {
                logger.info(TAG, "Mencoba ${fresh.size} salt Gofile hasil ekstraksi skrip")
                attempt = trySalts(contentId, token, fresh)
            }
        }

        if (attempt is Attempt.BadToken) {
            token = obtainGuestToken(forceRefresh = true) ?: token
            attempt = trySalts(contentId, token, (bundled + discoveredSalts).distinct())
        }

        if (attempt is Attempt.BadToken) {
            val previous = discoveredSalts
            val forced = discoverSalts(force = true).filter { it !in previous }
            if (forced.isNotEmpty()) {
                attempt = trySalts(contentId, token, forced)
            }
        }

        return when (val result = attempt) {
            is Attempt.Ok -> {
                workingSalt = result.salt
                ResolvedMedia(
                    url = result.link,
                    headers = mapOf("Cookie" to "accountToken=$token")
                )
            }
            is Attempt.Permanent -> throw SiteException(result.reason)
            is Attempt.Retryable -> throw SiteException(result.reason)
            Attempt.BadToken -> throw SiteException(
                "Token keamanan Gofile berubah; coba lagi nanti."
            )
        }
    }

    private fun trySalts(contentId: String, token: String, salts: List<String>): Attempt {
        var badToken = false
        var retryable: Attempt.Retryable? = null
        for (salt in salts.distinct()) {
            when (val attempt = fetchContent(contentId, token, salt)) {
                is Attempt.Ok -> return attempt
                is Attempt.Permanent -> return attempt
                is Attempt.Retryable -> retryable = attempt
                Attempt.BadToken -> badToken = true
            }
        }
        return retryable ?: if (badToken) {
            Attempt.BadToken
        } else {
            Attempt.Retryable("Gofile tidak memberikan jawaban yang bisa dipakai.")
        }
    }

    private fun fetchContent(contentId: String, token: String, salt: String): Attempt {
        val request = Request.Builder()
            .url("$CONTENTS_URL/$contentId?page=1&pageSize=100&sortField=name&sortDirection=1")
            .header("User-Agent", SITE_USER_AGENT)
            .header("Authorization", "Bearer $token")
            .header("X-Website-Token", websiteToken(token, salt))
            .header("X-BL", LANGUAGE)
            .header("Accept", "application/json")
            .build()

        val response = try {
            client.newCall(request).execute()
        } catch (error: Exception) {
            return Attempt.Retryable(
                "Gagal menghubungi Gofile: ${error.message ?: "kesalahan jaringan"}"
            )
        }

        response.use {
            val code = response.code
            val body = try {
                response.body?.string().orEmpty()
            } catch (error: Exception) {
                return Attempt.Retryable(
                    "Gagal membaca jawaban Gofile: ${error.message ?: "kesalahan jaringan"}"
                )
            }

            if (code == 401 || code == 403) return Attempt.BadToken
            if (code == 404 || code == 410 || code == 451) {
                return Attempt.Permanent("Berkas sudah dihapus dari Gofile.")
            }
            if (code == 429) return Attempt.Retryable("Terkena limit Gofile, coba lagi nanti.")
            if (!response.isSuccessful) {
                return Attempt.Retryable("Gofile mengembalikan HTTP $code.")
            }

            val json = try {
                JSONObject(body)
            } catch (_: Exception) {
                return Attempt.Retryable("Jawaban Gofile tidak dapat dibaca.")
            }

            when (json.optString("status")) {
                "ok" -> Unit
                "error-notFound" -> return Attempt.Permanent("Berkas sudah dihapus dari Gofile.")
                "error-notPremium" -> return Attempt.BadToken
                "error-rateLimit", "error-tooManyRequests" ->
                    return Attempt.Retryable("Terkena limit Gofile, coba lagi nanti.")
                else -> {
                    val status = json.optString("status").ifBlank { "tidak dikenal" }
                    return Attempt.Retryable("Gofile: $status.")
                }
            }

            val data = json.optJSONObject("data")
                ?: return Attempt.Retryable("Data Gofile kosong.")
            if (data.has("canAccess") && !data.optBoolean("canAccess", true)) {
                return Attempt.Permanent("Berkas Gofile tidak bisa diakses (privat/dihapus).")
            }

            val file = findLargestFile(data)
                ?: return Attempt.Retryable("Berkas di dalam tautan Gofile tidak ditemukan.")

            return Attempt.Ok(link = file.link, salt = salt)
        }
    }

    /** Ambil berkas terbesar di dalam folder; folder bisa berisi subfolder. */
    private fun findLargestFile(node: JSONObject): GofileFile? {
        val link = node.optString("link")
        if (node.optString("type").equals("file", ignoreCase = true) && link.startsWith("http")) {
            return GofileFile(
                link = link,
                size = node.optString("size").toLongOrNull() ?: node.optLong("size", 0L)
            )
        }

        val children = node.optJSONObject("children") ?: return null
        var best: GofileFile? = null
        for (key in children.keys()) {
            val child = children.optJSONObject(key) ?: continue
            if (child.has("canAccess") && !child.optBoolean("canAccess", true)) continue
            val file = findLargestFile(child) ?: continue
            if (best == null || file.size > best.size) best = file
        }
        return best
    }

    private fun obtainGuestToken(forceRefresh: Boolean = false): String? =
        synchronized(tokenLock) {
            if (!forceRefresh) {
                guestToken?.let { return it }
            }

            val request = Request.Builder()
                .url(ACCOUNTS_URL)
                .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                .header("User-Agent", SITE_USER_AGENT)
                .header("Accept", "application/json")
                .build()

            try {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return null
                    val json = try {
                        JSONObject(response.body?.string().orEmpty())
                    } catch (_: Exception) {
                        return null
                    }
                    if (json.optString("status") != "ok") return null
                    val token = json.optJSONObject("data")?.optString("token").orEmpty()
                    if (token.isBlank()) return null
                    guestToken = token
                    return token
                }
            } catch (_: Exception) {
                return null
            }
        }

    private fun discoverSalts(force: Boolean): List<String> {
        val now = System.currentTimeMillis()
        if (!force && discoveredSalts.isNotEmpty() && now - discoveredSaltsAt < SALT_CACHE_MS) {
            return discoveredSalts
        }

        val request = Request.Builder()
            .url(WT_SCRIPT_URL)
            .header("User-Agent", SITE_USER_AGENT)
            .build()
        val source = try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return discoveredSalts
                response.body?.string().orEmpty()
            }
        } catch (_: Exception) {
            return discoveredSalts
        }

        val extracted = GofileSaltExtractor.extract(source)
        if (extracted.isEmpty()) {
            logger.warn(TAG, "Salt Gofile tidak bisa diekstraksi dari skrip situs")
            return discoveredSalts
        }
        logger.info(TAG, "Salt Gofile ditemukan: ${extracted.size} kandidat")
        discoveredSalts = extracted
        discoveredSaltsAt = now
        return extracted
    }

    private fun websiteToken(accountToken: String, salt: String): String {
        val slot = System.currentTimeMillis() / 1000L / SLOT_SECONDS
        val raw = "$SITE_USER_AGENT::$LANGUAGE::$accountToken::$slot::$salt"
        return MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> "%02x".format(byte) }
    }

    private fun contentIdOf(url: String): String? {
        val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return null
        return PATH_ID.find(uri.path.orEmpty())?.groupValues?.get(1)
            ?: uri.query.orEmpty().split('&')
                .firstOrNull { it.startsWith("c=") }
                ?.substringAfter("c=")
                ?.takeIf { it.isNotBlank() }
    }

    private data class GofileFile(val link: String, val size: Long)

    private sealed interface Attempt {
        data class Ok(val link: String, val salt: String) : Attempt
        data class Permanent(val reason: String) : Attempt
        data class Retryable(val reason: String) : Attempt
        data object BadToken : Attempt
    }

    private companion object {
        const val TAG = "Resolver"
        const val LANGUAGE = "en-US"
        const val SLOT_SECONDS = 4 * 60 * 60L
        const val SALT_CACHE_MS = 6 * 60 * 60 * 1000L
        const val ACCOUNTS_URL = "https://api.gofile.io/accounts"
        const val CONTENTS_URL = "https://api.gofile.io/contents"
        const val WT_SCRIPT_URL = "https://gofile.io/js/wt.obf.js"

        val JSON_MEDIA_TYPE = "application/json".toMediaType()
        val PATH_ID = Regex("""gofile\.io/d/([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)

        /** Cadangan bila skrip salt tidak terbaca; salt pertama ikut berotasi. */
        val KNOWN_SALTS = listOf("12af056dacea0b", "gf2026x")
    }
}

/**
 * Salt website token tersembunyi di dalam string array ter-obfuscate. Skrip
 * mencoba beberapa kunci dan hanya menyimpan hasil yang berbentuk salt hex,
 * supaya perubahan kecil pada skrip tidak membuat aplikasi salah menebak.
 */
private object GofileSaltExtractor {

    private const val ALPHABET = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789+/="

    private val DECODER_CALL = Regex("""\(\s*0x[0-9a-fA-F]+\s*,\s*'((?:\\x[0-9a-fA-F]{2})+)'\s*\)""")
    private val ESCAPED_LITERAL = Regex("""'((?:\\x[0-9a-fA-F]{2})+)'""")
    private val JS_HEX_ESCAPE = Regex("""\\x([0-9a-fA-F]{2})""")
    private val SALT_PATTERN = Regex("""^[0-9a-fA-F]{12,32}$""")

    fun extract(source: String): List<String> {
        val keys = DECODER_CALL.findAll(source)
            .map { unescapeJs(it.groupValues[1]) }
            .filter { it.isNotEmpty() }
            .distinct()
            .toList()
        if (keys.isEmpty()) return emptyList()

        val entries = ESCAPED_LITERAL.findAll(source)
            .map { unescapeJs(it.groupValues[1]) }
            .filter { value -> value.length >= 6 && value.all { it in ALPHABET } }
            .distinct()
            .toList()
        if (entries.isEmpty()) return emptyList()

        val salts = linkedSetOf<String>()
        for (key in keys) {
            for (entry in entries) {
                val decoded = decode(entry, key) ?: continue
                if (SALT_PATTERN.matches(decoded)) salts += decoded
            }
        }
        return salts.toList()
    }

    private fun unescapeJs(value: String): String =
        JS_HEX_ESCAPE.replace(value) { match ->
            match.groupValues[1].toInt(16).toChar().toString()
        }

    private fun decode(encoded: String, key: String): String? {
        val bytes = customBase64Decode(encoded) ?: return null
        return rc4(bytes.toString(Charsets.UTF_8), key)
    }

    private fun customBase64Decode(encoded: String): ByteArray? {
        val output = ByteArrayOutputStream(encoded.length)
        var bits = 0
        var bitCount = 0
        for (char in encoded) {
            val value = ALPHABET.indexOf(char)
            if (value < 0) continue
            bits = (bits shl 6) or value
            bitCount += 6
            if (bitCount >= 8) {
                bitCount -= 8
                output.write((bits shr bitCount) and 0xFF)
            }
        }
        return output.toByteArray()
    }

    private fun rc4(value: String, key: String): String {
        if (key.isEmpty()) return value
        val state = IntArray(256) { it }
        var j = 0
        for (i in 0 until 256) {
            j = (j + state[i] + key[i % key.length].code) and 0xFF
            val tmp = state[i]
            state[i] = state[j]
            state[j] = tmp
        }

        var i = 0
        j = 0
        val result = StringBuilder(value.length)
        for (char in value) {
            i = (i + 1) and 0xFF
            j = (j + state[i]) and 0xFF
            val tmp = state[i]
            state[i] = state[j]
            state[j] = tmp
            val keyByte = state[(state[i] + state[j]) and 0xFF]
            result.append((char.code xor keyByte).toChar())
        }
        return result.toString()
    }
}

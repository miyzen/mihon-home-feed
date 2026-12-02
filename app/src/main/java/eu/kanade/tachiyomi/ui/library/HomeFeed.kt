package eu.kanade.tachiyomi.ui.library

import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.await
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.domain.manga.model.toSManga
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.presentation.components.AppBarTitle
import eu.kanade.presentation.components.SearchToolbar
import eu.kanade.presentation.util.rememberResourceBitmapPainter
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import java.util.Calendar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout
import mihon.domain.manga.model.toDomainManga
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Bookmark
import mihon.icons.materialsymbols.rounded.FilterList
import mihon.icons.materialsymbols.rounded.TravelExplore
import org.json.JSONArray
import org.json.JSONObject
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.util.collectAsState
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

// ---------------------------------------------------------------------------
// Teks sesuai bahasa
// ---------------------------------------------------------------------------

/** Pilih teks sesuai bahasa aplikasi: Indonesia atau Inggris. */
@Composable
fun homeText(id: String, en: String): String {
    val language = LocalConfiguration.current.locales[0].language
    return if (language == "in" || language == "id") id else en
}

// ---------------------------------------------------------------------------
// Model data
// ---------------------------------------------------------------------------

/** Asal komik. */
enum class ComicRegion(val label: String) {
    KOREA("Manhwa (Korea)"),
    JAPAN("Manga (Jepang)"),
    CHINA("Manhua (China)"),
    INDONESIA("Komik Indonesia"),
}

data class HomeFilters(
    val region: ComicRegion? = null,
    val lang: String? = null,
    val genres: Set<String> = emptySet(),
) {
    val needsDetails: Boolean get() = region != null || genres.isNotEmpty()
    val activeCount: Int get() = (if (region != null) 1 else 0) + (if (lang != null) 1 else 0) + genres.size
}

/** Info tambahan satu komik di satu sumber. Disimpan di cache supaya cepat saat dibuka lagi. */
/** Penyaring Pustaka: kategori, genre, dan hanya yang belum dibaca. */
data class LibraryFilters(
    val category: Long? = null,
    val genres: Set<String> = emptySet(),
    val unreadOnly: Boolean = false,
) {
    val activeCount: Int get() = (if (category != null) 1 else 0) + genres.size + (if (unreadOnly) 1 else 0)
}

data class ComicDetail(
    val genres: List<String>,
    val region: ComicRegion?,
    val chapterLabel: String?,
    val chapterNumber: Float,
    val uploadedAt: Long,
    val fetchedAt: Long,
    /** 0 = chapter belum pernah diambil */
    val chapterAt: Long,
    /** Judul alternatif (termasuk judul asli Korea/Jepang/China) untuk menggabungkan komik yang sama. */
    val aliases: List<String> = emptyList(),
)

private const val CHAPTER_TTL = 3L * 60 * 60 * 1000 // chapter dianggap basi setelah 3 jam
private const val LATEST_TTL = 10L * 60 * 1000 // mode "Terbaru": basi setelah 10 menit
private const val MAX_CACHE = 1500
private const val DETAIL_CONCURRENCY = 8
private const val SOURCE_TIMEOUT_MS = 20_000L // sumber yang menggantung tidak menahan yang lain

private val NonAlphanumeric = Regex("[^\\p{L}\\p{N}]+")
private val Dashes = Regex("[-_]+")
private val Spaces = Regex("\\s+")

private fun normalizeTitle(title: String): String {
    val key = title.lowercase().replace(NonAlphanumeric, "")
    return key.ifEmpty { title.lowercase() }
}

// Tag jenis komik: dipakai untuk menentukan asal, bukan ditampilkan sebagai genre
private val TypeTags = setOf(
    "manhwa", "manhua", "manga", "webtoon", "donghua", "komik", "comic", "comics",
    "korea", "korean", "china", "chinese", "tiongkok", "japan", "japanese", "jepang",
    "komik indonesia", "komik lokal", "lokal", "local", "komik indo",
)

private fun detectRegion(tags: List<String>): ComicRegion? {
    val t = tags.map { it.trim().lowercase() }
    fun has(vararg keys: String) = t.any { it in keys }
    return when {
        has("manhwa", "korea", "korean") -> ComicRegion.KOREA
        has("manhua", "china", "chinese", "tiongkok", "donghua") -> ComicRegion.CHINA
        has("komik indonesia", "komik lokal", "lokal", "local", "komik indo") -> ComicRegion.INDONESIA
        has("manga", "jepang", "japan", "japanese") -> ComicRegion.JAPAN
        else -> null
    }
}

private fun cleanGenres(tags: List<String>): List<String> = tags
    .filterNot { it.trim().lowercase() in TypeTags }
    .map(::canonicalGenre)
    .filter { it.isNotBlank() }
    .distinct()

// Samakan nama genre antar sumber (Inggris/Indonesia) jadi satu nama
private val GenreAliases: Map<String, String> = buildMap {
    fun alias(canonical: String, vararg names: String) {
        put(canonical.lowercase(), canonical)
        names.forEach { put(it, canonical) }
    }
    alias("Aksi", "action")
    alias("Petualangan", "adventure")
    alias("Komedi", "comedy", "humor")
    alias("Drama")
    alias("Fantasi", "fantasy")
    alias("Horor", "horror")
    alias("Romantis", "romance", "romansa")
    alias("Slice of Life", "kehidupan sehari hari", "slice life")
    alias("Fiksi Ilmiah", "sci fi", "scifi", "science fiction")
    alias("Misteri", "mystery")
    alias("Psikologis", "psychological")
    alias("Seni Bela Diri", "martial arts", "bela diri")
    alias("Kehidupan Sekolah", "school life", "school", "sekolah")
    alias("Olahraga", "sports", "sport")
    alias("Sejarah", "historical", "history")
    alias("Tragedi", "tragedy")
    alias("Supernatural")
    alias("Thriller")
    alias("Isekai")
    alias("Harem")
    alias("Ecchi")
    alias("Gender Bender")
    alias("Josei")
    alias("Seinen")
    alias("Shounen", "shonen")
    alias("Shoujo", "shojo")
    alias("Mecha")
    alias("Musik", "music")
    alias("Militer", "military")
    alias("Kriminal", "crime")
    alias("Dewasa", "mature", "adult")
    alias("Game", "games")
    alias("Memasak", "cooking", "kuliner")
    alias("Reinkarnasi", "reincarnation")
    alias("Medis", "medical")
    alias("Sihir", "magic")
    alias("Survival")
    alias("Superhero", "super hero", "pahlawan super")
    alias("Parodi", "parody")
    alias("Boys Love", "boys' love", "boys love", "bl", "yaoi", "shounen ai")
    alias("Girls Love", "girls' love", "girls love", "gl", "yuri", "shoujo ai")
    alias("Full Color", "full colour", "berwarna")
    alias("Villainess", "tokoh antagonis wanita")
    alias("Balas Dendam", "revenge")
    alias("Regresi", "regression")
    alias("Perjalanan Waktu", "time travel")
    alias("Dunia Lain", "another world", "otherworld")
    alias("Monster", "monsters")
    alias("Iblis", "demons", "demon")
    alias("Vampir", "vampires", "vampire")
    alias("Zombi", "zombies", "zombie")
    alias("Pasca Apokaliptik", "post apocalyptic", "apocalypse")
    alias("Dunia Virtual", "virtual reality", "vr")
    alias("Sistem", "system")
    alias("Kantoran", "office workers", "office")
    alias("Keluarga", "family")
    alias("Persahabatan", "friendship")
    alias("Kerajaan", "royal", "royalty")
    alias("Dungeon", "dungeons")
    alias("Pembunuh Bayaran", "assassin", "assassins")
    alias("Detektif", "detective")
    alias("Hewan", "animals", "animal")
}

// Daftar dasar supaya daftar genre di filter tidak pernah sedikit
private val BaseGenres: List<String> = GenreAliases.values.toSet().toList()

private fun canonicalGenre(raw: String): String {
    val key = raw.trim().lowercase().replace(Dashes, " ").replace(Spaces, " ")
    return GenreAliases[key]
        ?: key.split(' ').joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }
}

private fun formatChapterNumber(n: Float): String =
    if (n % 1f == 0f) n.toInt().toString() else n.toString()

private fun timeAgo(millis: Long): String? {
    if (millis <= 0L) return null
    val diff = System.currentTimeMillis() - millis
    if (diff < 0L) return null
    val minutes = diff / 60_000L
    return when {
        minutes < 1L -> "baru saja"
        minutes < 60L -> "$minutes mnt"
        minutes < 60L * 24 -> "${minutes / 60} jam"
        minutes < 60L * 24 * 30 -> "${minutes / (60 * 24)} hari"
        minutes < 60L * 24 * 365 -> "${minutes / (60 * 24 * 30)} bln"
        else -> "${minutes / (60 * 24 * 365)} thn"
    }
}

private fun languageName(code: String): String {
    if (code == "all") return "Multi bahasa"
    val name = Locale.forLanguageTag(code).getDisplayLanguage(Locale.forLanguageTag("id"))
    return if (name.isNullOrBlank()) code.uppercase() else name.replaceFirstChar { it.uppercase() }
}

private fun shortLang(code: String): String = code.substringBefore('-').uppercase()

// ---------------------------------------------------------------------------
// Judul alternatif, aksara (Korea/Jepang/China), bahasa judul, dan pencarian
// ---------------------------------------------------------------------------

private enum class TitleScript { LATIN, HANGUL, KANA, HAN }

private fun scriptOf(s: String): TitleScript {
    var han = false
    for (ch in s) {
        val c = ch.code
        when {
            c in 0xAC00..0xD7A3 || c in 0x1100..0x11FF || c in 0x3130..0x318F -> return TitleScript.HANGUL
            c in 0x3040..0x30FF -> return TitleScript.KANA
            c in 0x3400..0x4DBF || c in 0x4E00..0x9FFF -> han = true
        }
    }
    return if (han) TitleScript.HAN else TitleScript.LATIN
}

private val AliasLabel = Regex(
    "(?i)(?:alternative(?:\\s+(?:names?|titles?))?|alternatif|alternate\\s+(?:names?|titles?)|" +
        "alt\\.?\\s*(?:names?|titles?)|other\\s+names?|nama\\s+lain|judul\\s+lain|judul\\s+alternatif|" +
        "nama\\s+alternatif|synonyms?|also\\s+known\\s+as|aka)\\s*[:\\-\\u2013\\uFF1A]\\s*([^\\n]+)",
)
private val AliasSplit = Regex("[;|/,\\u3001\\uFF0C]")
private val HangulRun = Regex("[\\uAC00-\\uD7A3][\\uAC00-\\uD7A3\\u3131-\\u318E\\s0-9!?~:.-]*[\\uAC00-\\uD7A3]")
private val CjkRun = Regex(
    "[\\u3040-\\u30FF\\u3400-\\u4DBF\\u4E00-\\u9FFF][\\u3040-\\u30FF\\u3400-\\u4DBF\\u4E00-\\u9FFF\\s0-9!?~:.-]*" +
        "[\\u3040-\\u30FF\\u3400-\\u4DBF\\u4E00-\\u9FFF]",
)

/** Ambil judul alternatif dari deskripsi sumber ("Alternatif: ...", dan teks Hangul/Kana/Han). */
private fun extractAliases(description: String?): List<String> {
    if (description.isNullOrBlank()) return emptyList()
    val out = LinkedHashSet<String>()
    AliasLabel.findAll(description).forEach { m ->
        m.groupValues[1].split(AliasSplit).forEach { raw ->
            val t = raw.trim().trim('"', '\'', '.', ' ', '(', ')', '[', ']')
            if (t.length in 2..60 && t.any { it.isLetter() }) out += t
        }
    }
    HangulRun.findAll(description).forEach { m -> m.value.trim().takeIf { it.length in 2..60 }?.let { out += it } }
    CjkRun.findAll(description).forEach { m -> m.value.trim().takeIf { it.length in 2..60 }?.let { out += it } }
    return out.take(16)
}

/** Tebakan asal komik dari judul alternatif, dipakai kalau sumber tidak punya tag manhwa/manhua/manga. */
private fun regionFromAliases(aliases: List<String>): ComicRegion? {
    val scripts = aliases.map { scriptOf(it) }
    return when {
        TitleScript.KANA in scripts -> ComicRegion.JAPAN
        TitleScript.HANGUL in scripts -> ComicRegion.KOREA
        TitleScript.HAN in scripts -> ComicRegion.CHINA
        else -> null
    }
}

/**
 * Gabungkan komik yang sama walau judul berbeda: kalau dua komik punya judul alternatif yang sama
 * (terutama judul asli Korea/Jepang/China), keduanya dijadikan satu.
 */
private fun mergeByAliases(
    groups: List<HomeFeedViewModel.Group>,
    details: Map<Long, ComicDetail>,
    external: Map<String, ExternalInfo> = emptyMap(),
): List<HomeFeedViewModel.Group> {
    if (groups.size < 2) return groups
    val parent = IntArray(groups.size) { it }
    fun find(x: Int): Int {
        var r = x
        while (parent[r] != r) {
            parent[r] = parent[parent[r]]
            r = parent[r]
        }
        return r
    }
    fun union(a: Int, b: Int) {
        val ra = find(a)
        val rb = find(b)
        if (ra != rb) parent[maxOf(ra, rb)] = minOf(ra, rb)
    }

    val owner = HashMap<String, Int>()
    groups.forEachIndexed { i, g ->
        val keys = HashSet<String>()
        keys += "t:${g.key}"
        external[normalizeTitle(g.title)]?.titles?.forEach { alias ->
            val norm = normalizeTitle(alias)
            if (scriptOf(alias) == TitleScript.LATIN) {
                if (norm.length >= 6) keys += "t:$norm"
            } else if (norm.length >= 2) {
                keys += "n:$norm"
            }
        }
        g.entries.forEach { e ->
            val own = normalizeTitle(e.manga.title)
            if (scriptOf(e.manga.title) != TitleScript.LATIN && own.length >= 2) keys += "n:$own"
            details[e.manga.id]?.aliases?.forEach { alias ->
                val norm = normalizeTitle(alias)
                if (scriptOf(alias) == TitleScript.LATIN) {
                    if (norm.length >= 6) keys += "t:$norm"
                } else if (norm.length >= 2) {
                    keys += "n:$norm"
                }
            }
        }
        keys.forEach { k ->
            val o = owner[k]
            if (o == null) owner[k] = i else union(i, o)
        }
    }

    val buckets = LinkedHashMap<Int, MutableList<HomeFeedViewModel.Group>>()
    groups.forEachIndexed { i, g -> buckets.getOrPut(find(i)) { mutableListOf() }.add(g) }
    return buckets.values.map { list ->
        if (list.size == 1) {
            list[0]
        } else {
            val first = list[0]
            val entries = list.flatMap { it.entries }
            val cover = entries.firstOrNull { !it.manga.thumbnailUrl.isNullOrBlank() }?.manga ?: first.cover
            HomeFeedViewModel.Group(first.key, first.title, cover, entries)
        }
    }
}

private class TitleCandidate(val text: String, val sourceLang: String?)

/** Pilih judul yang ditampilkan sesuai pengaturan bahasa judul. Kalau tidak ada, pakai judul bawaan. */
private fun pickTitle(
    group: HomeFeedViewModel.Group,
    details: Map<Long, ComicDetail>,
    lang: String,
    extra: List<String> = emptyList(),
): String {
    val cands = ArrayList<TitleCandidate>()
    group.entries.forEach { cands += TitleCandidate(it.manga.title, it.source.lang) }
    group.entries.forEach { e -> details[e.manga.id]?.aliases?.forEach { cands += TitleCandidate(it, null) } }
    extra.forEach { cands += TitleCandidate(it, null) }
    fun latin(predicate: (TitleCandidate) -> Boolean): String? =
        cands.firstOrNull { scriptOf(it.text) == TitleScript.LATIN && predicate(it) }?.text
    val picked = when (lang) {
        "ko" -> cands.firstOrNull { scriptOf(it.text) == TitleScript.HANGUL }?.text
        "ja" -> cands.firstOrNull { scriptOf(it.text) == TitleScript.KANA }?.text
        "zh" -> cands.firstOrNull { scriptOf(it.text) == TitleScript.HAN }?.text
        "en" -> latin { it.sourceLang == "en" } ?: extra.firstOrNull { scriptOf(it) == TitleScript.LATIN } ?: latin { true }
        "id" -> latin { it.sourceLang == "id" } ?: latin { it.sourceLang != "en" } ?: latin { true }
        else -> null
    }
    return picked ?: group.title
}

private val Diacritics = Regex("\\p{M}+")

private fun foldForSearch(s: String): String =
    Normalizer.normalize(s, Normalizer.Form.NFD).replace(Diacritics, "").lowercase()

/**
 * Cocokkan hasil pencarian dengan judul (bukan deskripsi). Null = tidak cocok.
 * Nilai kecil = lebih relevan: 0 diawali kata kunci, 1 ada kata yang diawali kata kunci, 2 mengandung.
 * Kata kunci sangat pendek (kurang dari 3 huruf) hanya cocok di awal kata, supaya "le" tidak memunculkan "Castle".
 */
private fun searchScore(view: GroupView, query: String): Int? {
    val q = foldForSearch(query).trim()
    if (q.isEmpty()) return 0
    val tokens = q.split(Spaces).filter { it.isNotEmpty() }
    val titles = ArrayList<String>(view.searchTitles)
    if (scriptOf(query) != TitleScript.LATIN) titles += view.nativeTitles
    val prefixOnly = q.length < 3

    var best: Int? = null
    for (raw in titles) {
        val t = foldForSearch(raw)
        val words = t.split(NonAlphanumeric).filter { it.isNotEmpty() }
        val ok = tokens.all { token ->
            if (prefixOnly) words.any { it.startsWith(token) } else t.contains(token)
        }
        if (!ok) continue
        val score = when {
            t.startsWith(q) -> 0
            words.any { it.startsWith(tokens[0]) } -> 1
            else -> 2
        }
        if (best == null || score < best) best = score
    }
    return best
}

// ---------------------------------------------------------------------------
// Cache info komik (disimpan di preferensi, supaya filter cepat di pembukaan berikutnya)
// ---------------------------------------------------------------------------

private fun encodeCache(map: Map<Long, ComicDetail>): String {
    val root = JSONObject()
    map.entries.sortedByDescending { it.value.fetchedAt }.take(MAX_CACHE).forEach { (id, d) ->
        root.put(
            id.toString(),
            JSONArray().apply {
                put(d.genres.joinToString("\u001f"))
                put(d.region?.ordinal ?: -1)
                put(d.chapterLabel ?: "")
                put(d.chapterNumber.toDouble())
                put(d.uploadedAt)
                put(d.fetchedAt)
                put(d.chapterAt)
                put(d.aliases.joinToString("\u001f"))
            },
        )
    }
    return root.toString()
}

private fun decodeCache(json: String): Map<Long, ComicDetail> {
    if (json.isBlank()) return emptyMap()
    return try {
        val root = JSONObject(json)
        val out = HashMap<Long, ComicDetail>()
        root.keys().forEach { key ->
            val a = root.getJSONArray(key)
            out[key.toLong()] = ComicDetail(
                genres = a.getString(0).split('\u001f').filter { it.isNotEmpty() },
                region = ComicRegion.entries.getOrNull(a.getInt(1)),
                chapterLabel = a.getString(2).ifEmpty { null },
                chapterNumber = a.getDouble(3).toFloat(),
                uploadedAt = a.getLong(4),
                fetchedAt = a.getLong(5),
                chapterAt = a.getLong(6),
                aliases = if (a.length() > 7) a.getString(7).split('\u001f').filter { it.isNotEmpty() } else emptyList(),
            )
        }
        out
    } catch (e: Exception) {
        emptyMap()
    }
}

// ---------------------------------------------------------------------------
// Info dan sampul dari situs info (AniList, Kitsu, MyAnimeList).
// Kalau komiknya tidak ketemu di situ, tetap memakai data dari sumbernya.
// ---------------------------------------------------------------------------

data class ExternalInfo(
    val provider: String,
    val coverUrl: String?,
    val genres: List<String>,
    val region: ComicRegion?,
    /** Semua judul dan sinonim: Inggris, romaji, asli (Hangul/Kana/Han), lalu lainnya. */
    val titles: List<String>,
    /** Skor 0-10, null kalau tidak ada. */
    val score: Float?,
    val fetchedAt: Long,
)

private const val EXTERNAL_TTL = 30L * 24 * 60 * 60 * 1000 // hasil ketemu: simpan 30 hari
private const val EXTERNAL_MISS_TTL = 3L * 24 * 60 * 60 * 1000 // tidak ketemu: coba lagi setelah 3 hari
private const val MAX_EXTERNAL = 1500

private fun regionFromCountry(code: String?): ComicRegion? = when (code?.uppercase()) {
    "KR" -> ComicRegion.KOREA
    "JP" -> ComicRegion.JAPAN
    "CN", "TW", "HK" -> ComicRegion.CHINA
    "ID" -> ComicRegion.INDONESIA
    else -> null
}

private fun regionFromType(type: String?): ComicRegion? {
    val t = type?.lowercase().orEmpty()
    return when {
        "novel" in t -> null
        "manhwa" in t -> ComicRegion.KOREA
        "manhua" in t -> ComicRegion.CHINA
        "manga" in t || "one-shot" in t || "oneshot" in t || "doujin" in t -> ComicRegion.JAPAN
        else -> null
    }
}

private fun JSONObject.str(key: String): String? =
    if (isNull(key)) null else optString(key).trim().takeIf { it.isNotEmpty() }

private fun JSONArray?.strings(): List<String> {
    if (this == null) return emptyList()
    val out = ArrayList<String>(length())
    for (i in 0 until length()) {
        if (!isNull(i)) optString(i).trim().takeIf { it.isNotEmpty() }?.let { out += it }
    }
    return out
}

/** Atur jeda antar permintaan supaya tidak kena batas laju (rate limit) situs info. */
private class Throttle(private val gapMs: Long) {
    private val mutex = Mutex()
    private var last = 0L

    @Volatile
    var blockedUntil = 0L

    suspend fun <T> run(block: suspend () -> T): T = mutex.withLock {
        val wait = last + gapMs - System.currentTimeMillis()
        if (wait > 0) delay(wait)
        try {
            block()
        } finally {
            last = System.currentTimeMillis()
        }
    }
}

private object ExternalLookup {

    private val jsonType = "application/json".toMediaType()
    private val anilist = Throttle(700)
    private val kitsu = Throttle(400)
    private val jikan = Throttle(1000)

    /**
     * Cari komik di AniList, lalu Kitsu, lalu MyAnimeList (Jikan). Hasil dipakai hanya kalau salah satu
     * judulnya sama persis (setelah huruf besar/kecil dan tanda baca diabaikan) dengan judul yang kita punya.
     */
    suspend fun find(client: OkHttpClient, queries: List<String>, allTitles: List<String>): ExternalInfo? {
        val terms = queries.map { it.trim() }.filter { it.length >= 2 }.distinct().take(2)
        if (terms.isEmpty()) return null
        val wanted = allTitles.map { normalizeTitle(it) }.filter { it.length >= 2 }.toSet()
        if (wanted.isEmpty()) return null

        for (q in terms) attempt { fromAniList(client, q, wanted) }?.let { return it }
        for (q in terms) attempt { fromKitsu(client, q, wanted) }?.let { return it }
        for (q in terms) attempt { fromJikan(client, q, wanted) }?.let { return it }
        return null
    }

    private suspend fun attempt(block: suspend () -> ExternalInfo?): ExternalInfo? = try {
        withTimeout(10_000) { block() }
    } catch (e: TimeoutCancellationException) {
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private fun matches(titles: List<String>, wanted: Set<String>): Boolean =
        titles.any { normalizeTitle(it) in wanted }

    private suspend fun fromAniList(client: OkHttpClient, term: String, wanted: Set<String>): ExternalInfo? {
        if (System.currentTimeMillis() < anilist.blockedUntil) return null
        val query = "query (\$search: String) { Page(page: 1, perPage: 6) { " +
            "media(search: \$search, type: MANGA, sort: SEARCH_MATCH) { " +
            "title { romaji english native } synonyms coverImage { extraLarge large } " +
            "genres countryOfOrigin averageScore } } }"
        val payload = JSONObject()
            .put("query", query)
            .put("variables", JSONObject().put("search", term))
            .toString()
        val request = Request.Builder()
            .url("https://graphql.anilist.co")
            .header("Accept", "application/json")
            .post(payload.toRequestBody(jsonType))
            .build()
        val text = anilist.run {
            client.newCall(request).await().use { response ->
                when {
                    response.code == 429 -> {
                        val wait = response.header("Retry-After")?.toLongOrNull() ?: 60L
                        anilist.blockedUntil = System.currentTimeMillis() + wait * 1000
                        null
                    }
                    !response.isSuccessful -> null
                    else -> response.body.string()
                }
            }
        } ?: return null

        val media = JSONObject(text).optJSONObject("data")?.optJSONObject("Page")?.optJSONArray("media")
            ?: return null
        for (i in 0 until media.length()) {
            val m = media.getJSONObject(i)
            val title = m.optJSONObject("title")
            val titles = ArrayList<String>()
            listOf("english", "romaji", "native").forEach { k -> title?.str(k)?.let { titles += it } }
            titles += m.optJSONArray("synonyms").strings()
            if (!matches(titles, wanted)) continue
            val cover = m.optJSONObject("coverImage")?.let { it.str("extraLarge") ?: it.str("large") }
            val score = m.optInt("averageScore", 0).takeIf { it > 0 }?.let { it / 10f }
            return ExternalInfo(
                provider = "AniList",
                coverUrl = cover,
                genres = cleanGenres(m.optJSONArray("genres").strings()),
                region = regionFromCountry(m.str("countryOfOrigin")),
                titles = titles.distinct().take(12),
                score = score,
                fetchedAt = System.currentTimeMillis(),
            )
        }
        return null
    }

    private suspend fun fromKitsu(client: OkHttpClient, term: String, wanted: Set<String>): ExternalInfo? {
        val url = "https://kitsu.io/api/edge/manga".toHttpUrl().newBuilder()
            .addQueryParameter("filter[text]", term)
            .addQueryParameter("page[limit]", "6")
            .addQueryParameter("include", "genres")
            .build()
        val request = Request.Builder().url(url).header("Accept", "application/vnd.api+json").build()
        val text = kitsu.run {
            client.newCall(request).await().use { if (it.isSuccessful) it.body.string() else null }
        } ?: return null

        val root = JSONObject(text)
        val data = root.optJSONArray("data") ?: return null
        val genreNames = HashMap<String, String>()
        val included = root.optJSONArray("included")
        if (included != null) {
            for (i in 0 until included.length()) {
                val o = included.getJSONObject(i)
                if (o.optString("type") == "genres") {
                    o.optJSONObject("attributes")?.str("name")?.let { genreNames[o.optString("id")] = it }
                }
            }
        }
        for (i in 0 until data.length()) {
            val d = data.getJSONObject(i)
            val a = d.optJSONObject("attributes") ?: continue
            val titles = ArrayList<String>()
            a.str("canonicalTitle")?.let { titles += it }
            a.optJSONObject("titles")?.let { t -> t.keys().forEach { k -> t.str(k)?.let { v -> titles += v } } }
            titles += a.optJSONArray("abbreviatedTitles").strings()
            if (!matches(titles, wanted)) continue
            val poster = a.optJSONObject("posterImage")
            val genreRefs = d.optJSONObject("relationships")?.optJSONObject("genres")?.optJSONArray("data")
            val genres = ArrayList<String>()
            if (genreRefs != null) {
                for (j in 0 until genreRefs.length()) {
                    genreNames[genreRefs.getJSONObject(j).optString("id")]?.let { genres += it }
                }
            }
            return ExternalInfo(
                provider = "Kitsu",
                coverUrl = poster?.let { it.str("original") ?: it.str("large") },
                genres = cleanGenres(genres),
                region = regionFromType(a.str("subtype") ?: a.str("mangaType")),
                titles = titles.distinct().take(12),
                score = a.str("averageRating")?.toFloatOrNull()?.let { it / 10f },
                fetchedAt = System.currentTimeMillis(),
            )
        }
        return null
    }

    private suspend fun fromJikan(client: OkHttpClient, term: String, wanted: Set<String>): ExternalInfo? {
        val url = "https://api.jikan.moe/v4/manga".toHttpUrl().newBuilder()
            .addQueryParameter("q", term)
            .addQueryParameter("limit", "6")
            .build()
        val request = Request.Builder().url(url).header("Accept", "application/json").build()
        val text = jikan.run {
            client.newCall(request).await().use { if (it.isSuccessful) it.body.string() else null }
        } ?: return null

        val data = JSONObject(text).optJSONArray("data") ?: return null
        for (i in 0 until data.length()) {
            val d = data.getJSONObject(i)
            val titles = ArrayList<String>()
            listOf("title_english", "title", "title_japanese").forEach { k -> d.str(k)?.let { titles += it } }
            d.optJSONArray("titles")?.let { arr ->
                for (j in 0 until arr.length()) arr.getJSONObject(j).str("title")?.let { titles += it }
            }
            titles += d.optJSONArray("title_synonyms").strings()
            if (!matches(titles, wanted)) continue
            val jpg = d.optJSONObject("images")?.optJSONObject("jpg")
            val genres = ArrayList<String>()
            d.optJSONArray("genres")?.let { arr ->
                for (j in 0 until arr.length()) arr.getJSONObject(j).str("name")?.let { genres += it }
            }
            val score = d.optDouble("score", 0.0).toFloat().takeIf { it > 0f }
            return ExternalInfo(
                provider = "MyAnimeList",
                coverUrl = jpg?.let { it.str("large_image_url") ?: it.str("image_url") },
                genres = cleanGenres(genres),
                region = regionFromType(d.str("type")),
                titles = titles.distinct().take(12),
                score = score,
                fetchedAt = System.currentTimeMillis(),
            )
        }
        return null
    }
}

private fun encodeExternal(found: Map<String, ExternalInfo>, miss: Map<String, Long>): String {
    val f = JSONObject()
    found.entries.sortedByDescending { it.value.fetchedAt }.take(MAX_EXTERNAL).forEach { (k, v) ->
        f.put(
            k,
            JSONObject().apply {
                put("p", v.provider)
                put("c", v.coverUrl ?: "")
                put("g", JSONArray(v.genres))
                put("r", v.region?.name ?: "")
                put("t", JSONArray(v.titles))
                put("s", (v.score ?: 0f).toDouble())
                put("a", v.fetchedAt)
            },
        )
    }
    val m = JSONObject()
    miss.entries.sortedByDescending { it.value }.take(MAX_EXTERNAL).forEach { (k, v) -> m.put(k, v) }
    return JSONObject().put("f", f).put("m", m).toString()
}

private fun decodeExternal(json: String, found: MutableMap<String, ExternalInfo>, miss: MutableMap<String, Long>) {
    if (json.isBlank()) return
    try {
        val root = JSONObject(json)
        root.optJSONObject("f")?.let { f ->
            f.keys().forEach { k ->
                val o = f.getJSONObject(k)
                found[k] = ExternalInfo(
                    provider = o.optString("p"),
                    coverUrl = o.str("c"),
                    genres = o.optJSONArray("g").strings(),
                    region = o.str("r")?.let { r -> runCatching { ComicRegion.valueOf(r) }.getOrNull() },
                    titles = o.optJSONArray("t").strings(),
                    score = o.optDouble("s", 0.0).toFloat().takeIf { it > 0f },
                    fetchedAt = o.optLong("a"),
                )
            }
        }
        root.optJSONObject("m")?.let { m -> m.keys().forEach { k -> miss[k] = m.optLong(k) } }
    } catch (e: Exception) {
        // cache rusak: abaikan saja
    }
}

// ---------------------------------------------------------------------------
// Filter dari sumber (genre/tipe langsung dari server sumber, jauh lebih cepat)
// ---------------------------------------------------------------------------

private fun decodeSnapshot(json: String): ConcurrentHashMap<Long, List<Long>> {
    val out = ConcurrentHashMap<Long, List<Long>>()
    if (json.isBlank()) return out
    try {
        val obj = JSONObject(json)
        obj.keys().forEach { k ->
            val a = obj.getJSONArray(k)
            out[k.toLong()] = List(a.length()) { a.getLong(it) }
        }
    } catch (e: Exception) {
        // snapshot rusak: abaikan saja
    }
    return out
}

private fun encodeSnapshot(map: Map<Long, List<Long>>): String {
    val obj = JSONObject()
    map.forEach { (id, ids) -> obj.put(id.toString(), JSONArray(ids)) }
    return obj.toString()
}

private object SourceFilters {

    private fun isGenreName(name: String): Boolean {
        val n = name.lowercase()
        val genreLike = n.contains("genre") || n.contains("kategori") || n.contains("category") || n.contains("tag")
        val excluding = n.contains("exclude") || n.contains("kecuali") || n.contains("hapus")
        return genreLike && !excluding
    }

    private fun isTypeName(name: String): Boolean {
        val n = name.lowercase()
        return n.contains("type") || n.contains("tipe") || n.contains("jenis") ||
            n.contains("format") || n.contains("negara") || n.contains("country") || n.contains("origin")
    }

    private fun isPlaceholder(name: String): Boolean {
        val n = name.trim().lowercase()
        return n.isEmpty() || n == "all" || n == "semua" || n == "any" || n == "default" || n == "-"
    }

    private fun regionKeywords(region: ComicRegion): List<String> = when (region) {
        ComicRegion.KOREA -> listOf("manhwa", "korea")
        ComicRegion.CHINA -> listOf("manhua", "china", "donghua")
        ComicRegion.JAPAN -> listOf("manga", "japan", "jepang")
        ComicRegion.INDONESIA -> listOf("komik indonesia", "lokal", "local", "indonesia")
    }

    /** Semua nama genre (sudah diseragamkan) yang ditawarkan filter sumber. */
    fun genreNames(src: CatalogueSource): Set<String> {
        val names = mutableSetOf<String>()
        for (filter in src.getFilterList()) {
            if (filter is Filter.Group<*> && isGenreName(filter.name)) {
                filter.state.forEach { item ->
                    when (item) {
                        is Filter.CheckBox -> if (!isPlaceholder(item.name)) names += canonicalGenre(item.name)
                        is Filter.TriState -> if (!isPlaceholder(item.name)) names += canonicalGenre(item.name)
                        else -> {}
                    }
                }
            } else if (filter is Filter.Select<*> && isGenreName(filter.name)) {
                filter.values.forEach { v ->
                    val name = v.toString()
                    if (!isPlaceholder(name)) names += canonicalGenre(name)
                }
            }
        }
        return names
    }

    private fun applyGenres(list: FilterList, wanted: Set<String>): Boolean {
        val found = mutableSetOf<String>()
        for (filter in list) {
            if (filter is Filter.Group<*> && isGenreName(filter.name)) {
                filter.state.forEach { item ->
                    when (item) {
                        is Filter.CheckBox -> {
                            val c = canonicalGenre(item.name)
                            if (c in wanted) {
                                item.state = true
                                found += c
                            }
                        }
                        is Filter.TriState -> {
                            val c = canonicalGenre(item.name)
                            if (c in wanted) {
                                item.state = Filter.TriState.STATE_INCLUDE
                                found += c
                            }
                        }
                        else -> {}
                    }
                }
            } else if (filter is Filter.Select<*> && isGenreName(filter.name) && wanted.size == 1) {
                val idx = filter.values.indexOfFirst { canonicalGenre(it.toString()) in wanted }
                if (idx >= 0) {
                    filter.state = idx
                    found += wanted
                }
            }
        }
        return found.containsAll(wanted)
    }

    private fun applyRegion(list: FilterList, region: ComicRegion): Boolean {
        val keys = regionKeywords(region)
        fun matches(name: String) = keys.any { name.lowercase().contains(it) }
        for (filter in list) {
            if (filter is Filter.Group<*> && isTypeName(filter.name)) {
                var done = false
                filter.state.forEach { item ->
                    when (item) {
                        is Filter.CheckBox -> if (matches(item.name)) {
                            item.state = true
                            done = true
                        }
                        is Filter.TriState -> if (matches(item.name)) {
                            item.state = Filter.TriState.STATE_INCLUDE
                            done = true
                        }
                        else -> {}
                    }
                }
                if (done) return true
            } else if (filter is Filter.Select<*> && isTypeName(filter.name)) {
                val idx = filter.values.indexOfFirst { matches(it.toString()) }
                if (idx >= 0) {
                    filter.state = idx
                    return true
                }
            }
        }
        return false
    }

    /** Filter lengkap untuk pencarian di sumber, atau null kalau sumber tidak bisa memenuhi semuanya. */
    fun build(src: CatalogueSource, f: HomeFilters): FilterList? = try {
        val list = src.getFilterList()
        var ok = true
        if (f.genres.isNotEmpty()) ok = ok && applyGenres(list, f.genres)
        if (ok && f.region != null) ok = applyRegion(list, f.region)
        if (ok) list else null
    } catch (e: Exception) {
        null
    }
}

// ---------------------------------------------------------------------------
// ViewModel
// ---------------------------------------------------------------------------

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class)
class HomeFeedViewModel(
    private val sourceManager: SourceManager,
    private val networkToLocalManga: NetworkToLocalManga,
    private val sourcePreferences: SourcePreferences,
    private val getLibraryManga: GetLibraryManga,
    private val getManga: GetManga,
    private val getCategories: GetCategories,
    private val network: NetworkHelper,
    val libraryPreferences: LibraryPreferences,
    preferenceStore: PreferenceStore,
) : ViewModel() {

    /** Satu komik di satu sumber. */
    data class Entry(val source: CatalogueSource, val manga: Manga)

    /** Komik yang sama dari beberapa sumber, digabung jadi satu. */
    data class Group(
        val key: String,
        val title: String,
        val cover: Manga,
        val entries: List<Entry>,
    )

    data class State(
        val allSources: List<CatalogueSource> = emptyList(),
        val excluded: Set<String> = emptySet(),
        val results: Map<Long, List<Manga>> = emptyMap(),
        val failed: Set<Long> = emptySet(),
        val hasNext: Set<Long> = emptySet(),
        val page: Int = 1,
        val loading: Boolean = true,
        val groups: List<Group> = emptyList(),
        val details: Map<Long, ComicDetail> = emptyMap(),
        val detailFailed: Set<Long> = emptySet(),
        val filters: HomeFilters = HomeFilters(),
        /** Sumber yang hasilnya sudah disaring langsung oleh server sumber. */
        val serverSources: Set<Long> = emptySet(),
        /** Genre yang ditawarkan oleh filter sumber-sumber terpasang. */
        val genreCatalog: Set<String> = emptySet(),
        /** Kata kunci pencarian yang sedang berlaku (kosong = tampilkan daftar populer/terbaru). */
        val query: String = "",
        /** Komik favorit (pustaka), dipantau langsung dari database. */
        val library: List<LibraryManga> = emptyList(),
        val categories: List<Category> = emptyList(),
        /** Info dari AniList/Kitsu/MAL, kuncinya judul yang sudah dinormalisasi. */
        val external: Map<String, ExternalInfo> = emptyMap(),
        val libraryFilters: LibraryFilters = LibraryFilters(),
    ) {
        val selectedCount: Int get() = allSources.count { it.id.toString() !in excluded }
    }

    // Menyimpan sumber yang TIDAK dicentang, jadi sumber baru otomatis ikut tampil
    private val excludedPref = preferenceStore.getStringSet("home_feed_excluded_sources", emptySet())
    private val cachePref = preferenceStore.getString("home_feed_detail_cache_v2", "")
    private val externalCachePref = preferenceStore.getString("home_feed_external_cache_v1", "")

    /** Urutan Pustaka: read, updated, title, unread, added. */
    val librarySort = preferenceStore.getString("home_library_sort", "read")

    // Hasil terakhir tiap sumber (daftar id komik) supaya Beranda langsung terisi saat dibuka
    private val snapshotPrefs = mapOf(
        "popular" to preferenceStore.getString("home_feed_snapshot_popular", ""),
        "latest" to preferenceStore.getString("home_feed_snapshot_latest", ""),
    )
    private val snapshots = ConcurrentHashMap<String, ConcurrentHashMap<Long, List<Long>>>()
    private var snapshotSaveJob: Job? = null

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private var job: Job? = null
    private var flushJob: Job? = null
    private var saveJob: Job? = null

    private val detailMap = ConcurrentHashMap<Long, ComicDetail>()
    private val inFlight = ConcurrentHashMap.newKeySet<Long>()
    private val chapterWanted = ConcurrentHashMap.newKeySet<Long>()
    private val detailGate = Semaphore(DETAIL_CONCURRENCY)
    private val externalMap = ConcurrentHashMap<String, ExternalInfo>()
    private val externalMiss = ConcurrentHashMap<String, Long>()
    private val externalInFlight = ConcurrentHashMap.newKeySet<String>()
    private val externalGate = Semaphore(3)

    init {
        // Pantau daftar sumber: ekstensi yang baru dipasang langsung ikut tampil
        viewModelScope.launch(Dispatchers.IO) {
            detailMap.putAll(decodeCache(cachePref.get()))
            decodeExternal(externalCachePref.get(), externalMap, externalMiss)
            snapshotPrefs.forEach { (mode, pref) -> snapshots[mode] = decodeSnapshot(pref.get()) }
            _state.update { it.copy(details = detailMap.toMap(), external = externalMap.toMap()) }

            var first = true
            sourceManager.sources.collect { list ->
                val disabled = sourcePreferences.disabledSources.get()
                val all = list
                    .filterIsInstance<CatalogueSource>()
                    .filter { it.id.toString() !in disabled }
                    .sortedBy { it.name.lowercase() }
                val changed = all.map { it.id } != _state.value.allSources.map { it.id }
                _state.update { it.copy(allSources = all, excluded = excludedPref.get()) }
                if (first || changed) {
                    reload()
                    loadGenreCatalog(all)
                }
                first = false
            }
        }
        // Pustaka (komik favorit) dipantau langsung, supaya selalu terbaru
        viewModelScope.launch(Dispatchers.IO) {
            getLibraryManga.subscribe().collect { list -> _state.update { it.copy(library = list) } }
        }
        viewModelScope.launch(Dispatchers.IO) {
            getCategories.subscribe().collect { list -> _state.update { it.copy(categories = list) } }
        }
        // Pengaturan berubah di layar Pengaturan: muat ulang / susun ulang daftar
        viewModelScope.launch {
            libraryPreferences.homeListType.changes().drop(1).collect { reload() }
        }
        viewModelScope.launch {
            libraryPreferences.homeItemsPerSource.changes().drop(1).collect { reload() }
        }
        viewModelScope.launch {
            libraryPreferences.homeRefreshTick.changes().drop(1).collect { reload() }
        }
        viewModelScope.launch {
            libraryPreferences.homeClearCacheTick.changes().drop(1).collect { clearCache() }
        }
        viewModelScope.launch {
            libraryPreferences.homeMergeDuplicates.changes().drop(1).collect {
                _state.update { s -> s.regroup() }
            }
        }
    }

    /** Hapus semua info komik yang tersimpan (genre, chapter, judul alternatif), lalu muat ulang. */
    private fun clearCache() {
        detailMap.clear()
        inFlight.clear()
        chapterWanted.clear()
        externalMap.clear()
        externalMiss.clear()
        cachePref.set("")
        externalCachePref.set("")
        _state.update { it.copy(details = emptyMap(), detailFailed = emptySet(), external = emptyMap()) }
        reload()
    }

    override fun onCleared() {
        super.onCleared()
        cachePref.set(encodeCache(detailMap.toMap()))
        externalCachePref.set(encodeExternal(externalMap.toMap(), externalMiss.toMap()))
        snapshotPrefs.forEach { (mode, pref) -> snapshots[mode]?.let { pref.set(encodeSnapshot(it)) } }
    }

    private fun loadGenreCatalog(sources: List<CatalogueSource>) {
        viewModelScope.launch(Dispatchers.IO) {
            val names = sources.map { src ->
                async {
                    try {
                        SourceFilters.genreNames(src)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        emptySet()
                    }
                }
            }.awaitAll().flatten().toSet()
            _state.update { it.copy(genreCatalog = names) }
        }
    }

    fun setExcluded(excluded: Set<String>) {
        excludedPref.set(excluded)
        _state.update { it.copy(excluded = excluded) }
        reload()
    }

    /** Cari di semua sumber yang dipilih. Kosong = kembali ke daftar biasa. */
    fun setQuery(query: String) {
        val q = query.trim()
        if (q == _state.value.query) return
        _state.update { it.copy(query = q) }
        reload()
    }

    fun setLibraryFilters(filters: LibraryFilters) {
        _state.update { it.copy(libraryFilters = filters) }
    }

    fun setFilters(filters: HomeFilters) {
        val old = _state.value.filters
        _state.update { it.copy(filters = filters) }
        // Genre dan asal disaring oleh server sumber, jadi daftar perlu dimuat ulang
        if (old.region != filters.region || old.genres != filters.genres) reload()
    }

    fun reload() {
        job?.cancel()
        // Mode Pustaka tidak butuh internet: tidak ada yang perlu diambil dari sumber
        if (libraryPreferences.homeListType.get() == "library") {
            _state.update { it.copy(loading = false) }
            return
        }
        val s = _state.value
        val targets = s.allSources.filter { it.id.toString() !in s.excluded }
        _state.update {
            it.copy(
                results = emptyMap(),
                failed = emptySet(),
                hasNext = emptySet(),
                page = 1,
                groups = emptyList(),
                detailFailed = emptySet(),
                serverSources = emptySet(),
            )
        }
        fetch(targets, 1)
    }

    fun loadMore() {
        val s = _state.value
        if (s.loading || libraryPreferences.homeListType.get() == "library") return
        val targets = s.allSources.filter { it.id in s.hasNext }
        if (targets.isEmpty()) return
        val next = s.page + 1
        _state.update { it.copy(page = next) }
        fetch(targets, next)
    }

    private fun fetch(targets: List<CatalogueSource>, page: Int) {
        if (targets.isEmpty()) {
            _state.update { it.copy(loading = false) }
            return
        }
        _state.update { it.copy(loading = true) }
        val filters = _state.value.filters
        val query = _state.value.query
        val mode = libraryPreferences.homeListType.get()
        val latest = mode == "latest"
        val limit = libraryPreferences.homeItemsPerSource.get()
        val plain = !filters.needsDetails && query.isEmpty()
        job = viewModelScope.launch(Dispatchers.IO) {
            coroutineScope {
                // Tampilkan hasil terakhir dari database dulu (tanpa internet), lalu segarkan dari sumber
                if (page == 1 && plain) launch { applySnapshot(mode, targets) }
                targets.map { src ->
                    async {
                        try {
                            val serverFilters = if (filters.needsDetails) SourceFilters.build(src, filters) else null
                            val result = withTimeout(SOURCE_TIMEOUT_MS) {
                                when {
                                    query.isNotEmpty() -> src.getSearchManga(page, query, serverFilters ?: src.getFilterList())
                                    serverFilters != null -> src.getSearchManga(page, "", serverFilters)
                                    latest && src.supportsLatest -> src.getLatestUpdates(page)
                                    else -> src.getPopularManga(page)
                                }
                            }
                            // Satu transaksi database untuk semua komik sumber ini
                            val mangas = networkToLocalManga(
                                result.mangas.take(limit).map { it.toDomainManga(src.id) },
                            )
                            if (page == 1 && plain) rememberSnapshot(mode, src.id, mangas.map { it.id })
                            _state.update { s ->
                                // Halaman pertama menggantikan hasil lama (snapshot); halaman berikutnya menambah
                                val merged = if (page == 1) {
                                    mangas.distinctBy { it.id }
                                } else {
                                    (s.results[src.id].orEmpty() + mangas).distinctBy { it.id }
                                }
                                s.copy(
                                    results = s.results + (src.id to merged),
                                    hasNext = if (result.hasNextPage) s.hasNext + src.id else s.hasNext - src.id,
                                    serverSources = if (serverFilters != null) {
                                        s.serverSources + src.id
                                    } else {
                                        s.serverSources - src.id
                                    },
                                ).regroup()
                            }
                        } catch (e: TimeoutCancellationException) {
                            _state.update { s -> s.copy(failed = s.failed + src.id, hasNext = s.hasNext - src.id) }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            _state.update { s -> s.copy(failed = s.failed + src.id, hasNext = s.hasNext - src.id) }
                        }
                    }
                }.awaitAll()
            }
            _state.update { it.copy(loading = false) }
        }
    }

    /** Isi daftar dari hasil terakhir yang tersimpan, hanya untuk sumber yang belum punya hasil segar. */
    private suspend fun applySnapshot(mode: String, targets: List<CatalogueSource>) {
        val snap = snapshots[mode] ?: return
        val loaded = HashMap<Long, List<Manga>>()
        for (src in targets) {
            val ids = snap[src.id] ?: continue
            val mangas = coroutineScope { ids.map { id -> async { getManga.await(id) } }.awaitAll() }
                .filterNotNull()
                .filter { it.source == src.id }
            if (mangas.isNotEmpty()) loaded[src.id] = mangas
        }
        if (loaded.isEmpty()) return
        _state.update { s ->
            val add = loaded.filterKeys { it !in s.results }
            if (add.isEmpty()) s else s.copy(results = s.results + add).regroup()
        }
    }

    private fun rememberSnapshot(mode: String, sourceId: Long, ids: List<Long>) {
        if (mode != "popular" && mode != "latest") return
        snapshots.getOrPut(mode) { ConcurrentHashMap() }[sourceId] = ids
        if (snapshotSaveJob?.isActive == true) return
        snapshotSaveJob = viewModelScope.launch(Dispatchers.IO) {
            delay(2_000)
            snapshotPrefs.forEach { (m, pref) -> snapshots[m]?.let { pref.set(encodeSnapshot(it)) } }
        }
    }

    /**
     * Ambil genre/asal (dan chapter terbaru kalau [withChapters]). Hasil disimpan di cache,
     * diambil paralel (maksimal 8 sekaligus), dan diterbitkan ke layar secara berkelompok.
     */
    fun ensureDetails(entries: List<Entry>, withChapters: Boolean) {
        val now = System.currentTimeMillis()
        entries.forEach { entry ->
            val id = entry.manga.id
            if (withChapters) chapterWanted.add(id)

            var detail = detailMap[id]
            if (detail == null) {
                // Komik yang pernah dibuka sudah punya genre di database: pakai tanpa internet
                val dbTags = entry.manga.genre.orEmpty()
                if (dbTags.isNotEmpty() && entry.manga.description != null) {
                    val aliases = extractAliases(entry.manga.description)
                    detail = ComicDetail(
                        genres = cleanGenres(dbTags),
                        region = detectRegion(dbTags) ?: regionFromAliases(aliases),
                        chapterLabel = null,
                        chapterNumber = -1f,
                        uploadedAt = 0L,
                        fetchedAt = now,
                        chapterAt = 0L,
                        aliases = aliases,
                    )
                    detailMap[id] = detail
                    scheduleFlush()
                }
            }
            val needMeta = detail == null
            if (needMeta || (withChapters && chapterStale(detail, now))) launchFetch(entry)
        }
    }

    private fun chapterStale(detail: ComicDetail?, now: Long): Boolean {
        if (detail == null || detail.chapterAt == 0L) return true
        val userTtl = libraryPreferences.homeChapterTtlMinutes.get().coerceAtLeast(1) * 60_000L
        val ttl = if (libraryPreferences.homeListType.get() == "latest") minOf(userTtl, LATEST_TTL) else userTtl
        return now - detail.chapterAt > ttl
    }

    private fun launchFetch(entry: Entry) {
        val id = entry.manga.id
        if (id in _state.value.detailFailed) return
        if (!inFlight.add(id)) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                detailGate.withPermit {
                    val old = detailMap[id]
                    val now = System.currentTimeMillis()
                    val needMeta = old == null
                    val needChapters = id in chapterWanted && chapterStale(old, now)
                    if (!needMeta && !needChapters) return@withPermit

                    val update = entry.source.getMangaUpdate(
                        manga = entry.manga.toSManga(),
                        chapters = emptyList(),
                        fetchDetails = needMeta,
                        fetchChapters = needChapters,
                    )

                    var detail = old ?: ComicDetail(emptyList(), null, null, -1f, 0L, now, 0L)
                    if (needMeta) {
                        val tags = update.manga.getGenres().orEmpty()
                        val aliases = extractAliases(update.manga.description)
                        detail = detail.copy(
                            genres = cleanGenres(tags),
                            region = detectRegion(tags) ?: regionFromAliases(aliases),
                            aliases = aliases,
                            fetchedAt = now,
                        )
                    }
                    if (needChapters) {
                        val chapters = update.chapters
                        val numbered = chapters.filter { it.chapter_number >= 0f }
                        val best = numbered.maxByOrNull { it.chapter_number } ?: chapters.firstOrNull()
                        val label = best?.let {
                            if (it.chapter_number >= 0f) {
                                "Ch. ${formatChapterNumber(it.chapter_number)}"
                            } else {
                                it.name.take(24)
                            }
                        }
                        detail = detail.copy(
                            chapterLabel = label,
                            chapterNumber = best?.chapter_number ?: -1f,
                            uploadedAt = best?.date_upload?.takeIf { it > 0L }
                                ?: chapters.maxOfOrNull { it.date_upload }
                                ?: 0L,
                            chapterAt = now,
                        )
                    }
                    detailMap[id] = detail
                    scheduleFlush()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(detailFailed = it.detailFailed + id) }
            } finally {
                inFlight.remove(id)
                // Kalau chapter diminta saat ambil data pertama masih berjalan, ulangi sekali
                if (id in chapterWanted && id !in _state.value.detailFailed &&
                    chapterStale(detailMap[id], System.currentTimeMillis())
                ) {
                    launchFetch(entry)
                }
            }
        }
    }

    /** Terbitkan hasil ke layar tiap 300 ms, bukan satu per satu, supaya daftar tidak patah-patah. */
    /**
     * Cari info dan sampul komik ini di AniList, Kitsu, atau MyAnimeList. Dipanggil saat kartu terlihat.
     * Hasilnya disimpan lama; kalau tidak ketemu, komik tetap memakai data dari sumbernya.
     */
    fun ensureExternal(group: Group) {
        if (!libraryPreferences.homeExternalInfo.get() && !libraryPreferences.homeExternalCover.get()) return
        val key = normalizeTitle(group.title)
        val now = System.currentTimeMillis()
        externalMap[key]?.let { if (now - it.fetchedAt < EXTERNAL_TTL) return }
        externalMiss[key]?.let { if (now - it < EXTERNAL_MISS_TTL) return }
        if (!externalInFlight.add(key)) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                externalGate.withPermit {
                    val titles = ArrayList<String>()
                    group.entries.forEach { titles += it.manga.title }
                    val aliases = group.entries.flatMap { e -> detailMap[e.manga.id]?.aliases.orEmpty() }
                    titles += aliases
                    // Pertama pakai judul komik, lalu judul asli (Hangul/Kana/Han) kalau ada
                    val queries = listOf(group.title) + listOfNotNull(aliases.firstOrNull { scriptOf(it) != TitleScript.LATIN })
                    val info = ExternalLookup.find(network.client, queries, titles.distinct())
                    if (info != null) {
                        externalMap[key] = info
                        externalMiss.remove(key)
                    } else {
                        externalMiss[key] = System.currentTimeMillis()
                    }
                    scheduleFlush()
                }
            } finally {
                externalInFlight.remove(key)
            }
        }
    }

    private fun scheduleFlush() {
        if (flushJob?.isActive == true) return
        flushJob = viewModelScope.launch(Dispatchers.Default) {
            delay(300)
            _state.update { it.copy(details = detailMap.toMap(), external = externalMap.toMap()) }
            scheduleSave()
        }
    }

    private fun scheduleSave() {
        if (saveJob?.isActive == true) return
        saveJob = viewModelScope.launch(Dispatchers.IO) {
            delay(4_000)
            cachePref.set(encodeCache(detailMap.toMap()))
            externalCachePref.set(encodeExternal(externalMap.toMap(), externalMiss.toMap()))
        }
    }

    /** Gabungkan komik berjudul sama dari semua sumber, urutan selang-seling antar sumber. */
    private fun State.regroup(): State {
        val ordered = allSources.filter { it.id in results.keys }
        val maxLen = ordered.maxOfOrNull { results[it.id]?.size ?: 0 } ?: 0
        val merge = libraryPreferences.homeMergeDuplicates.get()
        val map = LinkedHashMap<String, MutableList<Entry>>()
        for (i in 0 until maxLen) {
            for (src in ordered) {
                val manga = results[src.id]?.getOrNull(i) ?: continue
                val key = if (merge) normalizeTitle(manga.title) else "${src.id}-${manga.id}"
                map.getOrPut(key) { mutableListOf() }.add(Entry(src, manga))
            }
        }
        val groups = map.map { (key, entries) ->
            val cover = entries.firstOrNull { !it.manga.thumbnailUrl.isNullOrBlank() }?.manga
                ?: entries.first().manga
            Group(key, entries.first().manga.title, cover, entries)
        }
        return copy(groups = groups)
    }
}

// ---------------------------------------------------------------------------
// Tampilan per komik (gabungan semua sumber)
// ---------------------------------------------------------------------------

private data class GroupView(
    val group: HomeFeedViewModel.Group,
    val title: String,
    val region: ComicRegion?,
    val genres: List<String>,
    val chapter: String?,
    /** Waktu update chapter terbaru (0 = belum diketahui), dipakai untuk judul bagian waktu. */
    val latestAt: Long,
    /** Kunci urutan "Terbaru": waktu asli kalau diketahui, kalau belum, perkiraan dari urutan di sumbernya. */
    val sortAt: Long,
    val loaded: Boolean,
    val pending: Boolean,
    val chapterPending: Boolean,
    val serverOk: Boolean,
    val langs: List<String>,
    val searchTitles: List<String>,
    val nativeTitles: List<String>,
    /** Skor 0-10 dari situs info, null kalau tidak ada. */
    val score: Float?,
    /** Sampul dari situs info (kualitas tinggi), null kalau tidak ketemu: pakai sampul sumber. */
    val coverUrl: String?,
)

private fun HomeFeedViewModel.State.views(
    merge: Boolean,
    titleLang: String,
    latestMode: Boolean = false,
    useExtInfo: Boolean = false,
    useExtCover: Boolean = false,
): List<GroupView> {
    val source = if (merge) mergeByAliases(groups, details, if (useExtInfo) external else emptyMap()) else groups
    // Daftar tiap sumber sudah urut dari yang terbaru. Komik yang waktunya belum diketahui dianggap
    // sedikit lebih lama dari komik di atasnya, jadi urutan gabungan sudah masuk akal sebelum semua
    // chapter selesai diambil dan terus membaik saat datanya masuk.
    val now = System.currentTimeMillis()
    val estimated = HashMap<Long, Long>()
    if (latestMode) {
        results.values.forEach { list ->
            var prev = now
            list.forEach { m ->
                val d = details[m.id]
                val known = if (d != null && d.chapterAt > 0L && d.uploadedAt > 0L) minOf(d.uploadedAt, now) else 0L
                val e = if (known > 0L) known else prev - 1
                prev = e
                estimated[m.id] = e
            }
        }
    }
    return source.map { group ->
        val infos = group.entries.mapNotNull { details[it.manga.id] }
        val best = infos
            .filter { it.chapterLabel != null }
            .maxWithOrNull(compareBy<ComicDetail>({ it.chapterNumber }, { it.uploadedAt }))
        val chapter = best?.let { b ->
            val ago = timeAgo(b.uploadedAt)
            if (ago != null) "${b.chapterLabel} · $ago" else b.chapterLabel
        }
        val anyAlive = group.entries.any { it.manga.id !in detailFailed }
        val ext = if (useExtInfo || useExtCover) external[normalizeTitle(group.title)] else null
        val extInfo = if (useExtInfo) ext else null
        val title = pickTitle(group, details, titleLang, extInfo?.titles.orEmpty())
        val latestAt = infos.filter { it.chapterAt > 0L }.maxOfOrNull { it.uploadedAt } ?: 0L
        GroupView(
            group = group,
            title = title,
            region = extInfo?.region ?: infos.firstNotNullOfOrNull { it.region },
            genres = extInfo?.genres?.takeIf { it.isNotEmpty() } ?: infos.flatMap { it.genres }.distinct(),
            chapter = chapter,
            latestAt = latestAt,
            sortAt = if (latestMode) group.entries.maxOfOrNull { estimated[it.manga.id] ?: 0L } ?: 0L else latestAt,
            loaded = infos.isNotEmpty() || extInfo != null,
            pending = infos.isEmpty() && extInfo == null && anyAlive,
            chapterPending = infos.none { it.chapterAt > 0L } && anyAlive,
            serverOk = group.entries.any { it.source.id in serverSources },
            langs = group.entries.map { it.source.lang }.distinct(),
            searchTitles = group.entries.map { it.manga.title } + title,
            nativeTitles = infos.flatMap { it.aliases } + extInfo?.titles.orEmpty(),
            score = extInfo?.score,
            coverUrl = if (useExtCover) ext?.coverUrl else null,
        )
    }
}

private val AdultGenres = setOf("dewasa", "ecchi", "hentai", "smut", "seksual", "erotis", "erotica", "adult", "mature")

private fun GroupView.isAdult(): Boolean = genres.any { it.lowercase() in AdultGenres }

/** Baris di daftar: judul bagian waktu (khusus mode Terbaru) atau kartu komik. */
private sealed interface FeedRow {
    class Header(val bucket: Int) : FeedRow
    class Card(val view: GroupView) : FeedRow
}

/** Kelompok waktu update: 0 baru saja, 1 hari ini, 2 kemarin, 3 minggu ini, 4 lebih lama, 5 belum diketahui. */
private fun latestBucket(at: Long, now: Long, startToday: Long): Int = when {
    at <= 0L -> 5
    now - at < 3_600_000L -> 0
    at >= startToday -> 1
    at >= startToday - 86_400_000L -> 2
    now - at < 7 * 86_400_000L -> 3
    else -> 4
}

private fun buildLatestRows(list: List<GroupView>, now: Long): List<FeedRow> {
    val startToday = Calendar.getInstance().apply {
        timeInMillis = now
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val rows = ArrayList<FeedRow>(list.size + 6)
    var last = -1
    for (view in list) {
        // Komik yang waktunya belum diketahui ikut bagian di atasnya, tanpa judul sendiri
        val bucket = if (view.latestAt > 0L) latestBucket(view.latestAt, now, startToday) else last
        if (bucket >= 0 && bucket != last) {
            rows += FeedRow.Header(bucket)
            last = bucket
        }
        rows += FeedRow.Card(view)
    }
    return rows
}

/** Hasil akhir yang ditampilkan, dihitung di thread latar supaya gulir tetap mulus. */
private class Presented(
    val shown: List<GroupView>,
    val rows: List<FeedRow>,
    val waiting: Int,
    val sortWaiting: Int,
)

private fun GroupView.matches(f: HomeFilters): Boolean {
    if (f.lang != null && f.lang !in langs) return false
    // Kalau server sumber sudah menyaring, tidak perlu cek lagi. Kalau belum, pakai info komik.
    if (f.needsDetails && !serverOk) {
        if (!loaded) return false
        if (f.region != null && region != f.region) return false
        if (!genres.containsAll(f.genres)) return false
    }
    return true
}

// ---------------------------------------------------------------------------
// Sampul HD + pramuat sampul (supaya gulir terasa cepat tapi tetap ringan)
// ---------------------------------------------------------------------------

private val SizeSuffix = Regex("-\\d{2,4}x\\d{2,4}(?=\\.(?:jpe?g|png|webp|avif)(?:\\?.*)?$)", RegexOption.IGNORE_CASE)
private val SizeParamNames = setOf("w", "h", "width", "height", "resize", "fit", "size")
private val hdFailuresByHost = ConcurrentHashMap<String, Int>()

private fun hostOf(url: String): String = url.substringAfter("://").substringBefore('/')

/**
 * Alamat sampul ukuran penuh: buang akhiran ukuran seperti "-193x278" dan parameter ukuran (?w=200).
 * Null kalau tidak ada yang bisa diubah, atau kalau situs itu sudah beberapa kali gagal dengan alamat HD.
 */
private fun hdCoverUrl(url: String?): String? {
    if (url.isNullOrBlank() || !url.startsWith("http")) return null
    if ((hdFailuresByHost[hostOf(url)] ?: 0) >= 3) return null
    var out = url.replace(SizeSuffix, "")
    val q = out.indexOf('?')
    if (q >= 0) {
        val base = out.substring(0, q)
        val kept = out.substring(q + 1).split('&')
            .filter { it.isNotEmpty() && it.substringBefore('=').lowercase() !in SizeParamNames }
        out = if (kept.isEmpty()) base else base + "?" + kept.joinToString("&")
    }
    return out.takeIf { it != url }
}

private fun coverModel(manga: Manga, hd: Boolean): Any {
    val base = manga.asMangaCover()
    val hdUrl = if (hd) hdCoverUrl(base.url) else null
    return if (hdUrl != null) base.copy(url = hdUrl) else base
}

@Composable
private fun HdCover(
    manga: Manga,
    hd: Boolean,
    modifier: Modifier = Modifier,
    contentDescription: String,
    externalUrl: String? = null,
) {
    val base = remember(manga.id, manga.thumbnailUrl) { manga.asMangaCover() }
    val canHd = hd && remember(base.url) { hdCoverUrl(base.url) } != null
    var useHd by remember(base.url, hd) { mutableStateOf(canHd) }
    var useExternal by remember(externalUrl) { mutableStateOf(externalUrl != null) }
    AsyncImage(
        model = if (useExternal && externalUrl != null) externalUrl else coverModel(manga, useHd),
        placeholder = ColorPainter(Color(0x1F888888)),
        error = rememberResourceBitmapPainter(id = R.drawable.cover_error),
        onError = {
            if (useExternal) {
                // Sampul situs info gagal dimuat: kembali ke sampul dari sumber
                useExternal = false
            } else if (useHd) {
                // Alamat HD gagal: ingat situsnya dan kembali ke sampul biasa
                base.url?.let { u -> hdFailuresByHost.merge(hostOf(u), 1) { a, b -> a + b } }
                useHd = false
            }
        },
        contentDescription = contentDescription,
        modifier = modifier
            .aspectRatio(2f / 3f)
            .clip(RoundedCornerShape(12.dp)),
        contentScale = ContentScale.Crop,
    )
}

/** Unduh sampul lebih dulu ke cache disk (tanpa memori) untuk komik yang sebentar lagi terlihat. */
private fun prefetchCover(context: Context, manga: Manga, hd: Boolean, externalUrl: String? = null) {
    context.imageLoader.enqueue(
        ImageRequest.Builder(context)
            .data(externalUrl ?: coverModel(manga, hd))
            .size(coil3.size.Size(300, 450))
            .memoryCachePolicy(CachePolicy.DISABLED)
            .build(),
    )
}

private const val MAX_AUTO_PAGES = 12
private const val PREFETCH_AHEAD = 10

// ---------------------------------------------------------------------------
// Tampilan bersih: pilihan mode, kartu komik, Pustaka
// ---------------------------------------------------------------------------

@Composable
private fun ModeBar(current: String, loading: Boolean, onChange: (String) -> Unit) {
    val modes = listOf(
        "popular" to homeText("Populer", "Popular"),
        "latest" to homeText("Terbaru", "Latest"),
        "library" to homeText("Pustaka", "Library"),
    )
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            modes.forEach { (key, label) ->
                FilterChip(
                    selected = current == key,
                    onClick = { onChange(key) },
                    label = { Text(label) },
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp),
        ) {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun CoverPill(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = Color.White,
        maxLines = 1,
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(50))
            .padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

@Composable
private fun ComicCard(
    view: GroupView,
    hdCovers: Boolean,
    showChapter: Boolean,
    showGenres: Boolean,
    showFlag: Boolean,
    showLang: Boolean,
    markLibrary: Boolean,
    onClick: () -> Unit,
) {
    val group = view.group
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        Box {
            HdCover(
                manga = group.cover,
                hd = hdCovers,
                modifier = Modifier.fillMaxWidth(),
                contentDescription = view.title,
                externalUrl = view.coverUrl,
            )
            if (group.entries.size > 1) {
                CoverPill(
                    text = homeText("${group.entries.size} sumber", "${group.entries.size} sources"),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp),
                )
            }
            // Penanda: sudah ada di pustaka
            if (markLibrary && group.entries.any { it.manga.favorite }) {
                Icon(
                    imageVector = MaterialSymbols.Rounded.Bookmark,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(20.dp)
                        .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(5.dp))
                        .padding(2.dp),
                )
            }
            // Bendera asal komik (datar, tanpa latar)
            view.region?.takeIf { showFlag }?.let { region ->
                FlagBadge(
                    region = region,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp),
                )
            }
        }
        Column(modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 8.dp, bottom = 2.dp)) {
            Text(
                text = view.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                minLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val lang = if (showLang) view.langs.joinToString("/") { shortLang(it) } else null
            val chapterText = when {
                !showChapter -> null
                view.chapter != null -> view.chapter
                view.chapterPending -> "..."
                else -> null
            }
            val scoreText = view.score?.let { "★ " + "%.1f".format(it) }
            val info = listOfNotNull(scoreText, lang, chapterText).joinToString(" · ")
            if (info.isNotEmpty()) {
                Text(
                    text = info,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (showGenres && view.genres.isNotEmpty()) {
                Text(
                    text = view.genres.take(2).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(bucket: Int) {
    val label = when (bucket) {
        0 -> homeText("Baru saja", "Just now")
        1 -> homeText("Hari ini", "Today")
        2 -> homeText("Kemarin", "Yesterday")
        3 -> homeText("Minggu ini", "This week")
        4 -> homeText("Lebih lama", "Older")
        else -> homeText("Menunggu info update...", "Checking updates...")
    }
    Text(
        text = label,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 2.dp, top = 8.dp),
    )
}

private val LibrarySorts = listOf("read", "updated", "title", "unread", "added")

@Composable
private fun sortLabel(key: String): String = when (key) {
    "updated" -> homeText("Update terbaru", "Latest update")
    "title" -> homeText("Judul A-Z", "Title A-Z")
    "unread" -> homeText("Belum dibaca terbanyak", "Most unread")
    "added" -> homeText("Terakhir ditambahkan", "Recently added")
    else -> homeText("Terakhir dibaca", "Last read")
}

/** Pustaka: komik favorit. Urutan, kategori, genre, dan "belum dibaca" bisa diatur lewat tombol filter. */
@Composable
private fun LibraryGrid(
    items: List<LibraryManga>,
    query: String,
    sort: String,
    filters: LibraryFilters,
    columns: Int,
    bottomPadding: Dp,
    showFlag: Boolean,
    onOpen: (Long) -> Unit,
) {
    val genreSets = remember(items) { items.associate { it.id to cleanGenres(it.manga.genre.orEmpty()).toSet() } }
    val shown = remember(items, query, sort, filters, genreSets) {
        val q = foldForSearch(query).trim()
        val cat = filters.category
        val filtered = items.filter { lm ->
            val categoryOk = when {
                cat == null -> true
                cat == Category.UNCATEGORIZED_ID -> lm.categories.isEmpty() || Category.UNCATEGORIZED_ID in lm.categories
                else -> cat in lm.categories
            }
            categoryOk &&
                (q.isEmpty() || foldForSearch(lm.manga.title).contains(q)) &&
                (!filters.unreadOnly || lm.unreadCount > 0) &&
                (filters.genres.isEmpty() || genreSets[lm.id].orEmpty().containsAll(filters.genres))
        }
        when (sort) {
            "updated" -> filtered.sortedByDescending { it.latestUpload?.toEpochMilliseconds() ?: 0L }
            "title" -> filtered.sortedBy { it.manga.title.lowercase() }
            "unread" -> filtered.sortedByDescending { it.unreadCount }
            "added" -> filtered.sortedByDescending { it.manga.favoriteAt?.toEpochMilliseconds() ?: 0L }
            else -> filtered.sortedWith(
                compareByDescending<LibraryManga> { it.lastRead?.toEpochMilliseconds() ?: 0L }
                    .thenBy { it.manga.title.lowercase() },
            )
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = bottomPadding),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "summary", span = { GridItemSpan(maxLineSpan) }) {
            Text(
                text = if (items.isEmpty()) {
                    homeText(
                        "Pustaka masih kosong. Simpan komik lewat halaman detailnya.",
                        "Your library is empty. Save comics from their detail page.",
                    )
                } else if (shown.isEmpty()) {
                    homeText("Tidak ada komik pustaka yang cocok.", "No library comics match.")
                } else {
                    homeText(
                        "${shown.size} komik · ${sortLabel(sort)}",
                        "${shown.size} comics · ${sortLabel(sort)}",
                    )
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 2.dp, top = 4.dp),
            )
        }
        items(shown, key = { it.id }, contentType = { "library" }) { lm ->
            val region = remember(lm.manga.genre) { detectRegion(lm.manga.genre.orEmpty()) }
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onOpen(lm.id) },
            ) {
                Box {
                    // Sampul pustaka sudah tersimpan di HP, jadi tidak perlu alamat HD
                    HdCover(
                        manga = lm.manga,
                        hd = false,
                        modifier = Modifier.fillMaxWidth(),
                        contentDescription = lm.manga.title,
                    )
                    if (lm.unreadCount > 0) {
                        CoverPill(
                            text = "${lm.unreadCount}",
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(6.dp),
                        )
                    }
                    region?.takeIf { showFlag }?.let {
                        FlagBadge(
                            region = it,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(6.dp),
                        )
                    }
                }
                Column(modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 8.dp, bottom = 2.dp)) {
                    Text(
                        text = lm.manga.title,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        minLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val info = listOfNotNull(
                        lm.totalChapters.takeIf { it > 0L }?.let { "${lm.readCount}/$it" },
                        lm.latestUpload?.toEpochMilliseconds()?.let { timeAgo(it) },
                    ).joinToString(" · ")
                    if (info.isNotEmpty()) {
                        Text(
                            text = info,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryFilterScreen(
    sort: String,
    filters: LibraryFilters,
    categories: List<Category>,
    genreCounts: Map<String, Int>,
    onDismiss: () -> Unit,
    onApply: (String, LibraryFilters) -> Unit,
) {
    var pickedSort by remember { mutableStateOf(sort) }
    var category by remember { mutableStateOf(filters.category) }
    var unreadOnly by remember { mutableStateOf(filters.unreadOnly) }
    var picked by remember { mutableStateOf(filters.genres) }
    var query by remember { mutableStateOf("") }

    val userCategories = remember(categories) { categories.filter { !it.isSystemCategory }.sortedBy { it.order } }
    val genres = remember(genreCounts, picked) {
        (genreCounts.keys + picked).distinct().sortedWith(String.CASE_INSENSITIVE_ORDER)
    }
    val visibleGenres = genres.filter { query.isBlank() || it.contains(query.trim(), ignoreCase = true) }
    val count = (if (category != null) 1 else 0) + (if (unreadOnly) 1 else 0) + picked.size

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = homeText("Urutkan dan filter pustaka", "Sort and filter library"),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            pickedSort = "read"
                            category = null
                            unreadOnly = false
                            picked = emptySet()
                        },
                    ) { Text("Reset") }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                ) {
                    SectionTitle(homeText("Urutkan", "Sort by"))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        LibrarySorts.forEach { key ->
                            FilterChip(
                                selected = pickedSort == key,
                                onClick = { pickedSort = key },
                                label = { Text(sortLabel(key)) },
                            )
                        }
                    }

                    SectionTitle(homeText("Status baca", "Reading status"))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = unreadOnly,
                            onClick = { unreadOnly = !unreadOnly },
                            label = { Text(homeText("Hanya yang belum dibaca", "Unread only")) },
                        )
                    }

                    if (userCategories.isNotEmpty()) {
                        SectionTitle(homeText("Kategori", "Category"))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            FilterChip(
                                selected = category == null,
                                onClick = { category = null },
                                label = { Text(homeText("Semua", "All")) },
                            )
                            userCategories.forEach { c ->
                                FilterChip(
                                    selected = category == c.id,
                                    onClick = { category = if (category == c.id) null else c.id },
                                    label = { Text(c.name) },
                                )
                            }
                            FilterChip(
                                selected = category == Category.UNCATEGORIZED_ID,
                                onClick = {
                                    category = if (category == Category.UNCATEGORIZED_ID) null else Category.UNCATEGORIZED_ID
                                },
                                label = { Text(homeText("Tanpa kategori", "Uncategorized")) },
                            )
                        }
                    }

                    SectionTitle(
                        if (picked.isEmpty()) "Genre" else homeText("Genre (${picked.size} dipilih)", "Genre (${picked.size} selected)"),
                    )
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        label = { Text(homeText("Cari genre", "Search genre")) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        visibleGenres.forEach { genre ->
                            val n = genreCounts[genre]
                            FilterChip(
                                selected = genre in picked,
                                onClick = { picked = if (genre in picked) picked - genre else picked + genre },
                                label = { Text(if (n != null) "$genre ($n)" else genre) },
                            )
                        }
                    }
                    if (visibleGenres.isEmpty()) {
                        Text(
                            homeText(
                                "Belum ada genre. Genre muncul setelah komik pustakamu pernah dibuka.",
                                "No genres yet. Genres appear once your library comics have been opened.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) { Text(homeText("Batal", "Cancel")) }
                    Button(
                        onClick = { onApply(pickedSort, LibraryFilters(category, picked, unreadOnly)) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            if (count > 0) homeText("Terapkan ($count)", "Apply ($count)") else homeText("Terapkan", "Apply"),
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Bendera datar (digambar, bukan emoji)
// ---------------------------------------------------------------------------

@Composable
private fun FlagBadge(region: ComicRegion, modifier: Modifier = Modifier, width: Dp = 22.dp) {
    val shape = RoundedCornerShape(3.dp)
    Canvas(
        modifier = modifier
            .size(width = width, height = width * 2 / 3)
            .clip(shape)
            .border(0.75.dp, Color.Black.copy(alpha = 0.3f), shape),
    ) {
        when (region) {
            ComicRegion.INDONESIA -> drawIndonesia()
            ComicRegion.JAPAN -> drawJapan()
            ComicRegion.CHINA -> drawChina()
            ComicRegion.KOREA -> drawKorea()
        }
    }
}

private fun DrawScope.drawIndonesia() {
    drawRect(Color(0xFFE70011), size = Size(size.width, size.height / 2))
    drawRect(Color.White, topLeft = Offset(0f, size.height / 2), size = Size(size.width, size.height / 2))
}

private fun DrawScope.drawJapan() {
    drawRect(Color.White)
    drawCircle(Color(0xFFBC002D), radius = size.height * 0.3f, center = Offset(size.width / 2, size.height / 2))
}

private fun DrawScope.drawStar(center: Offset, outer: Float, pointAngle: Float, color: Color) {
    val inner = outer * 0.382f
    val path = Path()
    for (i in 0 until 10) {
        val radius = if (i % 2 == 0) outer else inner
        val angle = pointAngle + i * PI.toFloat() / 5f
        val x = center.x + radius * cos(angle)
        val y = center.y + radius * sin(angle)
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, color)
}

private fun DrawScope.drawChina() {
    val u = size.width / 30f
    val yellow = Color(0xFFFFDE00)
    drawRect(Color(0xFFDE2910))
    val big = Offset(5 * u, 5 * u)
    drawStar(big, 3 * u, -PI.toFloat() / 2f, yellow)
    listOf(Offset(10 * u, 2 * u), Offset(12 * u, 4 * u), Offset(12 * u, 7 * u), Offset(10 * u, 9 * u)).forEach { p ->
        val toBig = atan2(big.y - p.y, big.x - p.x)
        drawStar(p, 1 * u, toBig, yellow)
    }
}

private fun DrawScope.drawKorea() {
    val w = size.width
    val h = size.height
    val red = Color(0xFFCD2E3A)
    val blue = Color(0xFF0047A0)
    val black = Color.Black
    drawRect(Color.White)

    val c = Offset(w / 2, h / 2)
    val r = h / 4
    rotate(degrees = -33.7f, pivot = c) {
        drawArc(red, 180f, 180f, true, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r))
        drawArc(blue, 0f, 180f, true, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r))
        drawCircle(red, r / 2, Offset(c.x - r / 2, c.y))
        drawCircle(blue, r / 2, Offset(c.x + r / 2, c.y))
    }

    // Empat trigram di sudut. Semua pola simetris, jadi arah susunan tidak berpengaruh.
    val dx = 0.28f * w
    val dy = dx * h / w
    val t = 0.06f * h
    val g = 0.05f * h
    val len = 0.28f * h
    val gap = 0.07f * h

    fun trigram(center: Offset, degrees: Float, broken: List<Boolean>) {
        rotate(degrees = degrees, pivot = center) {
            broken.forEachIndexed { i, isBroken ->
                val x = center.x + (i - 1) * (t + g) - t / 2
                if (isBroken) {
                    val part = (len - gap) / 2
                    drawRect(black, Offset(x, center.y - len / 2), Size(t, part))
                    drawRect(black, Offset(x, center.y + gap / 2), Size(t, part))
                } else {
                    drawRect(black, Offset(x, center.y - len / 2), Size(t, len))
                }
            }
        }
    }
    trigram(Offset(c.x - dx, c.y - dy), 33.7f, listOf(false, false, false)) // kiri atas: tiga garis penuh
    trigram(Offset(c.x + dx, c.y + dy), 33.7f, listOf(true, true, true)) // kanan bawah: tiga garis putus
    trigram(Offset(c.x + dx, c.y - dy), -33.7f, listOf(true, false, true)) // kanan atas
    trigram(Offset(c.x - dx, c.y + dy), -33.7f, listOf(false, true, false)) // kiri bawah
}

// ---------------------------------------------------------------------------
// UI
// ---------------------------------------------------------------------------

@Composable
fun HomeFeedContent() {
    val navigator = LocalNavigator.currentOrThrow
    val viewModel = metroViewModel<HomeFeedViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val prefs = viewModel.libraryPreferences
    val columns by prefs.homeColumns.collectAsState()
    val showChapter by prefs.homeShowChapter.collectAsState()
    val showGenres by prefs.homeShowGenres.collectAsState()
    val showFlag by prefs.homeShowFlag.collectAsState()
    val showLang by prefs.homeShowLang.collectAsState()
    val showDetails = showChapter || showGenres || showFlag
    val mergeDup by prefs.homeMergeDuplicates.collectAsState()
    val listType by prefs.homeListType.collectAsState()
    val titleLang by prefs.homeTitleLanguage.collectAsState()
    val hdCovers by prefs.homeHdCovers.collectAsState()
    val hideAdult by prefs.homeHideAdult.collectAsState()
    val markLibrary by prefs.homeMarkLibrary.collectAsState()
    val useExtInfo by prefs.homeExternalInfo.collectAsState()
    val useExtCover by prefs.homeExternalCover.collectAsState()
    val libraryMode = listType == "library"
    val latestWindowHours by prefs.homeLatestWindowHours.collectAsState()
    val librarySort by viewModel.librarySort.collectAsState()

    // null = kotak pencarian tertutup; tetap terbuka kalau tab dibuka lagi saat sedang mencari
    var searchText by remember { mutableStateOf<String?>(state.query.ifEmpty { null }) }
    var pickerOpen by remember { mutableStateOf(false) }
    var filterOpen by remember { mutableStateOf(false) }
    var libraryFilterOpen by remember { mutableStateOf(false) }
    var chosenGroup by remember { mutableStateOf<HomeFeedViewModel.Group?>(null) }

    val filters = state.filters
    val sortByLatest = listType == "latest" && state.query.isEmpty()
    val presented by produceState(
        Presented(emptyList(), emptyList(), 0, 0),
        state, mergeDup, titleLang, hideAdult, sortByLatest, libraryMode, latestWindowHours, useExtInfo, useExtCover,
    ) {
        // Banyak perubahan beruntun (hasil sumber, info komik) digabung jadi satu kali hitung
        if (value.shown.isNotEmpty()) delay(if (sortByLatest) 250L else 80L)
        value = withContext(Dispatchers.Default) {
            if (libraryMode) return@withContext Presented(emptyList(), emptyList(), 0, 0)
            val views = state.views(mergeDup, titleLang, sortByLatest, useExtInfo, useExtCover)
            val now = System.currentTimeMillis()
            val maxAge = if (sortByLatest && latestWindowHours > 0) latestWindowHours * 3_600_000L else 0L
            val base = views.filter { v ->
                v.matches(filters) && !(hideAdult && v.isAdult()) &&
                    (maxAge == 0L || v.latestAt == 0L || now - v.latestAt <= maxAge)
            }
            val list = when {
                // Pencarian: hanya yang judulnya cocok, yang paling relevan di atas
                state.query.isNotEmpty() -> base
                    .mapNotNull { v -> searchScore(v, state.query)?.let { score -> v to score } }
                    .sortedBy { it.second }
                    .map { it.first }
                // Terbaru: update chapter paling baru di atas (2 menit di atas 20 menit, di atas 1 jam)
                sortByLatest -> base.sortedByDescending { it.sortAt }
                else -> base
            }
            Presented(
                shown = list,
                rows = if (sortByLatest) buildLatestRows(list, now) else list.map { FeedRow.Card(it) },
                waiting = if (filters.needsDetails) views.count { !it.serverOk && !it.loaded && it.pending } else 0,
                sortWaiting = if (sortByLatest) list.take(30).count { it.latestAt == 0L && it.chapterPending } else 0,
            )
        }
    }
    val shown = presented.shown
    val rows = presented.rows
    val waiting = presented.waiting
    val sortWaiting = presented.sortWaiting
    val statusText = when {
        waiting > 0 -> "Memeriksa genre dan asal komik... ($waiting lagi)"
        sortWaiting > 0 -> "Mengurutkan dari update terbaru... ($sortWaiting lagi)"
        else -> null
    }

    // Filter aktif: untuk komik yang tidak disaring server sumber, ambil genre/asalnya saja
    // (tanpa daftar chapter, jadi dua kali lebih ringan) dan secara paralel.
    LaunchedEffect(filters, state.groups.size, state.serverSources) {
        if (filters.needsDetails) {
            val entries = state.groups
                .filter { g -> g.entries.none { it.source.id in state.serverSources } }
                .flatMap { it.entries }
            viewModel.ensureDetails(entries, withChapters = false)
        }
    }

    // Gulir: muat halaman berikutnya otomatis saat mendekati ujung, dan unduh sampul berikutnya lebih dulu
    val gridState = rememberLazyGridState()
    val context = LocalContext.current
    val indexByKey = remember(shown) { shown.withIndex().associate { (i, v) -> v.group.key to i } }
    val loadAhead = columns.coerceIn(2, 4) * 4
    LaunchedEffect(gridState, shown, state.loading, state.hasNext, state.page, waiting, hdCovers, libraryMode) {
        if (libraryMode) return@LaunchedEffect
        snapshotFlow {
            gridState.layoutInfo.visibleItemsInfo.maxOfOrNull { indexByKey[it.key] ?: -1 } ?: -1
        }.distinctUntilChanged().collect { last ->
            val from = (last + 1).coerceAtLeast(0)
            shown.subList(from.coerceAtMost(shown.size), (from + PREFETCH_AHEAD).coerceAtMost(shown.size))
                .forEach { prefetchCover(context, it.group.cover, hdCovers, it.coverUrl) }
            if (!state.loading && waiting == 0 && state.hasNext.isNotEmpty() &&
                state.page < MAX_AUTO_PAGES && last >= shown.size - loadAhead
            ) {
                viewModel.loadMore()
            }
        }
    }

    // "Terbaru" butuh waktu update chapter, penggabungan judul butuh judul alternatif. Diambil hanya
    // untuk komik di sekitar posisi gulir (bukan semuanya), supaya ringan tapi tetap siap saat digulir.
    val lastVisible by remember { derivedStateOf { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 } }
    val windowBucket = (lastVisible + 1) / 12
    LaunchedEffect(state.groups.size, mergeDup, sortByLatest, windowBucket, libraryMode) {
        if (libraryMode) return@LaunchedEffect
        if (sortByLatest) {
            // Daftar tiap sumber sudah urut terbaru: cukup ambil chapter beberapa komik teratas dari
            // tiap sumber (selang-seling, yang paling atas lebih dulu), sisanya diperkirakan.
            val perSource = 10 + windowBucket * 4
            val entries = ArrayList<HomeFeedViewModel.Entry>()
            for (i in 0 until perSource) {
                for (src in state.allSources) {
                    val manga = state.results[src.id]?.getOrNull(i) ?: continue
                    entries += HomeFeedViewModel.Entry(src, manga)
                }
            }
            viewModel.ensureDetails(entries, withChapters = true)
        } else if (mergeDup) {
            val window = maxOf(60, (windowBucket + 1) * 12 + 48)
            viewModel.ensureDetails(state.groups.take(window).flatMap { it.entries }, withChapters = false)
        }
    }

    Scaffold(
        topBar = { scrollBehavior ->
            SearchToolbar(
                searchQuery = searchText,
                onChangeSearchQuery = {
                    searchText = it
                    if (it == null) viewModel.setQuery("")
                },
                titleContent = { AppBarTitle(homeLabel()) },
                placeholderText = if (libraryMode) {
                    homeText("Cari di pustaka...", "Search library...")
                } else {
                    homeText("Cari komik di semua sumber...", "Search comics in all sources...")
                },
                onSearch = { viewModel.setQuery(it) },
                actions = {
                    if (!libraryMode) {
                        IconButton(onClick = { pickerOpen = true }) {
                            BadgedBox(
                                badge = {
                                    if (state.selectedCount < state.allSources.size) {
                                        Badge { Text("${state.selectedCount}") }
                                    }
                                },
                            ) {
                                Icon(
                                    imageVector = MaterialSymbols.Rounded.TravelExplore,
                                    contentDescription = homeText("Sumber", "Sources"),
                                )
                            }
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        floatingActionButton = {
            val activeCount = if (libraryMode) state.libraryFilters.activeCount else filters.activeCount
            FloatingActionButton(
                onClick = { if (libraryMode) libraryFilterOpen = true else filterOpen = true },
            ) {
                BadgedBox(
                    badge = {
                        if (activeCount > 0) Badge { Text("$activeCount") }
                    },
                ) {
                    Icon(imageVector = MaterialSymbols.Rounded.FilterList, contentDescription = "Filter")
                }
            }
        },
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = contentPadding.calculateTopPadding()),
        ) {
            ModeBar(
                current = listType,
                loading = state.loading && !libraryMode,
                onChange = { prefs.homeListType.set(it) },
            )
            Box(modifier = Modifier.weight(1f)) {
                if (libraryMode) {
                    LibraryGrid(
                        items = state.library,
                        query = searchText.orEmpty(),
                        sort = librarySort,
                        filters = state.libraryFilters,
                        columns = columns.coerceIn(2, 4),
                        bottomPadding = contentPadding.calculateBottomPadding() + 96.dp,
                        showFlag = showFlag,
                        onOpen = { navigator.push(MangaScreen(it)) },
                    )
                } else {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(columns.coerceIn(2, 4)),
                        contentPadding = PaddingValues(
                            start = 12.dp,
                            end = 12.dp,
                            top = 4.dp,
                            bottom = contentPadding.calculateBottomPadding() + 96.dp,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        if (statusText != null) {
                            item(key = "status", span = { GridItemSpan(maxLineSpan) }) {
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 2.dp),
                                )
                            }
                        }
                        if (!state.loading && waiting == 0 && shown.isEmpty()) {
                            item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                                Text(
                                    text = when {
                                        state.selectedCount == 0 -> "Belum ada sumber dipilih. Ketuk ikon sumber di kanan atas."
                                        state.query.isNotEmpty() -> "Tidak ada hasil untuk \"${state.query}\"."
                                        filters.activeCount > 0 -> "Tidak ada komik yang cocok dengan filter."
                                        else -> "Tidak ada komik yang berhasil dimuat."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                        }
                        items(
                            rows,
                            key = { row ->
                                when (row) {
                                    is FeedRow.Header -> "\u00A7h${row.bucket}"
                                    is FeedRow.Card -> row.view.group.key
                                }
                            },
                            span = { row ->
                                if (row is FeedRow.Header) GridItemSpan(maxLineSpan) else GridItemSpan(1)
                            },
                            contentType = { row -> if (row is FeedRow.Header) "header" else "comic" },
                        ) { row ->
                            when (row) {
                                is FeedRow.Header -> SectionHeader(row.bucket)
                                is FeedRow.Card -> {
                                    val view = row.view
                                    val group = view.group
                                    LaunchedEffect(group.key, group.entries.size, showChapter, showDetails) {
                                        if (showDetails) viewModel.ensureDetails(group.entries, withChapters = showChapter)
                                    }
                                    // Cari info dan sampul di AniList dkk (kalau tidak ketemu, tetap data sumber)
                                    LaunchedEffect(group.key, useExtInfo, useExtCover) {
                                        if (useExtInfo || useExtCover) {
                                            delay(350) // lewati kartu yang hanya lewat saat digulir cepat
                                            viewModel.ensureExternal(group)
                                        }
                                    }
                                    ComicCard(
                                        view = view,
                                        hdCovers = hdCovers,
                                        showChapter = showChapter,
                                        showGenres = showGenres,
                                        showFlag = showFlag,
                                        showLang = showLang,
                                        markLibrary = markLibrary,
                                        onClick = {
                                            if (group.entries.size == 1) {
                                                navigator.push(MangaScreen(group.entries.first().manga.id))
                                            } else {
                                                chosenGroup = group
                                            }
                                        },
                                    )
                                }
                            }
                        }
                        if (state.failed.isNotEmpty() && !state.loading) {
                            item(key = "failed", span = { GridItemSpan(maxLineSpan) }) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "${state.failed.size} sumber gagal dimuat",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(start = 2.dp),
                                    )
                                    TextButton(onClick = viewModel::reload) { Text("Coba lagi") }
                                }
                            }
                        }
                        if (state.loading && shown.isNotEmpty()) {
                            item(key = "more_loading", span = { GridItemSpan(maxLineSpan) }) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                                }
                            }
                        }
                        // Otomatis sampai batas halaman; setelah itu pakai tombol supaya memori tetap ringan
                        if (!state.loading && state.hasNext.isNotEmpty() && state.page >= MAX_AUTO_PAGES) {
                            item(key = "more", span = { GridItemSpan(maxLineSpan) }) {
                                Button(
                                    onClick = viewModel::loadMore,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(8.dp),
                                ) {
                                    Text("Muat lebih banyak")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (pickerOpen) {
        SourcePickerDialog(
            sources = state.allSources,
            excluded = state.excluded,
            onDismiss = { pickerOpen = false },
            onConfirm = {
                pickerOpen = false
                viewModel.setExcluded(it)
            },
        )
    }

    if (filterOpen) {
        val genreOptions = (BaseGenres + state.genreCatalog + state.details.values.flatMap { it.genres } + filters.genres)
            .distinct()
            .sortedWith(String.CASE_INSENSITIVE_ORDER)
        FilterScreen(
            filters = filters,
            languages = state.allSources.map { it.lang }.distinct().sorted(),
            genres = genreOptions,
            sourceGenres = state.genreCatalog,
            onDismiss = { filterOpen = false },
            onApply = {
                filterOpen = false
                viewModel.setFilters(it)
            },
        )
    }

    if (libraryFilterOpen) {
        val genreCounts = remember(state.library) {
            state.library
                .flatMap { cleanGenres(it.manga.genre.orEmpty()) }
                .groupingBy { it }
                .eachCount()
        }
        LibraryFilterScreen(
            sort = librarySort,
            filters = state.libraryFilters,
            categories = state.categories,
            genreCounts = genreCounts,
            onDismiss = { libraryFilterOpen = false },
            onApply = { newSort, newFilters ->
                libraryFilterOpen = false
                viewModel.librarySort.set(newSort)
                viewModel.setLibraryFilters(newFilters)
            },
        )
    }

    chosenGroup?.let { group ->
        AlertDialog(
            onDismissRequest = { chosenGroup = null },
            title = { Text(group.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    Text("Buka dari sumber:", style = MaterialTheme.typography.bodySmall)
                    group.entries.forEach { entry ->
                        val info = state.details[entry.manga.id]?.chapterLabel
                        TextButton(
                            onClick = {
                                chosenGroup = null
                                navigator.push(MangaScreen(entry.manga.id))
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            val sub = languageName(entry.source.lang)
                            Text(
                                buildString {
                                    append(entry.source.name)
                                    append(" ($sub)")
                                    if (info != null) append(" · $info")
                                },
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { chosenGroup = null }) { Text("Batal") } },
        )
    }
}

@Composable
private fun SourcePickerDialog(
    sources: List<CatalogueSource>,
    excluded: Set<String>,
    onDismiss: () -> Unit,
    onConfirm: (Set<String>) -> Unit,
) {
    val allIds = sources.map { it.id.toString() }.toSet()
    var checked by remember { mutableStateOf(allIds - excluded) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pilih sumber") },
        text = {
            Column {
                Row {
                    TextButton(onClick = { checked = allIds }) { Text("Semua") }
                    TextButton(onClick = { checked = emptySet() }) { Text("Kosongkan") }
                }
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(sources, key = { it.id }) { source ->
                        val id = source.id.toString()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { checked = if (id in checked) checked - id else checked + id }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = id in checked, onCheckedChange = null)
                            Text(
                                "${source.name} (${languageName(source.lang)})",
                                Modifier.padding(start = 8.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(allIds - checked) }) { Text("Terapkan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
    )
}

@Composable
private fun FilterScreen(
    filters: HomeFilters,
    languages: List<String>,
    genres: List<String>,
    sourceGenres: Set<String>,
    onDismiss: () -> Unit,
    onApply: (HomeFilters) -> Unit,
) {
    var region by remember { mutableStateOf(filters.region) }
    var lang by remember { mutableStateOf(filters.lang) }
    var picked by remember { mutableStateOf(filters.genres) }
    var query by remember { mutableStateOf("") }

    val count = (if (region != null) 1 else 0) + (if (lang != null) 1 else 0) + picked.size
    val visibleGenres = genres.filter { query.isBlank() || it.contains(query.trim(), ignoreCase = true) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Filter",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            region = null
                            lang = null
                            picked = emptySet()
                        },
                    ) { Text("Reset") }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                ) {
                    SectionTitle("Asal komik")
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        FilterChip(
                            selected = region == null,
                            onClick = { region = null },
                            label = { Text("Semua") },
                        )
                        ComicRegion.entries.forEach { r ->
                            FilterChip(
                                selected = region == r,
                                onClick = { region = if (region == r) null else r },
                                label = { Text(r.label) },
                                leadingIcon = { FlagBadge(r, width = 22.dp) },
                            )
                        }
                    }

                    SectionTitle("Bahasa terjemahan (sub)")
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        FilterChip(
                            selected = lang == null,
                            onClick = { lang = null },
                            label = { Text("Semua") },
                        )
                        languages.forEach { code ->
                            FilterChip(
                                selected = lang == code,
                                onClick = { lang = if (lang == code) null else code },
                                label = { Text(languageName(code)) },
                            )
                        }
                    }

                    SectionTitle(if (picked.isEmpty()) "Genre" else "Genre (${picked.size} dipilih)")
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        label = { Text("Cari genre") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = "Genre bertanda * didukung langsung oleh sumbermu (lebih cepat dan lengkap).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        visibleGenres.forEach { genre ->
                            FilterChip(
                                selected = genre in picked,
                                onClick = { picked = if (genre in picked) picked - genre else picked + genre },
                                label = { Text(if (genre in sourceGenres) "$genre *" else genre) },
                            )
                        }
                    }
                    if (visibleGenres.isEmpty()) {
                        Text("Tidak ada genre yang cocok.", style = MaterialTheme.typography.bodySmall)
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) { Text("Batal") }
                    Button(
                        onClick = { onApply(HomeFilters(region, lang, picked)) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(if (count > 0) "Terapkan ($count)" else "Terapkan")
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
    )
}

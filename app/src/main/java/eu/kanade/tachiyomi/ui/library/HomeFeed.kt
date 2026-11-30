package eu.kanade.tachiyomi.ui.library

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalConfiguration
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
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.domain.manga.model.toSManga
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.presentation.components.AppBarTitle
import eu.kanade.presentation.components.SearchToolbar
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import mihon.domain.manga.model.toDomainManga
import org.json.JSONArray
import org.json.JSONObject
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.util.collectAsState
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
data class ComicDetail(
    val genres: List<String>,
    val region: ComicRegion?,
    val chapterLabel: String?,
    val chapterNumber: Float,
    val uploadedAt: Long,
    val fetchedAt: Long,
    /** 0 = chapter belum pernah diambil */
    val chapterAt: Long,
)

private const val CHAPTER_TTL = 3L * 60 * 60 * 1000 // chapter dianggap basi setelah 3 jam
private const val MAX_CACHE = 1500
private const val DETAIL_CONCURRENCY = 8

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
        minutes < 60L -> "$minutes menit"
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
            )
        }
        out
    } catch (e: Exception) {
        emptyMap()
    }
}

// ---------------------------------------------------------------------------
// Filter dari sumber (genre/tipe langsung dari server sumber, jauh lebih cepat)
// ---------------------------------------------------------------------------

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
    ) {
        val selectedCount: Int get() = allSources.count { it.id.toString() !in excluded }
    }

    // Menyimpan sumber yang TIDAK dicentang, jadi sumber baru otomatis ikut tampil
    private val excludedPref = preferenceStore.getStringSet("home_feed_excluded_sources", emptySet())
    private val cachePref = preferenceStore.getString("home_feed_detail_cache", "")

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private var job: Job? = null
    private var flushJob: Job? = null
    private var saveJob: Job? = null

    private val detailMap = ConcurrentHashMap<Long, ComicDetail>()
    private val inFlight = ConcurrentHashMap.newKeySet<Long>()
    private val chapterWanted = ConcurrentHashMap.newKeySet<Long>()
    private val detailGate = Semaphore(DETAIL_CONCURRENCY)

    init {
        // Pantau daftar sumber: ekstensi yang baru dipasang langsung ikut tampil
        viewModelScope.launch(Dispatchers.IO) {
            detailMap.putAll(decodeCache(cachePref.get()))
            _state.update { it.copy(details = detailMap.toMap()) }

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
        // Pengaturan berubah di layar Pengaturan: muat ulang / susun ulang daftar
        viewModelScope.launch {
            libraryPreferences.homeListType.changes().drop(1).collect { reload() }
        }
        viewModelScope.launch {
            libraryPreferences.homeItemsPerSource.changes().drop(1).collect { reload() }
        }
        viewModelScope.launch {
            libraryPreferences.homeMergeDuplicates.changes().drop(1).collect {
                _state.update { s -> s.regroup() }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        cachePref.set(encodeCache(detailMap.toMap()))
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

    fun setFilters(filters: HomeFilters) {
        val old = _state.value.filters
        _state.update { it.copy(filters = filters) }
        // Genre dan asal disaring oleh server sumber, jadi daftar perlu dimuat ulang
        if (old.region != filters.region || old.genres != filters.genres) reload()
    }

    fun reload() {
        job?.cancel()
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
        if (s.loading) return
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
        val latest = libraryPreferences.homeListType.get() == "latest"
        val limit = libraryPreferences.homeItemsPerSource.get()
        job = viewModelScope.launch(Dispatchers.IO) {
            coroutineScope {
                targets.map { src ->
                    async {
                        try {
                            val serverFilters = if (filters.needsDetails) SourceFilters.build(src, filters) else null
                            val result = when {
                                query.isNotEmpty() -> src.getSearchManga(page, query, serverFilters ?: src.getFilterList())
                                serverFilters != null -> src.getSearchManga(page, "", serverFilters)
                                latest && src.supportsLatest -> src.getLatestUpdates(page)
                                else -> src.getPopularManga(page)
                            }
                            // Satu transaksi database untuk semua komik sumber ini
                            val mangas = networkToLocalManga(
                                result.mangas.take(limit).map { it.toDomainManga(src.id) },
                            )
                            _state.update { s ->
                                val merged = (s.results[src.id].orEmpty() + mangas).distinctBy { it.id }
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
                if (dbTags.isNotEmpty()) {
                    detail = ComicDetail(cleanGenres(dbTags), detectRegion(dbTags), null, -1f, 0L, now, 0L)
                    detailMap[id] = detail
                    scheduleFlush()
                }
            }
            val needMeta = detail == null
            if (needMeta || (withChapters && chapterStale(detail, now))) launchFetch(entry)
        }
    }

    private fun chapterStale(detail: ComicDetail?, now: Long): Boolean =
        detail == null || detail.chapterAt == 0L || now - detail.chapterAt > CHAPTER_TTL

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
                        detail = detail.copy(genres = cleanGenres(tags), region = detectRegion(tags), fetchedAt = now)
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
                            uploadedAt = best?.date_upload ?: 0L,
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
    private fun scheduleFlush() {
        if (flushJob?.isActive == true) return
        flushJob = viewModelScope.launch(Dispatchers.Default) {
            delay(300)
            _state.update { it.copy(details = detailMap.toMap()) }
            scheduleSave()
        }
    }

    private fun scheduleSave() {
        if (saveJob?.isActive == true) return
        saveJob = viewModelScope.launch(Dispatchers.IO) {
            delay(4_000)
            cachePref.set(encodeCache(detailMap.toMap()))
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
    val region: ComicRegion?,
    val genres: List<String>,
    val chapter: String?,
    val loaded: Boolean,
    val pending: Boolean,
    val chapterPending: Boolean,
    val serverOk: Boolean,
    val langs: List<String>,
)

private fun HomeFeedViewModel.State.views(): List<GroupView> = groups.map { group ->
    val infos = group.entries.mapNotNull { details[it.manga.id] }
    val best = infos
        .filter { it.chapterLabel != null }
        .maxWithOrNull(compareBy<ComicDetail>({ it.chapterNumber }, { it.uploadedAt }))
    val chapter = best?.let { b ->
        val ago = timeAgo(b.uploadedAt)
        if (ago != null) "${b.chapterLabel} · $ago" else b.chapterLabel
    }
    val anyAlive = group.entries.any { it.manga.id !in detailFailed }
    GroupView(
        group = group,
        region = infos.firstNotNullOfOrNull { it.region },
        genres = infos.flatMap { it.genres }.distinct(),
        chapter = chapter,
        loaded = infos.isNotEmpty(),
        pending = infos.isEmpty() && anyAlive,
        chapterPending = infos.none { it.chapterAt > 0L } && anyAlive,
        serverOk = group.entries.any { it.source.id in serverSources },
        langs = group.entries.map { it.source.lang }.distinct(),
    )
}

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
// Bendera datar (digambar, bukan emoji)
// ---------------------------------------------------------------------------

@Composable
private fun FlagBadge(region: ComicRegion, modifier: Modifier = Modifier, width: Dp = 30.dp) {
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

    // null = kotak pencarian tertutup; tetap terbuka kalau tab dibuka lagi saat sedang mencari
    var searchText by remember { mutableStateOf<String?>(state.query.ifEmpty { null }) }
    var pickerOpen by remember { mutableStateOf(false) }
    var filterOpen by remember { mutableStateOf(false) }
    var chosenGroup by remember { mutableStateOf<HomeFeedViewModel.Group?>(null) }

    val filters = state.filters
    val views = remember(state) { state.views() }
    val shown = remember(views, filters) { views.filter { it.matches(filters) } }
    val waiting = if (filters.needsDetails) views.count { !it.serverOk && !it.loaded && it.pending } else 0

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

    Scaffold(
        topBar = { scrollBehavior ->
            SearchToolbar(
                searchQuery = searchText,
                onChangeSearchQuery = {
                    searchText = it
                    if (it == null) viewModel.setQuery("")
                },
                titleContent = { AppBarTitle(homeLabel()) },
                placeholderText = homeText("Cari komik di semua sumber...", "Search comics in all sources..."),
                onSearch = { viewModel.setQuery(it) },
                actions = {
                    TextButton(onClick = { filterOpen = true }) {
                        Text(if (filters.activeCount > 0) "Filter (${filters.activeCount})" else "Filter")
                    }
                    TextButton(onClick = { pickerOpen = true }) {
                        Text("Sumber ${state.selectedCount}/${state.allSources.size}")
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { contentPadding ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns.coerceIn(2, 4)),
            contentPadding = PaddingValues(
                start = 8.dp,
                end = 8.dp,
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 8.dp,
            ),
        ) {
            if (state.loading || waiting > 0) {
                item(key = "loading", span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        if (waiting > 0) {
                            Text(
                                text = "Memeriksa genre dan asal komik... ($waiting lagi)",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(8.dp),
                            )
                        }
                    }
                }
            }
            if (!state.loading && waiting == 0 && shown.isEmpty()) {
                item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        text = when {
                            state.selectedCount == 0 -> "Belum ada sumber dipilih. Ketuk \"Sumber\" di kanan atas."
                            state.query.isNotEmpty() -> "Tidak ada hasil untuk \"${state.query}\"."
                            filters.activeCount > 0 -> "Tidak ada komik yang cocok dengan filter."
                            else -> "Tidak ada komik yang berhasil dimuat."
                        },
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            items(shown, key = { it.group.key }) { view ->
                val group = view.group
                LaunchedEffect(group.key, group.entries.size, showChapter, showDetails) {
                    if (showDetails) viewModel.ensureDetails(group.entries, withChapters = showChapter)
                }
                Column(
                    modifier = Modifier
                        .padding(4.dp)
                        .clickable {
                            if (group.entries.size == 1) {
                                navigator.push(MangaScreen(group.entries.first().manga.id))
                            } else {
                                chosenGroup = group
                            }
                        },
                ) {
                    Box {
                        MangaCover.Book(
                            data = group.cover.asMangaCover(),
                            modifier = Modifier.fillMaxWidth(),
                            contentDescription = group.title,
                        )
                        if (group.entries.size > 1) {
                            Text(
                                text = "${group.entries.size} sumber",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(6.dp)
                                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                        // Bahasa terjemahan
                        if (showLang) {
                            Text(
                                text = view.langs.joinToString("/") { shortLang(it) },
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(6.dp)
                                    .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(4.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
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
                    Text(
                        text = group.title,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    val subtitle = when {
                        !showChapter -> ""
                        view.chapter != null -> view.chapter
                        view.chapterPending -> "Memuat..."
                        else -> ""
                    }
                    if (subtitle.isNotEmpty()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (showGenres && view.genres.isNotEmpty()) {
                        Text(
                            text = view.genres.take(3).joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (state.failed.isNotEmpty() && !state.loading) {
                item(key = "failed", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        text = "${state.failed.size} sumber gagal dimuat",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(8.dp),
                    )
                }
            }
            if (!state.loading && state.hasNext.isNotEmpty()) {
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

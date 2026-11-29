package eu.kanade.tachiyomi.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import mihon.domain.manga.model.toDomainManga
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

// ---------------------------------------------------------------------------
// Model data
// ---------------------------------------------------------------------------

/** Asal komik. Bendera dipakai sebagai lencana di sampul. */
enum class ComicRegion(val label: String, val flag: String) {
    KOREA("Manhwa (Korea)", "\uD83C\uDDF0\uD83C\uDDF7"),
    JAPAN("Manga (Jepang)", "\uD83C\uDDEF\uD83C\uDDF5"),
    CHINA("Manhua (China)", "\uD83C\uDDE8\uD83C\uDDF3"),
    INDONESIA("Komik Indonesia", "\uD83C\uDDEE\uD83C\uDDE9"),
}

data class HomeFilters(
    val region: ComicRegion? = null,
    val lang: String? = null,
    val genres: Set<String> = emptySet(),
) {
    val needsDetails: Boolean get() = region != null || genres.isNotEmpty()
    val activeCount: Int get() = (if (region != null) 1 else 0) + (if (lang != null) 1 else 0) + genres.size
}

/** Info tambahan satu komik di satu sumber, diambil saat komik terlihat di layar. */
data class ComicDetail(
    val genres: List<String>,
    val region: ComicRegion?,
    val chapterLabel: String?,
    val chapterNumber: Float,
    val uploadedAt: Long,
)

/** Pilih teks sesuai bahasa aplikasi: Indonesia atau Inggris. */
@Composable
fun homeText(id: String, en: String): String {
    val language = LocalConfiguration.current.locales[0].language
    return if (language == "in" || language == "id") id else en
}

private val NonAlphanumeric = Regex("[^\\p{L}\\p{N}]+")

private fun normalizeTitle(title: String): String {
    val key = title.lowercase().replace(NonAlphanumeric, "")
    return key.ifEmpty { title.lowercase() }
}

// Tag jenis komik: dipakai untuk menentukan asal, bukan ditampilkan sebagai genre
private val TypeTags = setOf(
    "manhwa", "manhua", "manga", "webtoon", "donghua", "komik", "comic",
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

// Samakan nama genre antar sumber (Inggris/Indonesia) jadi satu nama
private val GenreAliases = mapOf(
    "action" to "Aksi", "aksi" to "Aksi",
    "adventure" to "Petualangan", "petualangan" to "Petualangan",
    "comedy" to "Komedi", "komedi" to "Komedi",
    "drama" to "Drama",
    "fantasy" to "Fantasi", "fantasi" to "Fantasi",
    "horror" to "Horor", "horor" to "Horor",
    "romance" to "Romantis", "romantis" to "Romantis", "romansa" to "Romantis",
    "slice of life" to "Slice of Life", "kehidupan sehari-hari" to "Slice of Life",
    "sci-fi" to "Fiksi Ilmiah", "scifi" to "Fiksi Ilmiah",
    "science fiction" to "Fiksi Ilmiah", "fiksi ilmiah" to "Fiksi Ilmiah",
    "mystery" to "Misteri", "misteri" to "Misteri",
    "psychological" to "Psikologis", "psikologis" to "Psikologis",
    "martial arts" to "Seni Bela Diri", "seni bela diri" to "Seni Bela Diri",
    "school life" to "Kehidupan Sekolah", "kehidupan sekolah" to "Kehidupan Sekolah",
    "sports" to "Olahraga", "olahraga" to "Olahraga",
    "historical" to "Sejarah", "sejarah" to "Sejarah",
    "tragedy" to "Tragedi", "tragedi" to "Tragedi",
    "supernatural" to "Supernatural",
    "thriller" to "Thriller",
    "isekai" to "Isekai",
)

private fun canonicalGenre(raw: String): String {
    val key = raw.trim().lowercase()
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
    ) {
        val selectedCount: Int get() = allSources.count { it.id.toString() !in excluded }
    }

    // Menyimpan sumber yang TIDAK dicentang, jadi sumber baru otomatis ikut tampil
    private val excludedPref = preferenceStore.getStringSet("home_feed_excluded_sources", emptySet())

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private var job: Job? = null
    private val requested = ConcurrentHashMap.newKeySet<Long>()
    private val detailGate = Semaphore(4)

    init {
        // Pantau daftar sumber: ekstensi yang baru dipasang langsung ikut tampil
        viewModelScope.launch(Dispatchers.IO) {
            var first = true
            sourceManager.sources.collect { list ->
                val disabled = sourcePreferences.disabledSources.get()
                val all = list
                    .filterIsInstance<CatalogueSource>()
                    .filter { it.id.toString() !in disabled }
                    .sortedBy { it.name.lowercase() }
                val changed = all.map { it.id } != _state.value.allSources.map { it.id }
                _state.update { it.copy(allSources = all, excluded = excludedPref.get()) }
                if (first || changed) reload()
                first = false
            }
        }
    }

    init {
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

    fun setExcluded(excluded: Set<String>) {
        excludedPref.set(excluded)
        _state.update { it.copy(excluded = excluded) }
        reload()
    }

    fun setFilters(filters: HomeFilters) {
        _state.update { it.copy(filters = filters) }
    }

    fun reload() {
        job?.cancel()
        val s = _state.value
        requested.removeAll(s.detailFailed)
        val targets = s.allSources.filter { it.id.toString() !in s.excluded }
        _state.update {
            it.copy(
                results = emptyMap(),
                failed = emptySet(),
                hasNext = emptySet(),
                page = 1,
                groups = emptyList(),
                detailFailed = emptySet(),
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
        job = viewModelScope.launch(Dispatchers.IO) {
            coroutineScope {
                targets.map { src ->
                    async {
                        try {
                            val latest = libraryPreferences.homeListType.get() == "latest" && src.supportsLatest
                            val limit = libraryPreferences.homeItemsPerSource.get()
                            val result = if (latest) src.getLatestUpdates(page) else src.getPopularManga(page)
                            val mangas = result.mangas
                                .take(limit)
                                .map { networkToLocalManga(it.toDomainManga(src.id)) }
                            _state.update { s ->
                                val merged = (s.results[src.id].orEmpty() + mangas).distinctBy { it.id }
                                s.copy(
                                    results = s.results + (src.id to merged),
                                    hasNext = if (result.hasNextPage) s.hasNext + src.id else s.hasNext - src.id,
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
     * Ambil genre, asal, dan chapter terbaru. Dipanggil saat komik terlihat di layar
     * (atau untuk semua komik kalau filter asal/genre aktif). Maksimal 4 permintaan sekaligus.
     */
    fun ensureDetails(entries: List<Entry>) {
        entries.forEach { entry ->
            val id = entry.manga.id
            if (id in _state.value.details || !requested.add(id)) return@forEach
            viewModelScope.launch(Dispatchers.IO) {
                detailGate.withPermit {
                    try {
                        val update = entry.source.getMangaUpdate(
                            manga = entry.manga.toSManga(),
                            chapters = emptyList(),
                            fetchDetails = true,
                            fetchChapters = true,
                        )
                        val tags = update.manga.getGenres().orEmpty()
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
                        val detail = ComicDetail(
                            genres = tags
                                .filterNot { it.trim().lowercase() in TypeTags }
                                .map(::canonicalGenre)
                                .distinct(),
                            region = detectRegion(tags),
                            chapterLabel = label,
                            chapterNumber = best?.chapter_number ?: -1f,
                            uploadedAt = best?.date_upload ?: 0L,
                        )
                        _state.update { it.copy(details = it.details + (id to detail)) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        _state.update { it.copy(detailFailed = it.detailFailed + id) }
                    }
                }
            }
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
    GroupView(
        group = group,
        region = infos.firstNotNullOfOrNull { it.region },
        genres = infos.flatMap { it.genres }.distinct(),
        chapter = chapter,
        loaded = infos.isNotEmpty(),
        pending = infos.isEmpty() && group.entries.any { it.manga.id !in detailFailed },
        langs = group.entries.map { it.source.lang }.distinct(),
    )
}

private fun GroupView.matches(f: HomeFilters): Boolean {
    if (f.lang != null && f.lang !in langs) return false
    if (f.needsDetails) {
        if (!loaded) return false
        if (f.region != null && region != f.region) return false
        if (!genres.containsAll(f.genres)) return false
    }
    return true
}

private val RankColor = Color(0xFFFFA000)

// ---------------------------------------------------------------------------
// UI
// ---------------------------------------------------------------------------

@Composable
fun HomeFeedContent() {
    val navigator = LocalNavigator.currentOrThrow
    val viewModel = metroViewModel<HomeFeedViewModel>()
    val prefs = viewModel.libraryPreferences
    val columns by prefs.homeColumns.collectAsState()
    val showRank by prefs.homeShowRank.collectAsState()
    val showChapter by prefs.homeShowChapter.collectAsState()
    val showGenres by prefs.homeShowGenres.collectAsState()
    val showFlag by prefs.homeShowFlag.collectAsState()
    val showLang by prefs.homeShowLang.collectAsState()
    val showDetails = showChapter || showGenres || showFlag
    val state by viewModel.state.collectAsStateWithLifecycle()

    var pickerOpen by remember { mutableStateOf(false) }
    var filterOpen by remember { mutableStateOf(false) }
    var chosenGroup by remember { mutableStateOf<HomeFeedViewModel.Group?>(null) }

    val filters = state.filters
    val views = remember(state) { state.views() }
    val shown = remember(views, filters) { views.filter { it.matches(filters) } }
    val waiting = if (filters.needsDetails) views.count { it.pending } else 0

    // Kalau filter asal/genre aktif, ambil info semua komik (bukan hanya yang terlihat)
    LaunchedEffect(filters.needsDetails, state.groups.size) {
        if (filters.needsDetails) {
            viewModel.ensureDetails(state.groups.flatMap { it.entries })
        }
    }

    Scaffold(
        topBar = { scrollBehavior ->
            AppBar(
                title = homeLabel(),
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
                            filters.activeCount > 0 -> "Tidak ada komik yang cocok dengan filter."
                            else -> "Tidak ada komik yang berhasil dimuat."
                        },
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            itemsIndexed(shown, key = { _, v -> v.group.key }) { index, view ->
                val group = view.group
                LaunchedEffect(group.key, group.entries.size, showDetails) {
                    if (showDetails) viewModel.ensureDetails(group.entries)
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
                        // Bendera asal komik
                        view.region?.takeIf { showFlag }?.let { region ->
                            Text(
                                text = region.flag,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(6.dp)
                                    .background(Color.White, RoundedCornerShape(6.dp))
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.padding(top = 6.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        if (showRank) {
                            Text(
                                text = "${index + 1}",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = RankColor,
                                modifier = Modifier.padding(end = 8.dp),
                            )
                        }
                        Column {
                            Text(
                                text = group.title,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val subtitle = when {
                                !showChapter -> ""
                                view.chapter != null -> view.chapter
                                view.pending -> "Memuat..."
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
        val genreOptions = (views.flatMap { it.genres } + filters.genres)
            .distinct()
            .sortedWith(String.CASE_INSENSITIVE_ORDER)
        FilterDialog(
            filters = filters,
            languages = state.allSources.map { it.lang }.distinct().sorted(),
            genres = genreOptions,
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
private fun FilterDialog(
    filters: HomeFilters,
    languages: List<String>,
    genres: List<String>,
    onDismiss: () -> Unit,
    onApply: (HomeFilters) -> Unit,
) {
    var region by remember { mutableStateOf(filters.region) }
    var lang by remember { mutableStateOf(filters.lang) }
    var picked by remember { mutableStateOf(filters.genres) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Filter") },
        text = {
            LazyColumn(Modifier.heightIn(max = 440.dp)) {
                item { SectionTitle("Asal komik") }
                item { OptionRow("Semua", region == null) { region = null } }
                items(ComicRegion.entries.toList()) { r ->
                    OptionRow("${r.flag} ${r.label}", region == r) { region = r }
                }

                item { SectionTitle("Bahasa terjemahan (sub)") }
                item { OptionRow("Semua", lang == null) { lang = null } }
                items(languages) { code ->
                    OptionRow("${languageName(code)} (${shortLang(code)})", lang == code) { lang = code }
                }

                item { SectionTitle("Genre") }
                if (genres.isEmpty()) {
                    item {
                        Text(
                            "Genre muncul setelah info komik selesai dimuat. Gulir daftar komik dulu.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                items(genres) { genre ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { picked = if (genre in picked) picked - genre else picked + genre }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = genre in picked, onCheckedChange = null)
                        Text(genre, Modifier.padding(start = 8.dp))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(HomeFilters(region, lang, picked)) }) { Text("Terapkan") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onApply(HomeFilters()) }) { Text("Reset") }
                TextButton(onClick = onDismiss) { Text("Batal") }
            }
        },
    )
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
    )
}

@Composable
private fun OptionRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, Modifier.padding(start = 8.dp))
    }
}

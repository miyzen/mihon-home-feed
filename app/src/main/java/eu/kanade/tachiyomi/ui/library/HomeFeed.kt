package eu.kanade.tachiyomi.ui.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import mihon.domain.manga.model.toDomainManga
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.presentation.core.components.material.Scaffold

private const val ALL_SOURCES = -1L
private const val MAX_ITEMS_PER_ROW = 20

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class)
class HomeFeedViewModel(
    private val sourceManager: SourceManager,
    private val networkToLocalManga: NetworkToLocalManga,
    private val sourcePreferences: SourcePreferences,
    preferenceStore: PreferenceStore,
) : ViewModel() {

    data class Row(
        val source: CatalogueSource,
        val items: List<Manga> = emptyList(),
        val error: Boolean = false,
    )

    data class State(
        val sources: List<CatalogueSource> = emptyList(),
        val rows: List<Row> = emptyList(),
        val loading: Boolean = true,
        val selectedId: Long = ALL_SOURCES,
    )

    // Pilihan sumber disimpan dan diingat saat aplikasi dibuka lagi
    private val selectedPref = preferenceStore.getLong("home_feed_source_id", ALL_SOURCES)

    private val _state = MutableStateFlow(State(selectedId = selectedPref.get()))
    val state: StateFlow<State> = _state.asStateFlow()

    init {
        load()
    }

    fun select(id: Long) {
        selectedPref.set(id)
        _state.update { it.copy(selectedId = id) }
        load()
    }

    fun load() {
        viewModelScope.launch(Dispatchers.IO) {
            val enabledLanguages = sourcePreferences.enabledLanguages.get()
            val disabled = sourcePreferences.disabledSources.get()
            val all = sourceManager.getAll()
                .filterIsInstance<CatalogueSource>()
                .filter { it.lang in enabledLanguages && it.id.toString() !in disabled }
                .sortedBy { it.name.lowercase() }

            val selected = _state.value.selectedId
            // Kalau sumber terpilih sudah tidak ada, kembali ke "Semua sumber"
            val effective = if (selected != ALL_SOURCES && all.none { it.id == selected }) ALL_SOURCES else selected
            val targets = all.filter { effective == ALL_SOURCES || it.id == effective }

            _state.update { it.copy(sources = all, rows = emptyList(), loading = true, selectedId = effective) }

            coroutineScope {
                targets.map { src ->
                    async {
                        val row = try {
                            val page = src.getPopularManga(1)
                            val mangas = page.mangas
                                .take(MAX_ITEMS_PER_ROW)
                                .map { networkToLocalManga(it.toDomainManga(src.id)) }
                            Row(src, mangas)
                        } catch (e: Exception) {
                            Row(src, error = true)
                        }
                        _state.update { s ->
                            s.copy(rows = (s.rows + row).sortedBy { it.source.name.lowercase() })
                        }
                    }
                }.awaitAll()
            }
            _state.update { it.copy(loading = false) }
        }
    }
}

@Composable
fun HomeFeedContent() {
    val navigator = LocalNavigator.currentOrThrow
    val viewModel = metroViewModel<HomeFeedViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    var menuOpen by remember { mutableStateOf(false) }

    val label = if (state.selectedId == ALL_SOURCES) {
        "Semua sumber"
    } else {
        state.sources.find { it.id == state.selectedId }?.name ?: "Semua sumber"
    }

    Scaffold(
        topBar = { scrollBehavior ->
            AppBar(
                title = "Beranda",
                actions = {
                    Box {
                        TextButton(onClick = { menuOpen = true }) { Text(label) }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Semua sumber") },
                                onClick = {
                                    viewModel.select(ALL_SOURCES)
                                    menuOpen = false
                                },
                            )
                            state.sources.forEach { s ->
                                DropdownMenuItem(
                                    text = { Text("${s.name} (${s.lang})") },
                                    onClick = {
                                        viewModel.select(s.id)
                                        menuOpen = false
                                    },
                                )
                            }
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { contentPadding ->
        LazyColumn(contentPadding = contentPadding) {
            if (state.loading) {
                item(key = "loading") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            }
            if (!state.loading && state.rows.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = "Belum ada sumber. Pasang ekstensi dulu di menu Jelajahi.",
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            items(state.rows, key = { it.source.id }) { row ->
                Text(
                    text = row.source.name,
                    modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
                    style = MaterialTheme.typography.titleMedium,
                )
                if (row.error || row.items.isEmpty()) {
                    Text(
                        text = if (row.error) "Gagal memuat" else "Kosong",
                        modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp)) {
                        items(row.items, key = { it.id }) { manga ->
                            MangaCover.Book(
                                data = manga.asMangaCover(),
                                modifier = Modifier
                                    .width(110.dp)
                                    .padding(4.dp),
                                contentDescription = manga.title,
                                onClick = { navigator.push(MangaScreen(manga.id)) },
                            )
                        }
                    }
                }
            }
        }
    }
}

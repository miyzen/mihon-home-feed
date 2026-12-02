package eu.kanade.presentation.more.settings.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.util.fastMap
import androidx.core.content.ContextCompat
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.category.visualName
import eu.kanade.presentation.more.settings.Preference
import eu.kanade.presentation.more.settings.widget.TriStateListDialog
import eu.kanade.tachiyomi.data.library.LibraryUpdateWorker
import eu.kanade.tachiyomi.ui.category.CategoryScreen
import eu.kanade.tachiyomi.ui.library.homeLabel
import eu.kanade.tachiyomi.ui.library.homeText
import kotlinx.coroutines.launch
import mihon.app.di.appGraph
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.library.service.LibraryPreferences.Companion.DEVICE_CHARGING
import tachiyomi.domain.library.service.LibraryPreferences.Companion.DEVICE_NETWORK_NOT_METERED
import tachiyomi.domain.library.service.LibraryPreferences.Companion.DEVICE_ONLY_ON_WIFI
import tachiyomi.domain.library.service.LibraryPreferences.Companion.MANGA_HAS_UNREAD
import tachiyomi.domain.library.service.LibraryPreferences.Companion.MANGA_NON_COMPLETED
import tachiyomi.domain.library.service.LibraryPreferences.Companion.MANGA_NON_READ
import tachiyomi.domain.library.service.LibraryPreferences.Companion.MANGA_OUTSIDE_RELEASE_PERIOD
import tachiyomi.domain.library.service.LibraryPreferences.Companion.MARK_DUPLICATE_CHAPTER_READ_EXISTING
import tachiyomi.domain.library.service.LibraryPreferences.Companion.MARK_DUPLICATE_CHAPTER_READ_NEW
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState

object SettingsLibraryScreen : SearchableSettings {

    @Composable
    @ReadOnlyComposable
    override fun getTitleRes() = MR.strings.pref_category_library

    @Composable
    override fun getPreferences(): List<Preference> {
        val context = LocalContext.current
        val getCategories = remember { context.appGraph.getCategories }
        val libraryPreferences = remember { context.appGraph.libraryPreferences }
        val allCategories by getCategories.subscribe().collectAsState(initial = emptyList())

        return listOf(
            getAppearanceGroup(libraryPreferences),
            getFeedGroup(libraryPreferences),
            getGlobalUpdateGroup(allCategories, libraryPreferences),
            getBehaviorGroup(libraryPreferences),
        )
    }

    @Composable
    private fun getAppearanceGroup(libraryPreferences: LibraryPreferences): Preference.PreferenceGroup {
        return Preference.PreferenceGroup(
            title = homeText("Tampilan Beranda", "Home appearance"),
            preferenceItems = listOf(
                Preference.PreferenceItem.ListPreference(
                    preference = libraryPreferences.homeTitleLanguage,
                    entries = mapOf(
                        "id" to homeText("Indonesia", "Indonesian"),
                        "en" to homeText("Inggris", "English"),
                        "ja" to homeText("Jepang", "Japanese"),
                        "zh" to homeText("China", "Chinese"),
                        "ko" to homeText("Korea", "Korean"),
                    ),
                    title = homeText("Bahasa judul komik", "Comic title language"),
                ),
                Preference.PreferenceItem.SliderPreference(
                    preference = libraryPreferences.homeColumns,
                    title = homeText("Jumlah kolom", "Columns"),
                    valueRange = 2..4,
                ),
                Preference.PreferenceItem.SwitchPreference(
                    preference = libraryPreferences.homeExternalCover,
                    title = homeText("Sampul dari AniList dkk", "Covers from AniList and others"),
                    subtitle = homeText(
                        "Kalau komiknya ketemu di AniList, Kitsu, atau MyAnimeList, pakai sampul kualitas tinggi di sana. Kalau tidak, sampul dari sumber.",
                        "If the comic is found on AniList, Kitsu or MyAnimeList, use the high-quality cover there. Otherwise the source cover.",
                    ),
                ),
                Preference.PreferenceItem.SwitchPreference(
                    preference = libraryPreferences.homeExternalInfo,
                    title = homeText("Info dari AniList dkk", "Info from AniList and others"),
                    subtitle = homeText(
                        "Genre, asal, skor, dan judul alternatif dicari di situs info. Kalau tidak ketemu, memakai data dari sumber.",
                        "Genres, origin, score and alternative titles are looked up on info sites. If not found, the source data is used.",
                    ),
                ),
                Preference.PreferenceItem.SwitchPreference(
                    preference = libraryPreferences.homeHdCovers,
                    title = homeText("Sampul HD", "HD covers"),
                    subtitle = homeText(
                        "Coba ambil sampul ukuran penuh. Lebih tajam tapi lebih boros data.",
                        "Try to fetch full-size covers. Sharper but uses more data.",
                    ),
                ),
                Preference.PreferenceItem.SwitchPreference(
                    preference = libraryPreferences.homeShowChapter,
                    title = homeText("Tampilkan chapter terbaru", "Show latest chapter"),
                    subtitle = homeText(
                        "Butuh satu permintaan data per komik",
                        "Needs one network request per comic",
                    ),
                ),
                Preference.PreferenceItem.SwitchPreference(
                    preference = libraryPreferences.homeShowGenres,
                    title = homeText("Tampilkan genre", "Show genres"),
                ),
                Preference.PreferenceItem.SwitchPreference(
                    preference = libraryPreferences.homeShowFlag,
                    title = homeText("Tampilkan bendera asal komik", "Show origin flag"),
                ),
                Preference.PreferenceItem.SwitchPreference(
                    preference = libraryPreferences.homeShowLang,
                    title = homeText("Tampilkan bahasa terjemahan", "Show translation language"),
                ),
                Preference.PreferenceItem.SwitchPreference(
                    preference = libraryPreferences.homeMarkLibrary,
                    title = homeText("Tandai komik di pustaka", "Mark comics in library"),
                    subtitle = homeText(
                        "Ikon penanda di sampul komik yang sudah kamu simpan",
                        "A marker on the cover of comics you have saved",
                    ),
                ),
            ),
        )
    }

    @Composable
    private fun getFeedGroup(libraryPreferences: LibraryPreferences): Preference.PreferenceGroup {
        return Preference.PreferenceGroup(
            title = homeText("Daftar komik", "Comic list"),
            preferenceItems = listOf(
                Preference.PreferenceItem.SwitchPreference(
                    preference = libraryPreferences.homeMergeDuplicates,
                    title = homeText("Gabungkan komik yang sama", "Merge identical comics"),
                    subtitle = homeText(
                        "Termasuk yang judulnya beda bahasa, dicocokkan lewat judul alternatif (mis. judul Korea)",
                        "Also merges comics with titles in other languages, matched by alternative titles (e.g. Korean)",
                    ),
                ),
                Preference.PreferenceItem.SwitchPreference(
                    preference = libraryPreferences.homeHideAdult,
                    title = homeText("Sembunyikan konten dewasa", "Hide adult content"),
                    subtitle = homeText(
                        "Berdasarkan genre (Dewasa, Ecchi, Hentai, dll). Komik yang genrenya belum termuat tetap tampil sementara.",
                        "Based on genres (Mature, Ecchi, Hentai, etc). Comics whose genres have not loaded yet stay visible for now.",
                    ),
                ),
                Preference.PreferenceItem.ListPreference(
                    preference = libraryPreferences.homeChapterTtlMinutes,
                    entries = mapOf(
                        10 to homeText("10 menit", "10 minutes"),
                        60 to homeText("1 jam", "1 hour"),
                        180 to homeText("3 jam", "3 hours"),
                        720 to homeText("12 jam", "12 hours"),
                    ),
                    title = homeText("Kesegaran data chapter", "Chapter data freshness"),
                ),
                Preference.PreferenceItem.ListPreference(
                    preference = libraryPreferences.homeLatestWindowHours,
                    entries = mapOf(
                        0 to homeText("Tampilkan semua", "Show all"),
                        24 to homeText("24 jam terakhir", "Last 24 hours"),
                        72 to homeText("3 hari terakhir", "Last 3 days"),
                        168 to homeText("7 hari terakhir", "Last 7 days"),
                    ),
                    title = homeText("Batas usia di mode Terbaru", "Age limit in Latest mode"),
                ),
                Preference.PreferenceItem.InfoPreference(
                    title = homeText(
                        "Populer, Terbaru, dan Pustaka dipilih lewat tombol di bawah bilah atas Beranda. Sumber dipilih lewat ikon di kanan atas.",
                        "Popular, Latest and Library are chosen with the buttons under the top bar. Sources are chosen with the icon at the top right.",
                    ),
                ),
            ),
        )
    }

    @Composable
    private fun getGlobalUpdateGroup(
        allCategories: List<Category>,
        libraryPreferences: LibraryPreferences,
    ): Preference.PreferenceGroup {
        val context = LocalContext.current

        val autoUpdateIntervalPref = libraryPreferences.autoUpdateInterval
        val autoUpdateCategoriesPref = libraryPreferences.updateCategories
        val autoUpdateCategoriesExcludePref = libraryPreferences.updateCategoriesExclude

        val autoUpdateInterval by autoUpdateIntervalPref.collectAsState()

        val included by autoUpdateCategoriesPref.collectAsState()
        val excluded by autoUpdateCategoriesExcludePref.collectAsState()
        var showCategoriesDialog by rememberSaveable { mutableStateOf(false) }
        if (showCategoriesDialog) {
            TriStateListDialog(
                title = stringResource(MR.strings.categories),
                message = stringResource(MR.strings.pref_library_update_categories_details),
                items = allCategories,
                initialChecked = included.mapNotNull { id -> allCategories.find { it.id.toString() == id } },
                initialInversed = excluded.mapNotNull { id -> allCategories.find { it.id.toString() == id } },
                itemLabel = { it.visualName },
                onDismissRequest = { showCategoriesDialog = false },
                onValueChanged = { newIncluded, newExcluded ->
                    autoUpdateCategoriesPref.set(newIncluded.map { it.id.toString() }.toSet())
                    autoUpdateCategoriesExcludePref.set(newExcluded.map { it.id.toString() }.toSet())
                    showCategoriesDialog = false
                },
            )
        }

        return Preference.PreferenceGroup(
            title = stringResource(MR.strings.pref_category_library_update),
            preferenceItems = listOf(
                Preference.PreferenceItem.ListPreference(
                    preference = autoUpdateIntervalPref,
                    entries = mapOf(
                        0 to stringResource(MR.strings.update_never),
                        12 to stringResource(MR.strings.update_12hour),
                        24 to stringResource(MR.strings.update_24hour),
                        48 to stringResource(MR.strings.update_48hour),
                        72 to stringResource(MR.strings.update_72hour),
                        168 to stringResource(MR.strings.update_weekly),
                    ),
                    title = stringResource(MR.strings.pref_library_update_interval),
                    onValueChanged = {
                        LibraryUpdateWorker.setupTask(context, it)
                        true
                    },
                ),
                Preference.PreferenceItem.MultiSelectListPreference(
                    preference = libraryPreferences.autoUpdateDeviceRestrictions,
                    entries = mapOf(
                        DEVICE_ONLY_ON_WIFI to stringResource(MR.strings.connected_to_wifi),
                        DEVICE_NETWORK_NOT_METERED to stringResource(MR.strings.network_not_metered),
                        DEVICE_CHARGING to stringResource(MR.strings.charging),
                    ),
                    title = stringResource(MR.strings.pref_library_update_restriction),
                    subtitle = stringResource(MR.strings.restrictions),
                    visible = autoUpdateInterval > 0,
                    onValueChanged = {
                        // Post to event looper to allow the preference to be updated.
                        ContextCompat.getMainExecutor(context).execute {
                            LibraryUpdateWorker.setupTask(context)
                        }
                        true
                    },
                ),
                Preference.PreferenceItem.TextPreference(
                    title = stringResource(MR.strings.categories),
                    subtitle = getCategoriesLabel(
                        allCategories = allCategories,
                        included = included,
                        excluded = excluded,
                    ),
                    onClick = { showCategoriesDialog = true },
                ),
                Preference.PreferenceItem.SwitchPreference(
                    preference = libraryPreferences.autoUpdateMetadata,
                    title = stringResource(MR.strings.pref_library_update_refresh_metadata),
                    subtitle = stringResource(MR.strings.pref_library_update_refresh_metadata_summary),
                ),
                Preference.PreferenceItem.MultiSelectListPreference(
                    preference = libraryPreferences.autoUpdateMangaRestrictions,
                    entries = mapOf(
                        MANGA_HAS_UNREAD to stringResource(MR.strings.pref_update_only_completely_read),
                        MANGA_NON_READ to stringResource(MR.strings.pref_update_only_started),
                        MANGA_NON_COMPLETED to stringResource(MR.strings.pref_update_only_non_completed),
                        MANGA_OUTSIDE_RELEASE_PERIOD to stringResource(MR.strings.pref_update_only_in_release_period),
                    ),
                    title = stringResource(MR.strings.pref_library_update_smart_update),
                ),
                Preference.PreferenceItem.SwitchPreference(
                    preference = libraryPreferences.newShowUpdatesCount,
                    title = stringResource(MR.strings.pref_library_update_show_tab_badge),
                ),
            ),
        )
    }

    @Composable
    private fun getBehaviorGroup(
        libraryPreferences: LibraryPreferences,
    ): Preference.PreferenceGroup {
        return Preference.PreferenceGroup(
            title = stringResource(MR.strings.pref_behavior),
            preferenceItems = listOf(
                Preference.PreferenceItem.ListPreference(
                    preference = libraryPreferences.swipeToStartAction,
                    entries = mapOf(
                        LibraryPreferences.ChapterSwipeAction.Disabled to
                            stringResource(MR.strings.disabled),
                        LibraryPreferences.ChapterSwipeAction.ToggleBookmark to
                            stringResource(MR.strings.action_bookmark),
                        LibraryPreferences.ChapterSwipeAction.ToggleRead to
                            stringResource(MR.strings.action_mark_as_read),
                        LibraryPreferences.ChapterSwipeAction.Download to
                            stringResource(MR.strings.action_download),
                    ),
                    title = stringResource(MR.strings.pref_chapter_swipe_start),
                ),
                Preference.PreferenceItem.ListPreference(
                    preference = libraryPreferences.swipeToEndAction,
                    entries = mapOf(
                        LibraryPreferences.ChapterSwipeAction.Disabled to
                            stringResource(MR.strings.disabled),
                        LibraryPreferences.ChapterSwipeAction.ToggleBookmark to
                            stringResource(MR.strings.action_bookmark),
                        LibraryPreferences.ChapterSwipeAction.ToggleRead to
                            stringResource(MR.strings.action_mark_as_read),
                        LibraryPreferences.ChapterSwipeAction.Download to
                            stringResource(MR.strings.action_download),
                    ),
                    title = stringResource(MR.strings.pref_chapter_swipe_end),
                ),
                Preference.PreferenceItem.MultiSelectListPreference(
                    preference = libraryPreferences.markDuplicateReadChapterAsRead,
                    entries = mapOf(
                        MARK_DUPLICATE_CHAPTER_READ_EXISTING to
                            stringResource(MR.strings.pref_mark_duplicate_read_chapter_read_existing),
                        MARK_DUPLICATE_CHAPTER_READ_NEW to
                            stringResource(MR.strings.pref_mark_duplicate_read_chapter_read_new),
                    ),
                    title = stringResource(MR.strings.pref_mark_duplicate_read_chapter_read),
                ),
                Preference.PreferenceItem.SwitchPreference(
                    preference = libraryPreferences.hideMissingChapters,
                    title = stringResource(MR.strings.pref_hide_missing_chapter_indicators),
                ),
            ),
        )
    }
}

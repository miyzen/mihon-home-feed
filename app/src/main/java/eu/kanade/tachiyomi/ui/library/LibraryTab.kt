package eu.kanade.tachiyomi.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.tab.LocalTabNavigator
import cafe.adriel.voyager.navigator.tab.TabOptions
import eu.kanade.presentation.util.Tab
import eu.kanade.tachiyomi.ui.home.HomeScreen
import eu.kanade.tachiyomi.ui.main.MainActivity

// Ikon rumah (24x24). Terisi saat tab dipilih, garis saat tidak dipilih.
private const val HOME_FILLED = "M10 20v-6h4v6h5v-8h3L12 3 2 12h3v8z"
private const val HOME_OUTLINED =
    "M12 5.69l5 4.5V18h-2v-6H9v6H7v-7.81l5-4.5M12 3L2 12h3v8h6v-6h2v6h6v-8h3L12 3z"

private fun homeIcon(pathData: String): ImageVector =
    ImageVector.Builder(
        name = "Home",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )
        .addPath(
            pathData = PathParser().parsePathString(pathData).toNodes(),
            fill = SolidColor(Color.Black),
        )
        .build()

private val HomeFilledIcon: ImageVector by lazy { homeIcon(HOME_FILLED) }
private val HomeOutlinedIcon: ImageVector by lazy { homeIcon(HOME_OUTLINED) }

/** Label halaman utama mengikuti bahasa aplikasi: Indonesia "Beranda", lainnya "Home". */
@Composable
fun homeLabel(): String {
    val language = LocalConfiguration.current.locales[0].language
    return if (language == "in" || language == "id") "Beranda" else "Home"
}

/**
 * Tab pertama (halaman utama). Isinya diganti: bukan lagi pustaka favorit,
 * tapi beranda yang menampilkan komik populer dari satu atau semua sumber.
 */
data object LibraryTab : Tab {

    override val options: TabOptions
        @Composable
        get() {
            val isSelected = LocalTabNavigator.current.current.key == key
            return TabOptions(
                index = 0u,
                title = homeLabel(),
                icon = rememberVectorPainter(if (isSelected) HomeFilledIcon else HomeOutlinedIcon),
            )
        }

    override suspend fun onReselect(navigator: Navigator) {
        // tidak ada aksi
    }

    @Composable
    override fun Content() {
        val context = LocalContext.current

        HomeFeedContent()

        LaunchedEffect(Unit) {
            HomeScreen.showBottomNav(true)
            // Splash screen menunggu flag ini
            (context as? MainActivity)?.ready = true
        }
    }

    // Dipanggil dari HomeScreen (shortcut pencarian). Pencarian pustaka sudah tidak ada.
    @Suppress("UNUSED_PARAMETER")
    suspend fun search(query: String) {
    }
}

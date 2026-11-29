package eu.kanade.tachiyomi.ui.library

import androidx.compose.animation.graphics.res.animatedVectorResource
import androidx.compose.animation.graphics.res.rememberAnimatedVectorPainter
import androidx.compose.animation.graphics.vector.AnimatedImageVector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.tab.LocalTabNavigator
import cafe.adriel.voyager.navigator.tab.TabOptions
import eu.kanade.presentation.util.Tab
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.home.HomeScreen
import eu.kanade.tachiyomi.ui.main.MainActivity
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/**
 * Tab pertama (halaman utama). Isinya diganti: bukan lagi pustaka favorit,
 * tapi beranda yang menampilkan komik populer dari satu atau semua sumber.
 */
data object LibraryTab : Tab {

    override val options: TabOptions
        @Composable
        get() {
            val isSelected = LocalTabNavigator.current.current.key == key
            val image = AnimatedImageVector.animatedVectorResource(R.drawable.animated_library)
            return TabOptions(
                index = 0u,
                title = stringResource(MR.strings.label_library),
                icon = rememberAnimatedVectorPainter(image, isSelected),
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

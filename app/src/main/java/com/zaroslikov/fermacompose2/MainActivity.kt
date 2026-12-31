package com.zaroslikov.fermacompose2

import android.app.Activity
import android.app.UiModeManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yandex.mobile.ads.appopenad.AppOpenAd
import com.yandex.mobile.ads.appopenad.AppOpenAdEventListener
import com.yandex.mobile.ads.appopenad.AppOpenAdLoadResult
import com.yandex.mobile.ads.common.AdError
import com.yandex.mobile.ads.common.AdRequest
import com.yandex.mobile.ads.common.ImpressionData
import com.yandex.mobile.ads.compose.rememberAppOpenAdLoader
import com.zaroslikov.desing.components.CircularProgressWitchText
import com.zaroslikov.desing.theme.FermaCompose2Theme
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.fermacompose2.ui.start.ProjectRestore
import com.zaroslikov.fermacompose2.ui.theme.LocalThemeSelection
import com.zaroslikov.fermacompose2.ui.theme.ThemeMode
import com.zaroslikov.fermacompose2.ui.theme.ThemeSelection
import com.zaroslikov.fermacompose2.ui.theme.ThemeViewModel
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var projectRestore: ProjectRestore
    private val themeViewModel: ThemeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        var themeReady = false
        splash.setKeepOnScreenCondition { !themeReady }
        val transparentBars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(
            statusBarStyle = transparentBars,
            navigationBarStyle = transparentBars
        )
        setContent {
            val savedMode by themeViewModel.mode.collectAsStateWithLifecycle()
            val mode = savedMode ?: return@setContent
            val dark = mode.isDark(isSystemInDarkTheme())
            LaunchedEffect(mode) {
                // Начиная с Android 12 система запоминает оформление следующей заставки.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    getSystemService(UiModeManager::class.java)?.setApplicationNightMode(
                        when (mode) {
                            ThemeMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
                            ThemeMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
                            ThemeMode.DARK -> UiModeManager.MODE_NIGHT_YES
                        }
                    )
                }
            }
            FermaCompose2Theme(darkTheme = dark) {
                val color = fermaColors.background
                val background = remember(color) { ColorDrawable(color.toArgb()) }
                SideEffect {
                    window.setBackgroundDrawable(background)
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = !dark
                        isAppearanceLightNavigationBars = !dark
                    }
                    themeReady = true
                }
                CompositionLocalProvider(LocalThemeSelection provides ThemeSelection(mode, themeViewModel::select)) {
                    InventoryApp(intent = intent, projectRestore = projectRestore)
                }
            }
        }
    }
}

@Composable
fun SplashScreen(
    innerPadding: PaddingValues,
    activity: Activity,
    onFinished: () -> Unit
) {

    var appOpenAd by remember { mutableStateOf<AppOpenAd?>(null) }
    var isLoading by remember { mutableStateOf(true) }

    val loader = rememberAppOpenAdLoader()

    LaunchedEffect(Unit) {
        val adRequest = AdRequest.Builder("R-M-12224806-2").build()

        when (val result = loader.loadAd(adRequest)) {
            is AppOpenAdLoadResult.Success -> {
                appOpenAd = result.ad
            }

            is AppOpenAdLoadResult.Failure -> {
                Log.e("YandexAds", result.error.description)
            }
        }

        isLoading = false
    }
    Box(
        modifier = Modifier.padding(
            top = innerPadding.calculateTopPadding(),
            bottom = innerPadding.calculateBottomPadding()
        )
    ) {
        LaunchedEffect(isLoading, appOpenAd) {

            if (!isLoading) {

                appOpenAd?.apply {

                    setAdEventListener(object : AppOpenAdEventListener {

                        override fun onAdShown() {
                            Log.i("YandexAds", "Ad shown")
                        }

                        override fun onAdDismissed() {
                            Log.i("YandexAds", "Ad dismissed")

                            onFinished()
                        }

                        override fun onAdFailedToShow(error: AdError) {

                            Log.e(
                                "YandexAds",
                                "Show error: ${error.description}"
                            )

                            onFinished()
                        }

                        override fun onAdClicked() {}

                        override fun onAdImpression(impressionData: ImpressionData?) {}
                    })

                    show(activity)
                } ?: run {
                    onFinished()
                }
            }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        if (isLoading) {
            CircularProgressWitchText(
                intRes = R.string.ads_support_text_load_ads
            )
        }
    }
}

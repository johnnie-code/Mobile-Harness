package com.jarves.mh

import android.content.Context
import android.os.Bundle
import android.content.ComponentCallbacks2
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.LayoutDirection.Ltr
import androidx.compose.ui.unit.LayoutDirection.Rtl
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarves.mh.ui.AppStrings
import com.jarves.mh.ui.LocaleHelper
import com.jarves.mh.ui.MainViewModel
import com.jarves.mh.ui.PocketDevApp
import com.jarves.mh.ui.KageTheme

class MainActivity : ComponentActivity() {
    private var appliedLanguageCode: String? = null

    // Apply the in-app language to the Activity itself, not only to the Compose tree:
    // dialogs, dropdown menus and popups get their own window whose context is the Activity.
    override fun attachBaseContext(newBase: Context) {
        if (com.jarves.mh.diagnostics.CrashReport(newBase.filesDir).hasPending()) {
            super.attachBaseContext(newBase)
            return
        }
        appliedLanguageCode = AppStrings.languageCode(newBase)
        super.attachBaseContext(AppStrings.context(newBase))
    }
    private val mainViewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (com.jarves.mh.diagnostics.CrashReport(filesDir).hasPending()) {
            startActivity(android.content.Intent(this, com.jarves.mh.diagnostics.CrashActivity::class.java))
            finish()
            return
        }
        com.jarves.mh.update.UpdateCoordinator.schedule(applicationContext)
        handleParallelNavigation(intent)
        enableEdgeToEdge()
        setContent {
            val vm = mainViewModel
            val state by vm.state.collectAsStateWithLifecycle()
            LaunchedEffect(state.languageCode) {
                if (state.languageCode != appliedLanguageCode) recreate()
            }
            val context = LocalContext.current
            val localizedContext = remember(state.languageCode, context) {
                LocaleHelper.applyLanguage(context, state.languageCode)
            }
            val localizedConfiguration = localizedContext.resources.configuration
            val layoutDirection: LayoutDirection =
                if (localizedConfiguration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL) Rtl else Ltr
            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedConfiguration,
                LocalLayoutDirection provides layoutDirection,
                LocalActivityResultRegistryOwner provides this,
            ) {
                KageTheme(mode = state.themeMode) {
                    LaunchedEffect(Unit) {
                        androidx.compose.runtime.withFrameNanos { }
                        androidx.compose.runtime.withFrameNanos { }
                        vm.checkAppUpdateOnLaunch()
                    }
                    PocketDevApp(vm)
                    com.jarves.mh.ui.CommaUpdateHost(state, vm)
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleParallelNavigation(intent)
    }

    private fun handleParallelNavigation(intent: android.content.Intent?) {
        if(intent?.getBooleanExtra(com.jarves.mh.runtime.ParallelBoardNavigation.EXTRA,false)==true) {
            intent.removeExtra(com.jarves.mh.runtime.ParallelBoardNavigation.EXTRA)
            com.jarves.mh.runtime.ParallelBoardNavigation.request()
        }
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            mainViewModel.releaseMemoryCaches()
        }
    }
}

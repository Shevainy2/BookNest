package com.booknest.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.booknest.app.ui.navigation.BookNestApp
import com.booknest.app.ui.theme.BookNestTheme
import com.booknest.app.ui.viewmodel.SettingsViewModel
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    private val pendingUris = MutableStateFlow<List<Uri>>(emptyList())
    private val pendingTtsBook = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        if (AppCompatDelegate.getApplicationLocales().isEmpty) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("ru"))
        }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)
        setContent {
            val settingsVm: SettingsViewModel = hiltViewModel()
            val settings by settingsVm.settings.collectAsStateWithLifecycle()
            val uris by pendingUris.collectAsStateWithLifecycle()
            val ttsBook by pendingTtsBook.collectAsStateWithLifecycle()
            BookNestTheme(settings) {
                BookNestApp(
                    settingsVm = settingsVm,
                    pendingUris = uris,
                    onUrisConsumed = { pendingUris.value = emptyList() },
                    pendingTtsBook = ttsBook,
                    onTtsConsumed = { pendingTtsBook.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    @Suppress("DEPRECATION")
    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        intent.getStringExtra(EXTRA_OPEN_TTS_BOOK)?.let {
            pendingTtsBook.value = it
            intent.removeExtra(EXTRA_OPEN_TTS_BOOK)
        }
        val uriList = mutableListOf<Uri>()
        when (intent.action) {
            Intent.ACTION_VIEW -> intent.data?.let { uriList += it }
            Intent.ACTION_SEND -> {
                (intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))?.let { uriList += it }
                if (uriList.isEmpty()) intent.clipData?.let { clip -> for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let { uriList += it } }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.let { uriList += it }
                if (uriList.isEmpty()) intent.clipData?.let { clip -> for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let { uriList += it } }
            }
        }
        if (uriList.isNotEmpty()) {
            val flags = intent.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            uriList.forEach { uri -> runCatching { contentResolver.takePersistableUriPermission(uri, flags) } }
            pendingUris.value = pendingUris.value + uriList
        }
    }

    companion object {
        const val EXTRA_OPEN_TTS_BOOK = "open_tts_book"
    }
}

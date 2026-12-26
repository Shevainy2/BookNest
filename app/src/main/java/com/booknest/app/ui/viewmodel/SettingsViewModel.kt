package com.booknest.app.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import com.booknest.app.data.prefs.SettingsRepository
import com.booknest.app.data.repository.LibraryRepository
import com.booknest.app.data.work.BackupScheduler
import com.booknest.app.domain.model.AppLanguage
import com.booknest.app.domain.model.AppSettings
import com.booknest.app.domain.model.CustomFont
import com.booknest.app.domain.model.ReaderSettings
import com.booknest.app.domain.model.resolvePageTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: SettingsRepository,
    private val library: LibraryRepository
) : ViewModel() {
    val settings = repository.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())
    /** True only after the first real DataStore value arrived; avoids an onboarding flash. */
    val settingsReady = repository.settings.map { true }.onStart { emit(false) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun update(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { repository.update(transform) }
    }

    fun updateReader(transform: (ReaderSettings) -> ReaderSettings) {
        update { it.copy(reader = transform(it.reader)) }
    }

    fun setLanguage(language: String) {
        viewModelScope.launch {
            repository.update { it.copy(language = language) }
            repository.setLanguage(language)
        }
    }

    fun setAutoBackup(enabled: Boolean) {
        update { it.copy(autoBackupEnabled = enabled) }
        BackupScheduler.update(context, enabled)
    }

    suspend fun importFont(uri: Uri, displayName: String?): String? = withContext(Dispatchers.IO) {
        try {
            val rawName = displayName?.substringAfterLast('/')?.ifBlank { null } ?: "font.ttf"
            val ext = rawName.substringAfterLast('.', "").lowercase()
            if (ext !in listOf("ttf", "otf")) return@withContext null
            val id = "font_${UUID.randomUUID()}"
            val dir = File(context.filesDir, "fonts").apply { mkdirs() }
            val target = File(dir, "${id}.$ext")
            context.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            } ?: return@withContext null
            if (target.length() < 100) {
                target.delete()
                return@withContext null
            }
            val font = CustomFont(id, rawName.substringBeforeLast('.').ifBlank { "Шрифт" }, target.absolutePath)
            repository.update { settings ->
                settings.copy(
                    customFonts = settings.customFonts + font,
                    reader = settings.reader.copy(fontFamily = "custom", customFontId = id)
                )
            }
            id
        } catch (_: Exception) {
            null
        }
    }

    fun removeFont(font: CustomFont) {
        viewModelScope.launch {
            repository.update { s ->
                val remaining = s.customFonts.filterNot { it.id == font.id }
                s.copy(
                    customFonts = remaining,
                    reader = if (s.reader.customFontId == font.id) s.reader.copy(fontFamily = "serif", customFontId = null) else s.reader
                )
            }
            runCatching { File(font.path).delete() }
        }
    }

    fun saveCustomTheme(name: String) {
        val current = settings.value
        val preset = resolvePageTheme(current)
        val id = "custom_${UUID.randomUUID()}"
        val theme = com.booknest.app.domain.model.PageThemePreset(
            id = id, name = name.trim().ifBlank { "Моя тема" },
            background = preset.background, foreground = preset.foreground,
            texture = preset.texture, builtIn = false
        )
        update {
            it.copy(
                customThemes = it.customThemes + theme,
                reader = it.reader.copy(pageTheme = id, customBg = preset.background, customText = preset.foreground)
            )
        }
    }

    fun deleteCustomTheme(themeId: String) {
        update { s ->
            s.copy(
                customThemes = s.customThemes.filterNot { it.id == themeId },
                reader = if (s.reader.pageTheme == themeId) s.reader.copy(pageTheme = "cream") else s.reader
            )
        }
    }

    suspend fun setHeroImage(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            val dir = File(context.filesDir, "hero").apply { mkdirs() }
            val mimeExt = context.contentResolver.getType(uri)?.substringAfter('/', "")?.takeIf { it in listOf("jpeg", "jpg", "png", "webp") } ?: "jpg"
            val target = File(dir, "hero_${System.currentTimeMillis()}.$mimeExt")
            context.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            } ?: return@withContext false
            val old = settings.value.libraryHeroImage
            repository.update { it.copy(libraryHeroImage = target.absolutePath) }
            if (old != null && old != target.absolutePath) runCatching { File(old).delete() }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun clearHeroImage() {
        val old = settings.value.libraryHeroImage
        update { it.copy(libraryHeroImage = null) }
        if (old != null) runCatching { File(old).delete() }
    }

    fun wipeAllData() {
        viewModelScope.launch(Dispatchers.IO) {
            BackupScheduler.update(context, false)
            library.clearAllUserData()
            runCatching { File(context.filesDir, "auto_backups").deleteRecursively() }
            runCatching { File(context.filesDir, "hero").deleteRecursively() }
            val language = settings.value.language
            repository.update { AppSettings(language = language, onboardingDone = false) }
        }
    }
}

package com.booknest.app.data.prefs

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.booknest.app.domain.model.AppSettings
import com.google.gson.GsonBuilder
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.bookNestDataStore by preferencesDataStore(name = "booknest_settings")
private val SETTINGS_KEY = stringPreferencesKey("app_settings_json")

@Singleton
class SettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val gson = GsonBuilder().serializeNulls().create()

    val settings: Flow<AppSettings> = context.bookNestDataStore.data
        .catch { emit(androidx.datastore.preferences.core.emptyPreferences()) }
        .map { prefs -> decode(prefs[SETTINGS_KEY]) }
        .distinctUntilChanged()

    suspend fun current(): AppSettings = settings.first()

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.bookNestDataStore.edit { prefs ->
            val current = decode(prefs[SETTINGS_KEY])
            prefs[SETTINGS_KEY] = gson.toJson(transform(current))
        }
    }

    fun setLanguage(language: String) {
        val locales = LocaleListCompat.forLanguageTags(language)
        if (AppCompatDelegate.getApplicationLocales().toLanguageTags() != locales.toLanguageTags()) {
            AppCompatDelegate.setApplicationLocales(locales)
        }
    }

    fun encode(settings: AppSettings): String = gson.toJson(settings)

    fun decode(raw: String?): AppSettings {
        if (raw.isNullOrBlank()) return AppSettings().copy(typographyV2 = true)
        return try {
            val parsed = gson.fromJson(raw, AppSettings::class.java) ?: AppSettings()
            if (!parsed.typographyV2) {
                val reader = parsed.reader
                val alignment = if (reader.textAlign.isBlank() || reader.textAlign == "start") "justify" else reader.textAlign
                parsed.copy(typographyV2 = true, reader = reader.copy(textAlign = alignment))
            } else parsed
        } catch (_: Exception) {
            AppSettings()
        }
    }
}

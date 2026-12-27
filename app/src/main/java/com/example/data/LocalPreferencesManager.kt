package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.models.AppLanguage
import com.example.models.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.localPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "doodhdiary_local_prefs"
)

/**
 * Local-only DataStore strictly for device ID attribution (updatedByDeviceId — NEVER an account ID)
 * and instant startup theme/language rendering before cloud settings load.
 */
class LocalPreferencesManager(private val context: Context) {
    private val keyDeviceId = stringPreferencesKey("device_instance_id")
    private val keyCachedTheme = stringPreferencesKey("cached_theme")
    private val keyCachedLanguage = stringPreferencesKey("cached_language")

    val cachedThemeFlow: Flow<ThemeMode> = context.localPrefsDataStore.data.map { prefs ->
        ThemeMode.fromRaw(prefs[keyCachedTheme])
    }

    val cachedLanguageFlow: Flow<AppLanguage> = context.localPrefsDataStore.data.map { prefs ->
        AppLanguage.fromRaw(prefs[keyCachedLanguage])
    }

    suspend fun getOrCreateDeviceId(): String {
        val existing = context.localPrefsDataStore.data.first()[keyDeviceId]
        if (!existing.isNullOrBlank()) return existing
        val created = "android_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        context.localPrefsDataStore.edit { prefs -> prefs[keyDeviceId] = created }
        return created
    }

    suspend fun cacheAppearance(themeMode: ThemeMode, language: AppLanguage) {
        context.localPrefsDataStore.edit { prefs ->
            prefs[keyCachedTheme] = themeMode.name
            prefs[keyCachedLanguage] = language.name
        }
    }
}

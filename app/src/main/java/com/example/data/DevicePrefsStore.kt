package com.example.data

import android.content.Context
import android.os.Build
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.Formatters
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.deviceDataStore by preferencesDataStore(name = "mungfali_khata_device_prefs")

enum class AppThemeMode {
    LIGHT,
    DARK;

    companion object {
        fun fromRaw(raw: String?): AppThemeMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: LIGHT
    }
}

data class DeviceLocalPrefs(
    val deviceId: String = "",
    val selectedBusinessId: String = "",
    val selectedMemberId: String = "",
    val themeMode: AppThemeMode = AppThemeMode.LIGHT
)

class DevicePrefsStore(private val context: Context) {

    private object Keys {
        val DEVICE_ID = stringPreferencesKey("device_id")
        val SELECTED_BUSINESS_ID = stringPreferencesKey("selected_business_id")
        val SELECTED_MEMBER_ID = stringPreferencesKey("selected_member_id")
        val THEME_MODE = stringPreferencesKey("theme_mode")
    }

    val prefsFlow: Flow<DeviceLocalPrefs> = context.deviceDataStore.data.map { prefs ->
        DeviceLocalPrefs(
            deviceId = prefs[Keys.DEVICE_ID].orEmpty(),
            selectedBusinessId = prefs[Keys.SELECTED_BUSINESS_ID].orEmpty(),
            selectedMemberId = prefs[Keys.SELECTED_MEMBER_ID].orEmpty(),
            themeMode = AppThemeMode.fromRaw(prefs[Keys.THEME_MODE])
        )
    }

    suspend fun getOrCreateDeviceId(): String {
        val current = context.deviceDataStore.data.first()[Keys.DEVICE_ID]
        if (!current.isNullOrBlank()) return current
        val newId = Formatters.generateId("dev")
        context.deviceDataStore.edit { it[Keys.DEVICE_ID] = newId }
        return newId
    }

    suspend fun setSelectedBusiness(businessId: String) {
        context.deviceDataStore.edit { it[Keys.SELECTED_BUSINESS_ID] = businessId }
    }

    suspend fun setSelectedMember(memberId: String) {
        context.deviceDataStore.edit { it[Keys.SELECTED_MEMBER_ID] = memberId }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.deviceDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun clearSessionSelection() {
        context.deviceDataStore.edit {
            it.remove(Keys.SELECTED_BUSINESS_ID)
            it.remove(Keys.SELECTED_MEMBER_ID)
            // Intentionally preserve THEME_MODE across sign-out
        }
    }

    fun getDeviceFriendlyName(): String {
        val manufacturer = Build.MANUFACTURER?.trim().orEmpty()
        val model = Build.MODEL?.trim().orEmpty()
        return if (model.startsWith(manufacturer, ignoreCase = true)) {
            model.ifBlank { "Android Device" }
        } else {
            "$manufacturer $model".trim().ifBlank { "Android Device" }
        }
    }
}

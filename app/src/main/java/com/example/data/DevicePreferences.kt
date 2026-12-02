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

private val Context.mungfaliDataStore by preferencesDataStore(name = "mungfali_khata_prefs")

class DevicePreferences(private val context: Context) {
    private val keyDeviceId = stringPreferencesKey("device_id")
    private val keyBusinessId = stringPreferencesKey("active_business_id")
    private val keyMemberId = stringPreferencesKey("active_member_id")
    private val keyLanguage = stringPreferencesKey("app_language")

    val activeBusinessIdFlow: Flow<String?> = context.mungfaliDataStore.data.map { it[keyBusinessId] }
    val activeMemberIdFlow: Flow<String?> = context.mungfaliDataStore.data.map { it[keyMemberId] }
    val languageFlow: Flow<String?> = context.mungfaliDataStore.data.map { it[keyLanguage] }

    suspend fun getOrCreateDeviceId(): String {
        val current = context.mungfaliDataStore.data.first()[keyDeviceId]
        if (!current.isNullOrBlank()) return current
        val generated = Formatters.generateId("dev")
        context.mungfaliDataStore.edit { it[keyDeviceId] = generated }
        return generated
    }

    fun getDeviceModelName(): String {
        val manufacturer = Build.MANUFACTURER?.trim().orEmpty()
        val model = Build.MODEL?.trim().orEmpty()
        return if (model.startsWith(manufacturer, ignoreCase = true)) {
            model.ifBlank { "Android Phone" }
        } else {
            "$manufacturer $model".trim().ifBlank { "Android Phone" }
        }.take(100)
    }

    suspend fun setActiveBusinessId(businessId: String) {
        context.mungfaliDataStore.edit { it[keyBusinessId] = businessId }
    }

    suspend fun setActiveMemberId(memberId: String) {
        context.mungfaliDataStore.edit { it[keyMemberId] = memberId }
    }

    suspend fun setLanguage(lang: String) {
        context.mungfaliDataStore.edit { it[keyLanguage] = lang }
    }

    suspend fun clearSessionSelection() {
        context.mungfaliDataStore.edit {
            it.remove(keyBusinessId)
            it.remove(keyMemberId)
        }
    }
}

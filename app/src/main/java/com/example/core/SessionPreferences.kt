package com.example.core

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.WorkspaceId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.aermSessionDataStore: DataStore<Preferences> by preferencesDataStore(name = "aerm_session_prefs")

data class PersistedSession(
    val uid: String,
    val workspaceId: String
)

class SessionPreferences(private val context: Context) {
    private val keyUid = stringPreferencesKey("unlocked_uid")
    private val keyWorkspaceId = stringPreferencesKey("unlocked_workspace_id")
    private val keyDeliveredNotifIds = stringPreferencesKey("delivered_os_notif_ids")

    suspend fun readSession(): PersistedSession? {
        return runCatching {
            context.aermSessionDataStore.data
                .map { prefs ->
                    val uid = prefs[keyUid].orEmpty()
                    val wsId = prefs[keyWorkspaceId].orEmpty().ifBlank { WorkspaceId.AERM_MAIN.id }
                    if (uid.isBlank()) null else PersistedSession(uid = uid, workspaceId = wsId)
                }
                .first()
        }.getOrNull()
    }

    suspend fun saveSession(uid: String, workspaceId: String) {
        if (uid.isBlank()) return
        runCatching {
            context.aermSessionDataStore.edit { prefs ->
                prefs[keyUid] = uid
                prefs[keyWorkspaceId] = workspaceId
            }
        }
    }

    suspend fun clearSession() {
        runCatching {
            context.aermSessionDataStore.edit { prefs ->
                prefs.remove(keyUid)
                prefs.remove(keyWorkspaceId)
            }
        }
    }

    suspend fun getDeliveredNotificationIds(): Set<String> {
        return runCatching {
            context.aermSessionDataStore.data
                .map { prefs ->
                    prefs[keyDeliveredNotifIds]
                        .orEmpty()
                        .split('|')
                        .filter { it.isNotBlank() }
                        .toSet()
                }
                .first()
        }.getOrDefault(emptySet())
    }

    suspend fun markNotificationsDelivered(ids: Collection<String>) {
        val clean = ids.map { it.trim() }.filter { it.isNotBlank() }
        if (clean.isEmpty()) return
        runCatching {
            context.aermSessionDataStore.edit { prefs ->
                val existing = prefs[keyDeliveredNotifIds]
                    .orEmpty()
                    .split('|')
                    .filter { it.isNotBlank() }
                val merged = (existing + clean).distinct().takeLast(150)
                prefs[keyDeliveredNotifIds] = merged.joinToString("|")
            }
        }
    }
}

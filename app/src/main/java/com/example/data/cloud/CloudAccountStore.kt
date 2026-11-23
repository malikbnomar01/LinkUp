package com.example.data.cloud

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Stores non-secret metadata for connected cloud accounts (provider, display name, email/username,
 * quota, connection status). Authentication tokens are never placed here; they live exclusively
 * inside [CloudTokenVault].
 */
class CloudAccountStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _accounts = MutableStateFlow(loadAccounts())
    val accounts: StateFlow<List<CloudAccount>> = _accounts.asStateFlow()

    fun getSnapshot(): List<CloudAccount> = _accounts.value

    fun upsert(account: CloudAccount) {
        val current = _accounts.value.toMutableList()
        val existingIdx = current.indexOfFirst { it.id == account.id }
        if (existingIdx >= 0) {
            current[existingIdx] = account
        } else {
            current.add(account)
        }
        persist(current)
    }

    fun updateStatus(
        accountId: String,
        status: CloudConnectionStatus,
        detail: String? = null
    ) {
        val current = _accounts.value.map { acc ->
            if (acc.id == accountId) {
                acc.copy(status = status, statusDetail = detail)
            } else acc
        }
        persist(current)
    }

    fun remove(accountId: String) {
        val current = _accounts.value.filterNot { it.id == accountId }
        persist(current)
    }

    fun clearAll() {
        persist(emptyList())
    }

    private fun persist(list: List<CloudAccount>) {
        val arr = JSONArray()
        list.forEach { acc ->
            arr.put(
                JSONObject().apply {
                    put("id", acc.id)
                    put("providerId", acc.provider.id)
                    put("displayName", acc.displayName)
                    put("emailOrUsername", acc.emailOrUsername)
                    put("storageName", acc.storageName)
                    put("serverUrl", acc.serverUrl)
                    put("quotaTotalBytes", acc.quotaTotalBytes)
                    put("quotaUsedBytes", acc.quotaUsedBytes)
                    put("status", acc.status.name)
                    put("lastSyncedAtMs", acc.lastSyncedAtMs)
                    put("statusDetail", acc.statusDetail ?: "")
                }
            )
        }
        prefs.edit().putString(KEY_ACCOUNTS, arr.toString()).apply()
        _accounts.value = list
    }

    private fun loadAccounts(): List<CloudAccount> {
        val raw = prefs.getString(KEY_ACCOUNTS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val provider = CloudProvider.fromId(obj.optString("providerId")) ?: continue
                    val status = try {
                        CloudConnectionStatus.valueOf(obj.optString("status", CloudConnectionStatus.CONNECTED.name))
                    } catch (_: Exception) {
                        CloudConnectionStatus.CONNECTED
                    }
                    add(
                        CloudAccount(
                            id = obj.optString("id"),
                            provider = provider,
                            displayName = obj.optString("displayName"),
                            emailOrUsername = obj.optString("emailOrUsername"),
                            storageName = obj.optString("storageName", provider.displayName),
                            serverUrl = obj.optString("serverUrl", ""),
                            quotaTotalBytes = obj.optLong("quotaTotalBytes", 0L),
                            quotaUsedBytes = obj.optLong("quotaUsedBytes", 0L),
                            status = status,
                            lastSyncedAtMs = obj.optLong("lastSyncedAtMs", 0L),
                            statusDetail = obj.optString("statusDetail", "").ifBlank { null }
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        const val PREFS_NAME = "cloud_accounts_store"
        private const val KEY_ACCOUNTS = "accounts_json"
    }
}

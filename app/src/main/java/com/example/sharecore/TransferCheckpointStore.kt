package com.example.sharecore

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class TransferCheckpoint(
    val channel: String, // "local_share" or "remote_share"
    val transferId: String,
    val role: String, // "send" or "receive"
    val completedFileIds: Set<String> = emptySet(),
    val failedFileIds: Set<String> = emptySet(),
    val verifiedShaByFileId: Map<String, String> = emptyMap(),
    val totalBytes: Long = 0L,
    val transferredBytes: Long = 0L,
    val updatedAtMs: Long = System.currentTimeMillis()
)

/**
 * Lightweight SharedPreferences-backed checkpoint store for resuming interrupted
 * LinkUp Share and Remote Share transfers across pauses or temporary app restarts.
 */
class TransferCheckpointStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun save(checkpoint: TransferCheckpoint) {
        val obj = JSONObject().apply {
            put("channel", checkpoint.channel)
            put("transferId", checkpoint.transferId)
            put("role", checkpoint.role)
            put("completedFileIds", JSONArray(checkpoint.completedFileIds.toList()))
            put("failedFileIds", JSONArray(checkpoint.failedFileIds.toList()))
            put("verifiedSha", JSONObject().apply {
                checkpoint.verifiedShaByFileId.forEach { (k, v) -> put(k, v) }
            })
            put("totalBytes", checkpoint.totalBytes)
            put("transferredBytes", checkpoint.transferredBytes)
            put("updatedAtMs", checkpoint.updatedAtMs)
        }
        prefs.edit().putString(keyFor(checkpoint.channel, checkpoint.transferId), obj.toString()).apply()
    }

    fun load(channel: String, transferId: String): TransferCheckpoint? {
        val raw = prefs.getString(keyFor(channel, transferId), null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            val completed = HashSet<String>()
            obj.optJSONArray("completedFileIds")?.let { arr ->
                for (i in 0 until arr.length()) completed.add(arr.optString(i))
            }
            val failed = HashSet<String>()
            obj.optJSONArray("failedFileIds")?.let { arr ->
                for (i in 0 until arr.length()) failed.add(arr.optString(i))
            }
            val shaMap = HashMap<String, String>()
            obj.optJSONObject("verifiedSha")?.let { mapObj ->
                val keys = mapObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    shaMap[k] = mapObj.optString(k)
                }
            }
            TransferCheckpoint(
                channel = obj.optString("channel", channel),
                transferId = obj.optString("transferId", transferId),
                role = obj.optString("role", "receive"),
                completedFileIds = completed,
                failedFileIds = failed,
                verifiedShaByFileId = shaMap,
                totalBytes = obj.optLong("totalBytes", 0L).coerceAtLeast(0L),
                transferredBytes = obj.optLong("transferredBytes", 0L).coerceAtLeast(0L),
                updatedAtMs = obj.optLong("updatedAtMs", 0L)
            )
        }.getOrNull()
    }

    fun clear(channel: String, transferId: String) {
        prefs.edit().remove(keyFor(channel, transferId)).apply()
    }

    private fun keyFor(channel: String, transferId: String): String =
        "cp_${channel}_${transferId.take(64)}"

    companion object {
        private const val PREFS_NAME = "linkup_transfer_checkpoints"
    }
}

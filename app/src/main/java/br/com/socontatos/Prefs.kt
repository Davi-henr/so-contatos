package br.com.socontatos

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class BlockedEntry(
    val timeMillis: Long,
    val type: String,
    val sender: String
)

object Prefs {
    private const val PREFS_NAME = "socontatos_prefs"
    private const val KEY_BLOCK_CALLS = "block_calls"
    private const val KEY_BLOCK_PRIVATE_CALLS = "block_private_calls"
    private const val KEY_BLOCK_SMS = "block_sms"
    private const val KEY_PAUSED_UNTIL = "paused_until"
    private const val KEY_WHITELIST = "whitelist_json"
    private const val KEY_HISTORY = "history_json"
    private const val MAX_HISTORY = 50

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isCallBlockingEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_BLOCK_CALLS, true)

    fun setCallBlockingEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_BLOCK_CALLS, enabled).apply()
    }

    fun isPrivateCallBlockingEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_BLOCK_PRIVATE_CALLS, true)

    fun setPrivateCallBlockingEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_BLOCK_PRIVATE_CALLS, enabled).apply()
    }

    fun isSmsBlockingEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_BLOCK_SMS, true)

    fun setSmsBlockingEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_BLOCK_SMS, enabled).apply()
    }

    fun getPausedUntilMillis(context: Context): Long =
        prefs(context).getLong(KEY_PAUSED_UNTIL, 0L)

    fun isTemporarilyPaused(context: Context): Boolean =
        System.currentTimeMillis() < getPausedUntilMillis(context)

    fun pauseForMinutes(context: Context, minutes: Int) {
        val until = System.currentTimeMillis() + minutes * 60_000L
        prefs(context).edit().putLong(KEY_PAUSED_UNTIL, until).apply()
    }

    fun cancelPause(context: Context) {
        prefs(context).edit().putLong(KEY_PAUSED_UNTIL, 0L).apply()
    }

    fun getWhitelist(context: Context): List<String> {
        val raw = prefs(context).getString(KEY_WHITELIST, "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val item = arr.optString(i).trim()
                if (item.isNotEmpty()) list.add(item)
            }
            list
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun addWhitelistItem(context: Context, item: String) {
        val cleaned = item.trim()
        if (cleaned.isEmpty()) return
        val current = getWhitelist(context).toMutableList()
        if (current.any { it.equals(cleaned, ignoreCase = true) }) return
        current.add(0, cleaned)
        saveWhitelist(context, current)
    }

    fun removeWhitelistItem(context: Context, item: String) {
        val current = getWhitelist(context).filterNot { it.equals(item, ignoreCase = true) }
        saveWhitelist(context, current)
    }

    private fun saveWhitelist(context: Context, items: List<String>) {
        val arr = JSONArray()
        items.forEach { arr.put(it) }
        prefs(context).edit().putString(KEY_WHITELIST, arr.toString()).apply()
    }

    fun isWhitelisted(context: Context, senderOrNumber: String?): Boolean {
        val target = senderOrNumber?.trim().orEmpty()
        if (target.isEmpty()) return false
        val list = getWhitelist(context)
        for (entry in list) {
            if (entry.equals(target, ignoreCase = true)) return true
            if (ContactsHelper.numbersMatch(entry, target)) return true
        }
        return false
    }

    fun getHistory(context: Context): List<BlockedEntry> {
        val raw = prefs(context).getString(KEY_HISTORY, "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<BlockedEntry>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                list.add(
                    BlockedEntry(
                        timeMillis = obj.optLong("time", 0L),
                        type = obj.optString("type", ""),
                        sender = obj.optString("sender", "")
                    )
                )
            }
            list
        } catch (_: Throwable) {
            emptyList()
        }
    }

    @Synchronized
    fun addBlockedLog(context: Context, type: String, sender: String) {
        val now = System.currentTimeMillis()
        val cleanSender = sender.trim().ifEmpty { "Desconhecido" }
        val current = getHistory(context).toMutableList()

        val recentDuplicate = current.firstOrNull()?.let { first ->
            first.type == type &&
                first.sender.equals(cleanSender, ignoreCase = true) &&
                (now - first.timeMillis) < 5_000L
        } ?: false

        if (recentDuplicate) return

        current.add(0, BlockedEntry(now, type, cleanSender))
        val trimmed = current.take(MAX_HISTORY)

        val arr = JSONArray()
        trimmed.forEach { entry ->
            val obj = JSONObject()
            obj.put("time", entry.timeMillis)
            obj.put("type", entry.type)
            obj.put("sender", entry.sender)
            arr.put(obj)
        }
        prefs(context).edit().putString(KEY_HISTORY, arr.toString()).apply()
    }

    fun clearHistory(context: Context) {
        prefs(context).edit().putString(KEY_HISTORY, "[]").apply()
    }
}

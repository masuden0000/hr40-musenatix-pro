package id.musenatix.pro.data

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * Multi-process safe per-slot metadata store backed by atomic files under filesDir/slots,
 * plus main-process settings for Supabase Muse Talk and app preferences.
 */
object SlotStore {
    const val SLOT_COUNT = 10

    data class SlotInfo(
        val slot: Int,
        val name: String,
        val loggedIn: Boolean,
        val lastOpenedAt: Long,
        val safeMode: Boolean,
        val lastUrl: String
    )

    data class SupabaseConfig(
        val url: String = "",
        val anonKey: String = "",
        val memberName: String = "",
        val notificationsEnabled: Boolean = true,
        val preferWebBridge: Boolean = false
    ) {
        val isConfigured: Boolean
            get() = url.startsWith("https://") && anonKey.isNotBlank() && memberName.isNotBlank()
    }

    private const val PREFS_MAIN = "musenatix_main_prefs"
    private const val KEY_SB_URL = "sb_url"
    private const val KEY_SB_KEY = "sb_key"
    private const val KEY_SB_NAME = "sb_name"
    private const val KEY_NOTIF = "notif_enabled"
    private const val KEY_WEB_BRIDGE = "prefer_web_bridge"
    private const val KEY_LAST_REV = "last_seen_rev"
    private const val KEY_LAST_SEQ = "last_seen_seq"
    private const val KEY_DARK_THEME = "dark_theme"

    private fun slotsDir(context: Context): File {
        val dir = File(context.filesDir, "slots")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun slotFile(context: Context, slot: Int): File =
        File(slotsDir(context), "slot_$slot.json")

    fun getSlot(context: Context, slot: Int): SlotInfo {
        val file = slotFile(context, slot)
        if (!file.exists()) {
            return SlotInfo(
                slot = slot,
                name = "Akun $slot",
                loggedIn = false,
                lastOpenedAt = 0L,
                safeMode = false,
                lastUrl = "https://muse.ai"
            )
        }
        return try {
            val obj = JSONObject(file.readText(Charsets.UTF_8))
            SlotInfo(
                slot = slot,
                name = obj.optString("name", "Akun $slot").ifBlank { "Akun $slot" },
                loggedIn = obj.optBoolean("loggedIn", false),
                lastOpenedAt = obj.optLong("lastOpenedAt", 0L),
                safeMode = obj.optBoolean("safeMode", false),
                lastUrl = obj.optString("lastUrl", "https://muse.ai").ifBlank { "https://muse.ai" }
            )
        } catch (_: Exception) {
            SlotInfo(slot, "Akun $slot", false, 0L, false, "https://muse.ai")
        }
    }

    fun getAllSlots(context: Context): List<SlotInfo> =
        (1..SLOT_COUNT).map { getSlot(context, it) }

    @Synchronized
    fun updateSlot(context: Context, slot: Int, transform: (SlotInfo) -> SlotInfo): SlotInfo {
        val updated = transform(getSlot(context, slot))
        val obj = JSONObject().apply {
            put("name", updated.name)
            put("loggedIn", updated.loggedIn)
            put("lastOpenedAt", updated.lastOpenedAt)
            put("safeMode", updated.safeMode)
            put("lastUrl", updated.lastUrl)
        }
        val target = slotFile(context, slot)
        val tmp = File(slotsDir(context), "slot_${slot}.tmp")
        tmp.writeText(obj.toString(), Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(obj.toString(), Charsets.UTF_8)
            tmp.delete()
        }
        return updated
    }

    fun getSupabaseConfig(context: Context): SupabaseConfig {
        val prefs = context.getSharedPreferences(PREFS_MAIN, Context.MODE_PRIVATE)
        return SupabaseConfig(
            url = prefs.getString(KEY_SB_URL, "") ?: "",
            anonKey = prefs.getString(KEY_SB_KEY, "") ?: "",
            memberName = prefs.getString(KEY_SB_NAME, "") ?: "",
            notificationsEnabled = prefs.getBoolean(KEY_NOTIF, true),
            preferWebBridge = prefs.getBoolean(KEY_WEB_BRIDGE, false)
        )
    }

    fun saveSupabaseConfig(context: Context, config: SupabaseConfig) {
        val cleanUrl = config.url.trim().trimEnd('/')
        context.getSharedPreferences(PREFS_MAIN, Context.MODE_PRIVATE).edit()
            .putString(KEY_SB_URL, cleanUrl)
            .putString(KEY_SB_KEY, config.anonKey.trim())
            .putString(KEY_SB_NAME, config.memberName.trim())
            .putBoolean(KEY_NOTIF, config.notificationsEnabled)
            .putBoolean(KEY_WEB_BRIDGE, config.preferWebBridge)
            .apply()
    }

    fun getLastSeenRev(context: Context): Long =
        context.getSharedPreferences(PREFS_MAIN, Context.MODE_PRIVATE).getLong(KEY_LAST_REV, 0L)

    fun setLastSeenRev(context: Context, rev: Long) {
        context.getSharedPreferences(PREFS_MAIN, Context.MODE_PRIVATE).edit()
            .putLong(KEY_LAST_REV, rev)
            .apply()
    }

    fun getLastSeenSeq(context: Context): Long =
        context.getSharedPreferences(PREFS_MAIN, Context.MODE_PRIVATE).getLong(KEY_LAST_SEQ, 0L)

    fun setLastSeenSeq(context: Context, seq: Long) {
        context.getSharedPreferences(PREFS_MAIN, Context.MODE_PRIVATE).edit()
            .putLong(KEY_LAST_SEQ, seq)
            .apply()
    }

    fun isDarkTheme(context: Context): Boolean =
        context.getSharedPreferences(PREFS_MAIN, Context.MODE_PRIVATE).getBoolean(KEY_DARK_THEME, true)

    fun setDarkTheme(context: Context, dark: Boolean) {
        context.getSharedPreferences(PREFS_MAIN, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_DARK_THEME, dark)
            .apply()
    }
}

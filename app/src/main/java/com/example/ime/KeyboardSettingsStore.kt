package com.example.ime

import android.content.Context
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class KeyboardThemePreset(
    val wireValue: String,
    val titleAr: String,
    val backgroundColor: Int,
    val keyColor: Int,
    val accentKeyColor: Int,
    val highlightColor: Int,
    val textColor: Int,
    val subTextColor: Int,
) {
    MIDNIGHT_SAPPHIRE(
        wireValue = "MIDNIGHT_SAPPHIRE",
        titleAr = "ياقوتي ليلي",
        backgroundColor = Color.parseColor("#0F172A"),
        keyColor = Color.parseColor("#1E293B"),
        accentKeyColor = Color.parseColor("#28354A"),
        highlightColor = Color.parseColor("#38BDF8"),
        textColor = Color.parseColor("#F8FAFC"),
        subTextColor = Color.parseColor("#7DD3FC"),
    ),
    SANAD_PEARL(
        wireValue = "SANAD_PEARL",
        titleAr = "لؤلؤي عصري",
        backgroundColor = Color.parseColor("#EAEEF6"),
        keyColor = Color.parseColor("#FFFFFF"),
        accentKeyColor = Color.parseColor("#D6DFEE"),
        highlightColor = Color.parseColor("#2563EB"),
        textColor = Color.parseColor("#0F172A"),
        subTextColor = Color.parseColor("#2563EB"),
    ),
    OCEAN_BREEZE(
        wireValue = "OCEAN_BREEZE",
        titleAr = "سماوي هادئ",
        backgroundColor = Color.parseColor("#E0F2FE"),
        keyColor = Color.parseColor("#FFFFFF"),
        accentKeyColor = Color.parseColor("#BAE6FD"),
        highlightColor = Color.parseColor("#0284C7"),
        textColor = Color.parseColor("#0C4A6E"),
        subTextColor = Color.parseColor("#0284C7"),
    ),
    MIDNIGHT_SLATE(
        wireValue = "MIDNIGHT_SLATE",
        titleAr = "داكن كلاسيكي",
        backgroundColor = Color.parseColor("#11161D"),
        keyColor = Color.parseColor("#232B36"),
        accentKeyColor = Color.parseColor("#1A2029"),
        highlightColor = Color.parseColor("#60A5FA"),
        textColor = Color.parseColor("#F1F5F9"),
        subTextColor = Color.parseColor("#94A3B8"),
    ),
    WARM_AMBER(
        wireValue = "WARM_AMBER",
        titleAr = "رملي دافئ",
        backgroundColor = Color.parseColor("#261D17"),
        keyColor = Color.parseColor("#3D2E24"),
        accentKeyColor = Color.parseColor("#2F231C"),
        highlightColor = Color.parseColor("#F59E0B"),
        textColor = Color.parseColor("#FEF3C7"),
        subTextColor = Color.parseColor("#FDE68A"),
    ),
    CUSTOM_PHOTO(
        wireValue = "CUSTOM_PHOTO",
        titleAr = "صورة من جهازك",
        backgroundColor = Color.parseColor("#111827"),
        keyColor = Color.parseColor("#B81E293B"),
        accentKeyColor = Color.parseColor("#CC0F172A"),
        highlightColor = Color.parseColor("#38BDF8"),
        textColor = Color.parseColor("#FFFFFF"),
        subTextColor = Color.parseColor("#BAE6FD"),
    );

    companion object {
        fun fromWire(value: String?): KeyboardThemePreset = when (value) {
            "SANAD_FOREST" -> MIDNIGHT_SAPPHIRE
            "SANAD_CREAM" -> SANAD_PEARL
            else -> entries.firstOrNull { it.wireValue == value } ?: MIDNIGHT_SAPPHIRE
        }
    }
}

enum class KeyboardLayoutMode(val wireValue: String, val titleAr: String) {
    STANDARD("STANDARD", "عادي"),
    ONE_HANDED_RIGHT("ONE_HANDED_RIGHT", "يد واحدة (يمين)"),
    ONE_HANDED_LEFT("ONE_HANDED_LEFT", "يد واحدة (يسار)"),
    FLOATING("FLOATING", "كيبورد عائم");

    companion object {
        fun fromWire(value: String?): KeyboardLayoutMode =
            entries.firstOrNull { it.wireValue == value } ?: STANDARD
    }
}

data class ClipboardEntry(
    val id: String,
    val text: String,
    val pinned: Boolean,
    val createdAtMs: Long,
)

data class KeyboardPreferences(
    val themePreset: KeyboardThemePreset = KeyboardThemePreset.MIDNIGHT_SAPPHIRE,
    val customPhotoPath: String? = null,
    val layoutMode: KeyboardLayoutMode = KeyboardLayoutMode.STANDARD,
    val heightScale: Float = 1.0f,
    val showNumberRow: Boolean = true,
    val glideTypingEnabled: Boolean = true,
    val autoCorrectEnabled: Boolean = true,
    val francoModeEnabled: Boolean = true,
    val floatingOffsetX: Int = 0,
    val floatingOffsetY: Int = 0,
)

class KeyboardSettingsStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadPreferences(): KeyboardPreferences {
        return KeyboardPreferences(
            themePreset = KeyboardThemePreset.fromWire(prefs.getString(KEY_THEME_PRESET, null)),
            customPhotoPath = prefs.getString(KEY_CUSTOM_PHOTO_PATH, null),
            layoutMode = KeyboardLayoutMode.fromWire(prefs.getString(KEY_LAYOUT_MODE, null)),
            heightScale = prefs.getFloat(KEY_HEIGHT_SCALE, 1.0f).coerceIn(0.85f, 1.25f),
            showNumberRow = prefs.getBoolean(KEY_SHOW_NUMBER_ROW, true),
            glideTypingEnabled = prefs.getBoolean(KEY_GLIDE_TYPING, true),
            autoCorrectEnabled = prefs.getBoolean(KEY_AUTO_CORRECT, true),
            francoModeEnabled = prefs.getBoolean(KEY_FRANCO_MODE, true),
            floatingOffsetX = prefs.getInt(KEY_FLOAT_X, 0),
            floatingOffsetY = prefs.getInt(KEY_FLOAT_Y, 0),
        )
    }

    fun setThemePreset(preset: KeyboardThemePreset) {
        prefs.edit().putString(KEY_THEME_PRESET, preset.wireValue).apply()
    }

    fun setCustomPhotoPath(path: String?) {
        prefs.edit().apply {
            if (path.isNullOrBlank()) {
                remove(KEY_CUSTOM_PHOTO_PATH)
            } else {
                putString(KEY_CUSTOM_PHOTO_PATH, path)
                putString(KEY_THEME_PRESET, KeyboardThemePreset.CUSTOM_PHOTO.wireValue)
            }
        }.apply()
    }

    fun setLayoutMode(mode: KeyboardLayoutMode) {
        prefs.edit().putString(KEY_LAYOUT_MODE, mode.wireValue).apply()
    }

    fun setHeightScale(scale: Float) {
        prefs.edit().putFloat(KEY_HEIGHT_SCALE, scale.coerceIn(0.85f, 1.25f)).apply()
    }

    fun setShowNumberRow(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_NUMBER_ROW, enabled).apply()
    }

    fun setGlideTypingEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_GLIDE_TYPING, enabled).apply()
    }

    fun setAutoCorrectEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_CORRECT, enabled).apply()
    }

    fun setFrancoModeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_FRANCO_MODE, enabled).apply()
    }

    fun setFloatingOffset(offsetX: Int, offsetY: Int) {
        prefs.edit()
            .putInt(KEY_FLOAT_X, offsetX)
            .putInt(KEY_FLOAT_Y, offsetY)
            .apply()
    }

    fun loadClipboardHistory(): List<ClipboardEntry> {
        val raw = prefs.getString(KEY_CLIPBOARD_JSON, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val list = ArrayList<ClipboardEntry>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val text = obj.optString("text", "")
                if (text.isNotEmpty()) {
                    list.add(
                        ClipboardEntry(
                            id = obj.optString("id", UUID.randomUUID().toString()),
                            text = text,
                            pinned = obj.optBoolean("pinned", false),
                            createdAtMs = obj.optLong("createdAtMs", 0L),
                        )
                    )
                }
            }
            list.sortedWith(compareByDescending<ClipboardEntry> { it.pinned }.thenByDescending { it.createdAtMs })
        }.getOrDefault(emptyList())
    }

    fun addClipboardClip(rawText: String, nowMs: Long = System.currentTimeMillis()): List<ClipboardEntry> {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_CLIP_LENGTH) {
            return loadClipboardHistory()
        }
        val current = loadClipboardHistory().toMutableList()
        val existingPinned = current.firstOrNull { it.text == trimmed }?.pinned ?: false
        current.removeAll { it.text == trimmed }
        current.add(
            0,
            ClipboardEntry(
                id = UUID.randomUUID().toString(),
                text = trimmed,
                pinned = existingPinned,
                createdAtMs = nowMs,
            )
        )
        val pinned = current.filter { it.pinned }.take(MAX_PINNED_CLIPS)
        val unpinned = current.filter { !it.pinned }.take(MAX_RECENT_CLIPS)
        val merged = (pinned + unpinned).sortedWith(
            compareByDescending<ClipboardEntry> { it.pinned }.thenByDescending { it.createdAtMs }
        )
        saveClipboardHistory(merged)
        return merged
    }

    fun toggleClipboardPin(id: String): List<ClipboardEntry> {
        val updated = loadClipboardHistory().map { entry ->
            if (entry.id == id) entry.copy(pinned = !entry.pinned) else entry
        }.sortedWith(compareByDescending<ClipboardEntry> { it.pinned }.thenByDescending { it.createdAtMs })
        saveClipboardHistory(updated)
        return updated
    }

    fun deleteClipboardEntry(id: String): List<ClipboardEntry> {
        val updated = loadClipboardHistory().filterNot { it.id == id }
        saveClipboardHistory(updated)
        return updated
    }

    fun clearUnpinnedClipboard(): List<ClipboardEntry> {
        val updated = loadClipboardHistory().filter { it.pinned }
        saveClipboardHistory(updated)
        return updated
    }

    private fun saveClipboardHistory(entries: List<ClipboardEntry>) {
        val arr = JSONArray()
        entries.forEach { entry ->
            val obj = JSONObject()
            obj.put("id", entry.id)
            obj.put("text", entry.text)
            obj.put("pinned", entry.pinned)
            obj.put("createdAtMs", entry.createdAtMs)
            arr.put(obj)
        }
        prefs.edit().putString(KEY_CLIPBOARD_JSON, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "sanad_keyboard_prefs"
        private const val KEY_THEME_PRESET = "theme_preset"
        private const val KEY_CUSTOM_PHOTO_PATH = "custom_photo_path"
        private const val KEY_LAYOUT_MODE = "layout_mode"
        private const val KEY_HEIGHT_SCALE = "height_scale"
        private const val KEY_SHOW_NUMBER_ROW = "show_number_row"
        private const val KEY_GLIDE_TYPING = "glide_typing"
        private const val KEY_AUTO_CORRECT = "auto_correct"
        private const val KEY_FRANCO_MODE = "franco_mode"
        private const val KEY_FLOAT_X = "float_x"
        private const val KEY_FLOAT_Y = "float_y"
        private const val KEY_CLIPBOARD_JSON = "clipboard_json"
        private const val MAX_CLIP_LENGTH = 1500
        private const val MAX_PINNED_CLIPS = 12
        private const val MAX_RECENT_CLIPS = 15
    }
}

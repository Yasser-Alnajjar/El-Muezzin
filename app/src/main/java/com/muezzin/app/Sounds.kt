package com.muezzin.app

import android.content.Context
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

data class SoundItem(val id: String, val name: String, val custom: Boolean)

object Sounds {
    private val exts = listOf("mp3", "ogg", "m4a", "wav")
    /** Default sound: the built-in Minshawi adhan. */
    const val DEFAULT = "builtin:اذان_المنشاوي.mp3"
    /** Fajr has its own adhan (different from the rest of the day). They live in assets/adhan/fajr, so only Fajr offers them. */
    const val FAJR_DEFAULT = "builtin:fajr/اذان_الفجر_عبد_الباسط.mp3"
    const val FAJR_MADINA = "builtin:fajr/اذان_الفجر_المدينة_المنورة.mp3"
    val FAJR = listOf(
        SoundItem(FAJR_DEFAULT, "أذان الفجر - عبد الباسط عبد الصمد", false),
        SoundItem(FAJR_MADINA, "أذان الفجر - المدينة المنورة", false)
    )
    /** System notification tone (fallback if the adhan file is missing). */
    const val SYSTEM = "system"
    private const val SYSTEM_NAME = "نغمة تنبيه النظام"

    /**
     * Where the opening "Allahu akbar, Allahu akbar" ends in each built-in adhan (ms): the start of the first long pause,
     * found by analysing the audio. Other sounds (added by the user) have no known end, so they use [TAKBIR_DEFAULT_MS].
     */
    private val TAKBIR_END_MS = mapOf(
        "اذان_المنشاوي.mp3" to 12_900, "اذان_عبد_الباسط.mp3" to 9_300, "اذان_محمد_رفعت.mp3" to 9_000,
        "اذان_مكة.mp3" to 10_800, "اذان_ناصر_القطامي.mp3" to 12_700
    )
    const val TAKBIR_DEFAULT_MS = 12_000
    const val TAKBIR_MIN_MS = 2_000
    const val TAKBIR_MAX_MS = 60_000
    const val TAKBIR_STEP_MS = 500

    /** Where the takbir-only reminder stops: the user's own setting if there is one, otherwise the known end of the sound. */
    fun takbirEndMs(id: String, custom: Int = 0): Int =
        if (custom > 0) custom
        else TAKBIR_END_MS[id.removePrefix("builtin:")]?.takeIf { id.startsWith("builtin:") } ?: TAKBIR_DEFAULT_MS

    /** The old "default" value meant the system sound, before Minshawi became the default. */
    fun normalize(id: String?): String = if (id == null || id == "default") DEFAULT else id

    private fun pretty(file: String) = file.substringBeforeLast('.').replace('_', ' ')
    private fun dir(ctx: Context) = File(ctx.filesDir, "adhan").apply { mkdirs() }

    fun builtin(ctx: Context): List<SoundItem> =
        (ctx.assets.list("adhan") ?: emptyArray())
            .filter { f -> exts.any { f.endsWith(".$it", true) } }
            .sorted()
            .map { SoundItem("builtin:$it", pretty(it), false) }

    fun custom(ctx: Context): List<SoundItem> =
        (dir(ctx).listFiles() ?: emptyArray())
            .filter { it.isFile }.sortedBy { it.name }
            .map { SoundItem("custom:${it.name}", pretty(it.name), true) }

    fun all(ctx: Context): List<SoundItem> =
        builtin(ctx) + custom(ctx) + SoundItem(SYSTEM, SYSTEM_NAME, false)

    fun nameOf(ctx: Context, id: String) = (all(ctx) + FAJR).firstOrNull { it.id == id }?.name ?: SYSTEM_NAME

    /** Copies the chosen sound file into the app so it stays available even if the original is deleted. */
    fun add(ctx: Context, uri: Uri): Boolean = runCatching {
        var name = "adhan_${System.currentTimeMillis()}.mp3"
        ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (i >= 0 && c.moveToFirst()) name = c.getString(i)
        }
        name = name.replace(Regex("[\\\\/:*?\"<>|]"), "_")
        var target = File(dir(ctx), name)
        var n = 1
        while (target.exists()) {
            target = File(dir(ctx), "${name.substringBeforeLast('.')}_${n++}.${name.substringAfterLast('.', "mp3")}")
        }
        ctx.contentResolver.openInputStream(uri)!!.use { input -> target.outputStream().use { input.copyTo(it) } }
        true
    }.getOrDefault(false)

    fun delete(ctx: Context, id: String) {
        if (id.startsWith("custom:")) File(dir(ctx), id.removePrefix("custom:")).delete()
    }

    /** Prepares the player with the source; returns false if the file is missing/corrupt. */
    fun setSource(ctx: Context, player: MediaPlayer, id: String): Boolean = runCatching {
        when {
            id.startsWith("builtin:") -> ctx.assets.openFd("adhan/" + id.removePrefix("builtin:")).use {
                player.setDataSource(it.fileDescriptor, it.startOffset, it.length)
            }
            id.startsWith("custom:") -> {
                val f = File(dir(ctx), id.removePrefix("custom:"))
                require(f.exists())
                player.setDataSource(f.absolutePath)
            }
            else -> player.setDataSource(ctx, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
        }
        true
    }.getOrDefault(false)
}

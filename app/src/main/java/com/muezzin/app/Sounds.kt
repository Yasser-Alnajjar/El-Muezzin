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
    const val DEFAULT = "default"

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
        listOf(SoundItem(DEFAULT, "الصوت الافتراضي للنظام", false)) + builtin(ctx) + custom(ctx)

    fun nameOf(ctx: Context, id: String) = all(ctx).firstOrNull { it.id == id }?.name ?: "الصوت الافتراضي للنظام"

    /** ينسخ ملف الصوت المختار داخل التطبيق ليبقى متاحاً حتى لو حُذف الأصل. */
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

    /** يجهّز المشغّل بالمصدر؛ يرجع false لو الملف غير موجود/تالف. */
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

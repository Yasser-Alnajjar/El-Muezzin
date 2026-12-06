package com.muezzin.app

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/** One queued or running download, as the UI shows it. [ayahs] is null for a whole surah. */
data class AudioJob(
    val name: String, val reciterId: String, val surah: Int, val ayahs: IntRange?,
    val state: WorkInfo.State, val done: Int, val total: Int, val error: String?
) {
    val active: Boolean get() = !state.isFinished
}

/**
 * Quran audio downloads, run by WorkManager so they continue in the background, survive the app being closed,
 * wait for a network, retry with backoff and resume (finished ayahs are never downloaded again, a partial file continues).
 * Independent of the adhan and notifications: nothing here touches them.
 */
object QuranAudioDownloads {
    const val TAG = "qaudio"
    private const val NAME_TAG = "qaudio-name:"

    /** Bumped whenever files are added or removed, so open screens rescan the library. */
    val changes = MutableStateFlow(0L)
    fun changed() { changes.value = changes.value + 1 }

    fun library(ctx: Context) = AudioLibrary(File(ctx.applicationContext.filesDir, "quran_audio"))

    fun workName(rec: String, surah: Int, ayahs: IntRange?, replaceDamaged: Boolean = false) =
        (if (ayahs == null) "qaudio:$rec:$surah" else "qaudio:$rec:$surah:${ayahs.first}-${ayahs.last}") + if (replaceDamaged) ":fix" else ""

    /** The files a request covers: the whole-surah file for a surah-only reciter, otherwise the ayahs ([ayahs] null = all). */
    fun targets(reciter: Reciter, surah: Int, ayahs: IntRange?): List<Int> =
        if (reciter.surahOnly) listOf(WHOLE_SURAH) else (ayahs ?: 1..SURAHS[surah - 1].ayahs).toList()

    /** Damaged earlier downloads among [ayahs] of [surah] (null = whole surah): they wait for the user's consent. */
    fun damagedIn(ctx: Context, reciter: Reciter, surah: Int, ayahs: IntRange?): List<Int> {
        val lib = library(ctx)
        return targets(reciter, surah, ayahs).filter { lib.isDamaged(reciter.id, surah, it) }
    }

    /**
     * Queues the download of [ayahs] of [surah] (null = the whole surah) by [reciter]. Returns false when every file is
     * already downloaded. The same request twice keeps the one already queued (no duplicate work, no duplicate files).
     * An excluded reciter ([ReciterExclusion]) or one from the earlier provider ([Reciter.legacy]) is never queued, and a
     * single-ayah request for a surah-only reciter is refused (there is no such file).
     *
     * Only files that are not on the device are downloaded. Files already downloaded are never replaced, except damaged
     * ones when [replaceDamaged] is true, which the UI passes only after the user agreed to download them again.
     */
    fun enqueue(ctx: Context, reciter: Reciter, surah: Int, ayahs: IntRange?, replaceDamaged: Boolean = false): Boolean {
        if (ReciterExclusion.excludes(reciter) || reciter.legacy) return false
        if (reciter.surahOnly && ayahs != null) return false
        val lib = library(ctx)
        val targets = targets(reciter, surah, ayahs)
        if (targets.none { lib.isMissing(reciter.id, surah, it) || (replaceDamaged && lib.isDamaged(reciter.id, surah, it)) }) return false
        val name = workName(reciter.id, surah, ayahs, replaceDamaged)
        val req = OneTimeWorkRequestBuilder<QuranAudioWorker>()
            .setInputData(workDataOf(
                "reciter" to reciter.encode(), "surah" to surah,
                "from" to (ayahs?.first ?: 0), "to" to (ayahs?.last ?: 0), "replace" to replaceDamaged
            ))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresStorageNotLow(true).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .addTag(TAG).addTag(NAME_TAG + name)
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork(name, ExistingWorkPolicy.KEEP, req)
        return true
    }

    fun cancel(ctx: Context, name: String) { WorkManager.getInstance(ctx).cancelUniqueWork(name) }

    /** Every download job WorkManager knows of (running, waiting, and recently finished). */
    fun jobs(ctx: Context): Flow<List<AudioJob>> = WorkManager.getInstance(ctx).getWorkInfosByTagFlow(TAG).map { list ->
        list.mapNotNull { info ->
            val name = info.tags.firstOrNull { it.startsWith(NAME_TAG) }?.removePrefix(NAME_TAG) ?: return@mapNotNull null
            val p = name.split(':')
            val rec = p.getOrNull(1)?.takeIf { Reciter.validId(it) } ?: return@mapNotNull null
            val surah = p.getOrNull(2)?.toIntOrNull()?.takeIf { it in 1..114 } ?: return@mapNotNull null
            val range = p.getOrNull(3)?.split('-')?.let { r -> r[0].toIntOrNull()?.let { a -> r.getOrNull(1)?.toIntOrNull()?.let { b -> a..b } } }
            val data = if (info.state.isFinished) info.outputData else info.progress
            val total = data.getInt("total", range?.count() ?: 1)
            AudioJob(name, rec, surah, range, info.state, data.getInt("done", 0), total, info.outputData.getString("error"))
        }
    }
}

class QuranAudioWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val reciter = Reciter.decode(inputData.getString("reciter")) ?: return@withContext Result.failure()
        if (ReciterExclusion.excludes(reciter) || reciter.legacy) return@withContext Result.failure(workDataOf("error" to "unavailable"))
        val surah = inputData.getInt("surah", 0).takeIf { it in 1..114 } ?: return@withContext Result.failure()
        val from = inputData.getInt("from", 0)
        val to = inputData.getInt("to", 0)
        val count = SURAHS[surah - 1].ayahs
        val targets = QuranAudioDownloads.targets(reciter, surah, if (from in 1..count && to in from..count) from..to else null)
        val replace = inputData.getBoolean("replace", false)
        val lib = QuranAudioDownloads.library(applicationContext)
        lib.rememberReciter(reciter)

        // Never touch an existing download: only absent files, plus damaged ones the user agreed to replace
        fun missing() = targets.filter { lib.isMissing(reciter.id, surah, it) || (replace && lib.isDamaged(reciter.id, surah, it)) }
        fun waitingForConsent() = if (replace) emptyList() else targets.filter { lib.isDamaged(reciter.id, surah, it) }
        fun finish(done: Int, total: Int): Result =
            if (waitingForConsent().isEmpty()) Result.success(workDataOf("done" to total, "total" to total))
            else Result.failure(workDataOf("error" to "damaged", "done" to done, "total" to total))
        val total = targets.count()
        var need = missing()
        var done = targets.count { lib.isDone(reciter.id, surah, it) }
        setProgress(workDataOf("done" to done, "total" to total))
        if (need.isEmpty()) return@withContext finish(done, total)

        // Fresh URLs each run (they may change); the saved ones are a fallback when the API is unreachable mid-resume.
        // A file already on the device is never fetched again, whatever its URL has become.
        fun fetchUrls(): Map<Int, String> =
            if (need.size == 1 && need[0] != WHOLE_SURAH) QuranAudioApi.ayahUrl(reciter, surah, need[0])?.let { mapOf(need[0] to it) } ?: emptyMap()
            else QuranAudioApi.surahUrls(reciter, surah)
        var urls: Map<Int, String> = try {
            fetchUrls().also { lib.saveUrls(reciter.id, surah, it) }
        } catch (e: Exception) {
            lib.loadUrls(reciter.id, surah).ifEmpty { return@withContext retryOrFail("network", done, total) }
        }

        var retry = false
        var gone = false
        var refreshed = false
        for (a in need) {
            if (isStopped) return@withContext Result.retry()
            var url = urls[a] ?: continue // this reciter has no recording of the ayah
            var attempt = 0
            while (true) {
                try {
                    runInterruptible { AyahDownloader.download(url, lib.file(reciter.id, surah, a), replaceDamaged = replace) }
                    break
                } catch (e: AyahDownloader.NeedsConsent) {
                    break // left exactly as it is; reported below so the user can decide
                } catch (e: AyahDownloader.ExpiredUrl) {
                    // The URL stopped working: ask for current metadata once, then try this ayah again
                    // A whole-surah file the CDN does not have (it answers 403/404) is simply not available
                    if (a == WHOLE_SURAH) { gone = true; break }
                    if (!refreshed && attempt == 0) {
                        refreshed = true
                        urls = runCatching { QuranAudioApi.surahUrls(reciter, surah) }.getOrNull()?.also { lib.saveUrls(reciter.id, surah, it) } ?: urls
                        val fresh = urls[a]
                        if (fresh != null && fresh != url) { url = fresh; attempt++; continue }
                    }
                    retry = true; break
                } catch (e: AyahDownloader.InsufficientStorage) {
                    return@withContext Result.failure(workDataOf("error" to "storage", "done" to done, "total" to total))
                } catch (e: AyahDownloader.Invalid) {
                    retry = true; break
                } catch (e: AyahDownloader.Retryable) {
                    if (isStopped) return@withContext Result.retry()
                    retry = true; break
                }
            }
            if (lib.isDone(reciter.id, surah, a)) {
                done++
                setProgress(workDataOf("done" to done, "total" to total))
                QuranAudioDownloads.changed()
            }
        }
        need = missing()
        when {
            need.isEmpty() -> finish(done, total)
            !retry && (gone || need.none { it in urls }) -> Result.failure(workDataOf("error" to "unavailable", "done" to done, "total" to total))
            else -> retryOrFail("network", done, total)
        }
    }

    private fun retryOrFail(error: String, done: Int, total: Int): Result =
        if (runAttemptCount < 5) Result.retry() else Result.failure(workDataOf("error" to error, "done" to done, "total" to total))
}

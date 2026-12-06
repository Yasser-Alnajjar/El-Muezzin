package com.muezzin.app

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/** A catalog book together with what this device holds of it. */
data class TafsirBookView(val info: TafsirBookInfo, val entity: TafsirBookEntity?) {
    val id: Int get() = info.id
    val available: Boolean get() = entity?.available == true
    val busy: Boolean get() = entity?.busy == true
    val withdrawn: Boolean get() = entity?.withdrawn == true
}

/**
 * The commentary shown for [ref]: from [sourceAyah] (the ayah itself, or the earlier ayah its group is explained under).
 * Read from the local database only.
 */
data class TafsirResult(val book: TafsirBookEntity, val ref: AyahRef, val sourceAyah: Int, val parts: List<String>) {
    val sharedWithEarlier: Boolean get() = sourceAyah != ref.ayah
}

/**
 * Offline Tafsir: Quranpedia's official dumps, verified and imported into Room by [TafsirWorker]; reading never touches
 * the network. Composables use this class only; every network call happens in the worker.
 */
class TafsirRepository private constructor(private val ctx: Context) {
    val dao: TafsirDao get() = TafsirDatabase.get(ctx).dao()

    fun books(): Flow<List<TafsirBookView>> = dao.books().map { list ->
        val held = list.associateBy { it.id }
        TafsirCatalog.books.map { TafsirBookView(it, held[it.id]) } +
            // A book held from an earlier catalog stays listed (and readable) until the user deletes it
            list.filter { !TafsirCatalog.allowed(it.id) }.map { TafsirBookView(TafsirBookInfo(it.id, it.title, it.author, 0, 0.0), it) }
    }

    /** The commentary of [bookId] on [ref], or null when the book is not on the device. Works with no connection. */
    suspend fun lookup(bookId: Int, ref: AyahRef): TafsirResult? = withContext(Dispatchers.IO) { lookupNow(dao, bookId, ref) }

    fun download(bookId: Int) {
        if (!TafsirCatalog.allowed(bookId)) return
        val now = dao.book(bookId)
        if (now?.withdrawn == true) return
        val info = TafsirCatalog.info(bookId)!!
        dao.upsert((now ?: TafsirBookEntity(bookId, info.title, info.author)).copy(state = TafsirBookEntity.STATE_QUEUED, error = null, progress = 0, updatedAt = System.currentTimeMillis()))
        val dump = dumpFile(ctx, bookId)
        // An already verified dump can be imported with no connection; anything else needs the network
        val offlineOk = now?.importSha256 != null && dump.isFile
        val req = OneTimeWorkRequestBuilder<TafsirWorker>()
            .setInputData(workDataOf("mode" to "download", "book" to bookId))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(if (offlineOk) NetworkType.NOT_REQUIRED else NetworkType.CONNECTED).setRequiresStorageNotLow(true).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .addTag(TAG)
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork(workName(bookId), ExistingWorkPolicy.KEEP, req)
    }

    fun cancel(bookId: Int) {
        WorkManager.getInstance(ctx).cancelUniqueWork(workName(bookId))
        // What was imported so far stays in its own generation, so a later download resumes it
        dao.book(bookId)?.let { dao.upsert(it.copy(state = TafsirBookEntity.STATE_IDLE, progress = 0, updatedAt = System.currentTimeMillis())) }
    }

    /** The user's explicit, confirmed delete: the only way a downloaded book leaves the device (besides a mandatory withdrawal). */
    fun delete(bookId: Int) {
        WorkManager.getInstance(ctx).cancelUniqueWork(workName(bookId))
        val b = dao.book(bookId) ?: return
        dao.removeText(b.copy(activeGeneration = 0, importGeneration = 0, importedEntries = 0, importSha256 = null, entryCount = 0,
            state = TafsirBookEntity.STATE_IDLE, progress = 0, error = null, updateAvailable = false, syncedAt = null, updatedAt = System.currentTimeMillis()))
        dumpFile(ctx, bookId).delete(); File(dumpFile(ctx, bookId).path + ".part").delete()
    }

    /** Checks Quranpedia for corrections and withdrawals of the books on the device (user-triggered). */
    fun checkUpdates() {
        val req = OneTimeWorkRequestBuilder<TafsirWorker>()
            .setInputData(workDataOf("mode" to "sync"))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .addTag(TAG)
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork(SYNC, ExistingWorkPolicy.KEEP, req)
    }

    /** A book left "busy" with no work behind it (e.g. the app was force-stopped) is shown as interrupted, ready to resume. */
    suspend fun reconcile() = withContext(Dispatchers.IO) {
        val wm = WorkManager.getInstance(ctx)
        for (b in dao.booksNow().filter { it.busy }) {
            val infos = runCatching { wm.getWorkInfosForUniqueWork(workName(b.id)).get() }.getOrNull() ?: continue
            if (infos.none { !it.state.isFinished }) dao.upsert(b.copy(state = TafsirBookEntity.STATE_FAILED, error = "interrupted", updatedAt = System.currentTimeMillis()))
        }
    }

    companion object {
        const val TAG = "tafsir"
        const val SYNC = "tafsir-sync"
        const val MANIFEST_URL = "https://quranpedia.net/dumps/manifest.json"
        const val DUMPS_URL = "https://quranpedia.net/dumps/"
        const val API = "https://api.quranpedia.net/v1"
        /** Approximate number of dump entries, for the import progress bar. */
        const val AYAH_COUNT = 6236

        fun workName(bookId: Int) = "tafsir:$bookId"

        /** Dumps wait here, outside backups, only until their import finishes. */
        fun dumpFile(ctx: Context, bookId: Int) = File(File(ctx.noBackupFilesDir, "tafsir_dumps"), TafsirCatalog.dumpName(bookId))

        @Volatile private var instance: TafsirRepository? = null
        fun get(ctx: Context): TafsirRepository = instance ?: synchronized(this) { instance ?: TafsirRepository(ctx.applicationContext).also { instance = it } }

        fun lookupNow(dao: TafsirDao, bookId: Int, ref: AyahRef): TafsirResult? {
            val b = dao.book(bookId)?.takeIf { it.available } ?: return null
            val gen = b.activeGeneration
            val src = dao.sourceAyah(bookId, gen, ref.surah, ref.ayah) ?: return TafsirResult(b, ref, ref.ayah, emptyList())
            return TafsirResult(b, ref, src, dao.texts(bookId, gen, ref.surah, src))
        }

        /**
         * Quranpedia withdrew these books for copyright reasons and requires holders to delete their content: this is the
         * one case where a downloaded book is removed without the user asking. The book stays listed as withdrawn.
         */
        fun applyRemovals(ctx: Context, dao: TafsirDao, removed: Set<Int>, notice: String?) {
            if (removed.isEmpty()) return
            for (b in dao.booksNow()) {
                if (b.id !in removed || b.withdrawn) continue
                WorkManager.getInstance(ctx).cancelUniqueWork(workName(b.id))
                dao.removeText(b.copy(withdrawn = true, withdrawnNotice = notice, activeGeneration = 0, importGeneration = 0, importedEntries = 0,
                    importSha256 = null, entryCount = 0, state = TafsirBookEntity.STATE_IDLE, progress = 0, updatedAt = System.currentTimeMillis()))
                dumpFile(ctx, b.id).delete(); File(dumpFile(ctx, b.id).path + ".part").delete()
            }
        }

        fun httpGet(url: String): String {
            val c = URL(url).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 20_000; c.readTimeout = 30_000
                c.setRequestProperty("Accept", "application/json")
                val code = try { c.responseCode } catch (e: IOException) { throw DumpDownloader.Retryable(e.message ?: "connect") }
                if (code == 404 || code == 410) throw DumpDownloader.Gone(code)
                if (code !in 200..299) throw DumpDownloader.Retryable("http $code")
                return c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally { c.disconnect() }
        }
    }
}

/** Room-backed import target: each batch and its checkpoint in one transaction. */
class RoomTafsirImportStore(private val dao: TafsirDao) : TafsirImportStore {
    override fun writeBatch(bookId: Int, generation: Int, rows: List<TafsirRow>, processed: Int) =
        dao.writeBatch(bookId, generation, rows, processed, (processed * 1000L / TafsirRepository.AYAH_COUNT).toInt().coerceIn(0, 1000))
}

/**
 * Background Tafsir work: "download" (manifest → checksum-verified dump → batched, resumable import) and "sync"
 * (withdrawals and per-ayah corrections from /v1/changes). Runs under WorkManager, so it survives the app being closed and
 * resumes after interruption.
 */
class TafsirWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    private val dao get() = TafsirDatabase.get(applicationContext).dao()

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        when (inputData.getString("mode")) {
            "download" -> download(inputData.getInt("book", 0))
            "sync" -> sync()
            else -> Result.failure()
        }
    }

    private fun fail(book: Int, error: String): Result {
        dao.book(book)?.let { dao.upsert(it.copy(state = TafsirBookEntity.STATE_FAILED, error = error, updatedAt = System.currentTimeMillis())) }
        return Result.failure(workDataOf("error" to error))
    }

    private fun retryOr(book: Int, error: String): Result =
        if (runAttemptCount < 5) Result.retry() else fail(book, error)

    private fun setState(book: Int, state: String, progress: Int) {
        dao.book(book)?.let { if (it.state != state || it.progress != progress) dao.upsert(it.copy(state = state, progress = progress, updatedAt = System.currentTimeMillis())) }
    }

    private suspend fun download(bookId: Int): Result {
        if (!TafsirCatalog.allowed(bookId)) return Result.failure()
        val start = dao.book(bookId) ?: return Result.failure()
        if (start.withdrawn) return fail(bookId, "withdrawn")
        val dest = TafsirRepository.dumpFile(applicationContext, bookId)

        // 1. The manifest names the current dump and its checksum, and lists withdrawn books
        val file: DumpFile
        val datasetVersion: String
        val manifest = try { DumpManifest.parse(TafsirRepository.httpGet(TafsirRepository.MANIFEST_URL)) } catch (e: Exception) { null }
        if (manifest != null) {
            TafsirRepository.applyRemovals(applicationContext, dao, manifest.removed, manifest.removalNotice)
            if (bookId in manifest.removed) return fail(bookId, "withdrawn")
            file = manifest.tafsir[bookId] ?: return fail(bookId, "unavailable")
            datasetVersion = manifest.version
        } else {
            // Offline resume of an import whose dump is already on the device and verified
            val sha = start.importSha256
            if (sha == null || !DumpDownloader.verified(dest, sha)) return retryOr(bookId, "network")
            file = DumpFile(dest.name, bookId, start.title, dest.length(), start.builtAt ?: "", sha)
            datasetVersion = start.datasetVersion ?: ""
        }

        // 2. Resume the pending import if it is for this very dump; otherwise start a fresh generation
        var b = dao.book(bookId) ?: return Result.failure()
        if (b.importGeneration == 0 || b.importSha256 != file.sha256) {
            if (b.importGeneration > 0 && b.importGeneration != b.activeGeneration) dao.deleteGeneration(bookId, b.importGeneration)
            b = b.copy(importGeneration = maxOf(b.activeGeneration, b.importGeneration) + 1, importedEntries = 0, importSha256 = file.sha256)
            dao.upsert(b)
        }

        // 3. Download (resumable) and verify the SHA-256 before anything is imported
        setState(bookId, TafsirBookEntity.STATE_DOWNLOADING, 0)
        var last = -1
        try {
            DumpDownloader.download(DUMPS_URL(file.name), dest, file.sha256, onBytes = { done, total ->
                val p = if (total > 0) (done * 1000 / total).toInt() else 0
                if (p / 20 != last / 20) { last = p; setState(bookId, TafsirBookEntity.STATE_DOWNLOADING, p) }
            }, stopped = { isStopped })
        } catch (e: DumpDownloader.InsufficientStorage) { return fail(bookId, "storage") }
        catch (e: DumpDownloader.Gone) { return fail(bookId, "unavailable") }
        catch (e: DumpDownloader.ChecksumMismatch) { return retryOr(bookId, "checksum") }
        catch (e: IOException) { if (isStopped) return Result.retry(); return retryOr(bookId, "network") }
        if (!DumpDownloader.verified(dest, file.sha256)) { dest.delete(); return retryOr(bookId, "checksum") }

        // 4. Import in batches; each batch commits with its checkpoint
        setState(bookId, TafsirBookEntity.STATE_IMPORTING, (b.importedEntries * 1000L / TafsirRepository.AYAH_COUNT).toInt())
        val gen = b.importGeneration
        val (meta, entries) = try {
            TafsirImporter.import(dest, bookId, gen, b.importedEntries, RoomTafsirImportStore(dao), cancelled = { isStopped })
        } catch (e: TafsirImporter.Cancelled) {
            return Result.retry()
        } catch (e: TafsirImporter.Invalid) {
            dao.deleteGeneration(bookId, gen)
            dao.book(bookId)?.let { dao.upsert(it.copy(importGeneration = 0, importedEntries = 0, importSha256 = null)) }
            dest.delete()
            return fail(bookId, "invalid")
        } catch (e: IOException) {
            return retryOr(bookId, "import")
        }

        // 5. Switch the book to the new text, preserving its provenance, and drop older text in the same transaction
        val now = dao.book(bookId) ?: return Result.failure()
        val info = TafsirCatalog.info(bookId)
        dao.activate(now.copy(
            title = meta.title.ifBlank { info?.title ?: now.title }, author = info?.author ?: meta.author ?: now.author,
            authorFull = meta.authorFull, language = meta.language ?: "ar", publisher = meta.publisher,
            license = meta.license, licenseVersion = meta.licenseVersion, datasetVersion = datasetVersion, builtAt = file.builtAt,
            fileName = file.name, bytes = file.bytes, sha256 = file.sha256,
            activeGeneration = gen, entryCount = entries, importGeneration = 0, importedEntries = 0, importSha256 = null,
            state = TafsirBookEntity.STATE_IDLE, progress = 0, error = null, updateAvailable = false,
            syncedAt = file.builtAt.take(10).ifBlank { null }, updatedAt = System.currentTimeMillis()
        ))
        dest.delete()
        return Result.success()
    }

    private suspend fun sync(): Result {
        val held = dao.booksNow().filter { it.available }
        val manifest = try { DumpManifest.parse(TafsirRepository.httpGet(TafsirRepository.MANIFEST_URL)) } catch (e: Exception) { return if (runAttemptCount < 3) Result.retry() else Result.failure() }
        TafsirRepository.applyRemovals(applicationContext, dao, manifest.removed, manifest.removalNotice)
        for (b in held) {
            val f = manifest.tafsir[b.id] ?: continue
            if (f.sha256 != b.sha256 && f.builtAt > (b.builtAt ?: "")) dao.book(b.id)?.let { dao.upsert(it.copy(updateAvailable = true)) }
        }
        val current = dao.booksNow().filter { it.available }
        if (current.isEmpty()) return Result.success()
        val since = current.mapNotNull { it.syncedAt }.minOrNull() ?: return Result.success()
        val changes = try { TafsirChanges.parse(TafsirRepository.httpGet("${TafsirRepository.API}/changes?since=$since")) }
            catch (e: DumpDownloader.Gone) { null } // e.g. "since" older than a year: a fresh dump is the way to update
            catch (e: Exception) { return if (runAttemptCount < 3) Result.retry() else Result.failure() }
        if (changes == null) {
            current.forEach { b -> dao.upsert(b.copy(updateAvailable = true)) }
            return Result.success()
        }
        TafsirRepository.applyRemovals(applicationContext, dao, changes.removed, changes.removalNotice)
        var budget = MAX_REFETCH
        for (b0 in dao.booksNow().filter { it.available }) {
            val refs = changes.corrected[b0.id].orEmpty()
            if (changes.truncated || refs.size > budget) { dao.upsert(b0.copy(updateAvailable = true)); continue }
            var ok = true
            for (r in refs.sorted()) {
                if (isStopped) return Result.retry()
                val parts = try {
                    TafsirChanges.parseAyahBook(TafsirRepository.httpGet("${TafsirRepository.API}/ayah/${r.surah}/${r.ayah}/book/${b0.id}"), b0.id)
                } catch (e: Exception) { null }
                budget--
                if (parts == null) { ok = false; continue }
                dao.replaceAyah(b0.id, b0.activeGeneration, r.surah, r.ayah, parts)
                delay(REFETCH_SPACING_MS) // well under Quranpedia's 120 requests/minute
            }
            if (ok) dao.book(b0.id)?.let { dao.upsert(it.copy(syncedAt = changes.until.ifBlank { it.syncedAt })) }
        }
        return Result.success()
    }

    companion object {
        /** Corrections fetched one ayah at a time per sync; more than this and the user is offered the fresh dump instead. */
        const val MAX_REFETCH = 100
        const val REFETCH_SPACING_MS = 700L
        @Suppress("FunctionName") fun DUMPS_URL(name: String) = TafsirRepository.DUMPS_URL + name
    }
}

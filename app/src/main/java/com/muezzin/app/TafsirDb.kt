package com.muezzin.app

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.room.migration.Migration
import kotlinx.coroutines.flow.Flow

/**
 * One Tafsir book on this device, with its provenance (source, licence, dump version, checksum) and its import state.
 * Text is readable offline exactly when [activeGeneration] > 0 and the book is not [withdrawn].
 *
 * Generations: an import (first download or an update) writes into [importGeneration]; only when it is complete does it
 * become [activeGeneration] and the older text is dropped, in one transaction. So an update never leaves a book half
 * replaced, and an interrupted import resumes from [importedEntries].
 */
@Entity(tableName = "tafsir_books")
data class TafsirBookEntity(
    @PrimaryKey val id: Int,
    val title: String,
    val author: String,
    val authorFull: String? = null,
    val language: String = "ar",
    val publisher: String? = null,
    val source: String = TafsirCatalog.SOURCE,
    val sourceUrl: String = TafsirCatalog.SOURCE_URL,
    /** The licence text carried in the dump file, and its version (the dump's build date). */
    val license: String? = null,
    val licenseVersion: String? = null,
    /** The manifest version, built_at, file name, size and SHA-256 of the dump the active text came from. */
    val datasetVersion: String? = null,
    val builtAt: String? = null,
    val fileName: String? = null,
    val bytes: Long = 0,
    val sha256: String? = null,
    val activeGeneration: Int = 0,
    val entryCount: Int = 0,
    val importGeneration: Int = 0,
    val importedEntries: Int = 0,
    /** The SHA-256 of the dump [importGeneration] is being built from: a different dump restarts the import. */
    val importSha256: String? = null,
    /** idle, queued, downloading, importing, failed. */
    val state: String = STATE_IDLE,
    /** 0..1000 while downloading or importing. */
    val progress: Int = 0,
    val error: String? = null,
    /** Withdrawn by Quranpedia for copyright reasons: its text has been removed from the device and it cannot be downloaded. */
    val withdrawn: Boolean = false,
    val withdrawnNotice: String? = null,
    /** The date (yyyy-MM-dd) the text is known to be current to, for /v1/changes?since=. */
    val syncedAt: String? = null,
    val updateAvailable: Boolean = false,
    val updatedAt: Long = 0,
) {
    val available: Boolean get() = activeGeneration > 0 && !withdrawn
    val busy: Boolean get() = state == STATE_QUEUED || state == STATE_DOWNLOADING || state == STATE_IMPORTING

    companion object {
        const val STATE_IDLE = "idle"
        const val STATE_QUEUED = "queued"
        const val STATE_DOWNLOADING = "downloading"
        const val STATE_IMPORTING = "importing"
        const val STATE_FAILED = "failed"
    }
}

/** One paragraph of a book's commentary on one ayah. The primary key prefix (book, generation, surah, ayah) serves every lookup. */
@Entity(tableName = "tafsir_entries", primaryKeys = ["bookId", "generation", "surah", "ayah", "part"])
data class TafsirEntryEntity(val bookId: Int, val generation: Int, val surah: Int, val ayah: Int, val part: Int, val text: String)

@Dao
abstract class TafsirDao {
    @Query("SELECT * FROM tafsir_books ORDER BY id")
    abstract fun books(): Flow<List<TafsirBookEntity>>

    @Query("SELECT * FROM tafsir_books ORDER BY id")
    abstract fun booksNow(): List<TafsirBookEntity>

    @Query("SELECT * FROM tafsir_books WHERE id = :id")
    abstract fun book(id: Int): TafsirBookEntity?

    @Upsert
    abstract fun upsert(b: TafsirBookEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract fun insertEntries(rows: List<TafsirEntryEntity>)

    @Query("SELECT text FROM tafsir_entries WHERE bookId = :book AND generation = :gen AND surah = :surah AND ayah = :ayah ORDER BY part")
    abstract fun texts(book: Int, gen: Int, surah: Int, ayah: Int): List<String>

    /** The closest ayah at or before [ayah] in [surah] that has commentary (see [TafsirMapping]). */
    @Query("SELECT MAX(ayah) FROM tafsir_entries WHERE bookId = :book AND generation = :gen AND surah = :surah AND ayah <= :ayah")
    abstract fun sourceAyah(book: Int, gen: Int, surah: Int, ayah: Int): Int?

    @Query("SELECT COUNT(*) FROM tafsir_entries WHERE bookId = :book AND generation = :gen")
    abstract fun countRows(book: Int, gen: Int): Int

    @Query("DELETE FROM tafsir_entries WHERE bookId = :book AND generation = :gen")
    abstract fun deleteGeneration(book: Int, gen: Int)

    @Query("DELETE FROM tafsir_entries WHERE bookId = :book AND generation != :keep")
    abstract fun deleteOtherGenerations(book: Int, keep: Int)

    @Query("DELETE FROM tafsir_entries WHERE bookId = :book")
    abstract fun deleteAllEntries(book: Int)

    @Query("DELETE FROM tafsir_entries WHERE bookId = :book AND generation = :gen AND surah = :surah AND ayah = :ayah")
    abstract fun deleteAyah(book: Int, gen: Int, surah: Int, ayah: Int)

    @Query("UPDATE tafsir_books SET importedEntries = :processed, progress = :progress, updatedAt = :now WHERE id = :book AND importGeneration = :gen")
    abstract fun setImported(book: Int, gen: Int, processed: Int, progress: Int, now: Long)

    /** A batch of rows and the import checkpoint, committed together. */
    @Transaction
    open fun writeBatch(book: Int, gen: Int, rows: List<TafsirRow>, processed: Int, progress: Int) {
        insertEntries(rows.map { TafsirEntryEntity(book, gen, it.surah, it.ayah, it.part, it.text) })
        setImported(book, gen, processed, progress, System.currentTimeMillis())
    }

    /** Makes a finished import the book's text and drops every other generation, in one transaction. */
    @Transaction
    open fun activate(updated: TafsirBookEntity) {
        upsert(updated)
        deleteOtherGenerations(updated.id, updated.activeGeneration)
    }

    /** Replaces one ayah's commentary in the active text (a correction from /v1/changes). */
    @Transaction
    open fun replaceAyah(book: Int, gen: Int, surah: Int, ayah: Int, parts: List<String>) {
        deleteAyah(book, gen, surah, ayah)
        insertEntries(parts.mapIndexed { i, t -> TafsirEntryEntity(book, gen, surah, ayah, i, t) })
    }

    /** Removes the text of a book (the user's explicit delete, or Quranpedia's mandatory withdrawal) and records why. */
    @Transaction
    open fun removeText(updated: TafsirBookEntity) {
        deleteAllEntries(updated.id)
        upsert(updated)
    }
}

/**
 * The offline Tafsir database. Version history (every version's schema is exported to app/schemas and kept forever):
 *   1 — tafsir_books, tafsir_entries.
 * A schema change must raise [version] and add an explicit [Migration] to [MIGRATIONS]; there is deliberately no
 * destructive fallback, so an app update can never silently wipe downloaded Tafsir.
 */
@Database(entities = [TafsirBookEntity::class, TafsirEntryEntity::class], version = TafsirDatabase.VERSION, exportSchema = true)
abstract class TafsirDatabase : RoomDatabase() {
    abstract fun dao(): TafsirDao

    companion object {
        const val VERSION = 1
        const val NAME = "tafsir.db"

        /** Explicit migrations, one per version step. Empty while the schema is at version 1. */
        val MIGRATIONS: Array<Migration> = arrayOf()

        @Volatile private var instance: TafsirDatabase? = null

        fun get(ctx: Context): TafsirDatabase = instance ?: synchronized(this) {
            instance ?: build(ctx.applicationContext, NAME).also { instance = it }
        }

        fun build(ctx: Context, name: String?): TafsirDatabase =
            (if (name == null) Room.inMemoryDatabaseBuilder(ctx, TafsirDatabase::class.java) else Room.databaseBuilder(ctx, TafsirDatabase::class.java, name))
                .addMigrations(*MIGRATIONS)
                .build()
    }
}

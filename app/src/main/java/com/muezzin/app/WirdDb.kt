package com.muezzin.app

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow

/**
 * A daily wird (ورد): a Quran reading target, or a dhikr repetition target, with its reminder settings.
 * The Quran position ([cursorSurah]:[cursorAyah]) is the next place to read; it moves only when the user records reading.
 */
@Entity(tableName = "wirds")
data class WirdEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: WirdKind,
    val title: String,
    /** Quran only. */
    val unit: QuranUnit = QuranUnit.PAGE,
    /** Quran: steps of [unit] per day (juz in halves). Adhkar: repetitions per day. */
    val target: Int,
    /** Adhkar: a custom text, or null when [dhikrRef] ("category:index") points at a dhikr of the app. */
    val dhikrText: String? = null,
    val dhikrRef: String? = null,
    val reminderMode: ReminderMode = ReminderMode.NONE,
    val onceMinute: Int = WirdReminders.DEFAULT_ONCE_MINUTE,
    val multiCount: Int = WirdReminders.DEFAULT_MULTI,
    val paused: Boolean = false,
    val cursorSurah: Int = 1,
    val cursorAyah: Int = 1,
    val createdAt: Long = 0
) {
    val cursor get() = AyahRef(cursorSurah, cursorAyah)
}

/**
 * One wird on one local calendar day. The primary key makes a second record for the same day impossible; later days
 * add rows and never touch earlier ones. [target] and [unit] are what applied that day, so history stays right after
 * the wird is edited. [startSurah]:[startAyah] is the Quran position the day began at (the position is always
 * derived from it and [done], so undoing is exact).
 */
@Entity(
    tableName = "wird_progress",
    primaryKeys = ["wirdId", "epochDay"],
    foreignKeys = [ForeignKey(entity = WirdEntity::class, parentColumns = ["id"], childColumns = ["wirdId"], onDelete = ForeignKey.CASCADE)]
)
data class WirdProgressEntity(
    val wirdId: Long,
    val epochDay: Long,
    val done: Int,
    val target: Int,
    val unit: QuranUnit,
    val startSurah: Int = 1,
    val startAyah: Int = 1
) {
    val start get() = AyahRef(startSurah, startAyah)
    val complete get() = WirdProgress.isComplete(done, target)
}

@Dao
interface WirdDao {
    @Query("SELECT * FROM wirds ORDER BY id")
    fun observeAll(): Flow<List<WirdEntity>>

    @Query("SELECT * FROM wirds ORDER BY id")
    suspend fun all(): List<WirdEntity>

    @Query("SELECT * FROM wirds WHERE id = :id")
    suspend fun get(id: Long): WirdEntity?

    @Insert
    suspend fun insert(w: WirdEntity): Long

    @Update
    suspend fun update(w: WirdEntity)

    @Query("DELETE FROM wirds WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM wird_progress WHERE epochDay >= :fromDay")
    fun observeProgressSince(fromDay: Long): Flow<List<WirdProgressEntity>>

    @Query("SELECT * FROM wird_progress WHERE wirdId = :id AND epochDay = :day")
    suspend fun progress(id: Long, day: Long): WirdProgressEntity?

    @Upsert
    suspend fun putProgress(p: WirdProgressEntity)
}

/** The storage the repository needs, so its rules are tested with an in-memory copy (the Room one is [RoomWirdStorage]). */
interface WirdStorage {
    fun observeAll(): Flow<List<WirdEntity>>
    fun observeProgressSince(fromDay: Long): Flow<List<WirdProgressEntity>>
    suspend fun all(): List<WirdEntity>
    suspend fun get(id: Long): WirdEntity?
    suspend fun insert(w: WirdEntity): Long
    suspend fun update(w: WirdEntity)
    suspend fun delete(id: Long)
    suspend fun progress(id: Long, day: Long): WirdProgressEntity?
    suspend fun putProgress(p: WirdProgressEntity)
    /** Everything inside succeeds or nothing is written. */
    suspend fun <T> atomically(block: suspend () -> T): T
}

class RoomWirdStorage(private val db: WirdDatabase) : WirdStorage {
    private val dao = db.dao()
    override fun observeAll() = dao.observeAll()
    override fun observeProgressSince(fromDay: Long) = dao.observeProgressSince(fromDay)
    override suspend fun all() = dao.all()
    override suspend fun get(id: Long) = dao.get(id)
    override suspend fun insert(w: WirdEntity) = dao.insert(w)
    override suspend fun update(w: WirdEntity) = dao.update(w)
    override suspend fun delete(id: Long) = dao.delete(id)
    override suspend fun progress(id: Long, day: Long) = dao.progress(id, day)
    override suspend fun putProgress(p: WirdProgressEntity) = dao.putProgress(p)
    override suspend fun <T> atomically(block: suspend () -> T): T = db.withTransaction { block() }
}

/**
 * The wird database (its own file, so the Tafsir database and its migrations are untouched). Version history (every
 * version's schema is exported to app/schemas and kept):
 *   1 — wirds, wird_progress.
 * A schema change must raise [VERSION] and add an explicit [Migration]; there is deliberately no destructive fallback,
 * so an app update can never wipe the user's wirds or their history.
 */
@Database(entities = [WirdEntity::class, WirdProgressEntity::class], version = WirdDatabase.VERSION, exportSchema = true)
abstract class WirdDatabase : RoomDatabase() {
    abstract fun dao(): WirdDao

    companion object {
        const val VERSION = 1
        const val NAME = "wird.db"

        val MIGRATIONS: Array<Migration> = arrayOf()

        @Volatile private var instance: WirdDatabase? = null

        fun get(ctx: Context): WirdDatabase = instance ?: synchronized(this) {
            instance ?: build(ctx.applicationContext, NAME).also { instance = it }
        }

        fun build(ctx: Context, name: String?): WirdDatabase =
            (if (name == null) Room.inMemoryDatabaseBuilder(ctx, WirdDatabase::class.java) else Room.databaseBuilder(ctx, WirdDatabase::class.java, name))
                .addMigrations(*MIGRATIONS)
                .build()
    }
}

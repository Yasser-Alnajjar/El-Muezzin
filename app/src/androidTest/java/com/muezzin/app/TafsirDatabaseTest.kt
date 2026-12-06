package com.muezzin.app

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Room on a real SQLite: queries, transactions, and that the stored Tafsir survives reopening and schema validation. */
@RunWith(AndroidJUnit4::class)
class TafsirDatabaseTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "tafsir-test.db"

    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), TafsirDatabase::class.java)

    @After fun tearDown() { ctx.deleteDatabase(name) }

    private fun install(dao: TafsirDao, id: Int = 272) {
        dao.upsert(TafsirBookEntity(id, "تفسير الجلالين", "المحلي", importGeneration = 1))
        dao.writeBatch(id, 1, listOf(TafsirRow(2, 254, 0, "أ"), TafsirRow(2, 255, 0, "آية الكرسي"), TafsirRow(2, 255, 1, "تتمة")), 3, 1000)
        dao.activate(dao.book(id)!!.copy(activeGeneration = 1, importGeneration = 0, license = "الرخصة", licenseVersion = "2026-08-10",
            datasetVersion = "2026-12-01", sha256 = "ab".repeat(32), builtAt = "2026-08-10T20:38:23+00:00"))
    }

    @Test fun lookupWorksFromTheDatabaseAlone() {
        val db = TafsirDatabase.build(ctx, null)
        val dao = db.dao()
        install(dao)
        val r = TafsirRepository.lookupNow(dao, 272, AyahRef(2, 255))!!
        assertEquals(listOf("آية الكرسي", "تتمة"), r.parts)
        val shared = TafsirRepository.lookupNow(dao, 272, AyahRef(2, 256))!!
        assertEquals(255, shared.sourceAyah)
        assertTrue(TafsirRepository.lookupNow(dao, 272, AyahRef(3, 1))!!.parts.isEmpty())
        assertNull(TafsirRepository.lookupNow(dao, 136, AyahRef(2, 255)))
        db.close()
    }

    @Test fun anImportCheckpointIsCommittedWithItsBatch() {
        val db = TafsirDatabase.build(ctx, null)
        val dao = db.dao()
        dao.upsert(TafsirBookEntity(136, "ابن كثير", "ابن كثير", importGeneration = 1))
        dao.writeBatch(136, 1, listOf(TafsirRow(1, 1, 0, "x")), 200, 32)
        assertEquals(200, dao.book(136)!!.importedEntries)
        assertEquals(1, dao.countRows(136, 1))
        assertFalse("not readable until activated", dao.book(136)!!.available)
        db.close()
    }

    @Test fun deletingOneBookLeavesTheOthers() {
        val db = TafsirDatabase.build(ctx, null)
        val dao = db.dao()
        install(dao, 272); install(dao, 136)
        dao.removeText(dao.book(272)!!.copy(activeGeneration = 0))
        assertNull(TafsirRepository.lookupNow(dao, 272, AyahRef(2, 255)))
        assertEquals(listOf("آية الكرسي", "تتمة"), TafsirRepository.lookupNow(dao, 136, AyahRef(2, 255))!!.parts)
        db.close()
    }

    /** What an app update does: the process ends, the new version opens the same file with its migrations. */
    @Test fun downloadedTafsirSurvivesReopeningTheDatabase() {
        val first = TafsirDatabase.build(ctx, name)
        install(first.dao())
        first.close()
        val again = Room.databaseBuilder(ctx, TafsirDatabase::class.java, name).addMigrations(*TafsirDatabase.MIGRATIONS).build()
        val b = again.dao().book(272)!!
        assertTrue(b.available)
        assertEquals("2026-08-10", b.licenseVersion)
        assertEquals("الرخصة", b.license)
        assertEquals(TafsirCatalog.SOURCE, b.source)
        assertEquals(listOf("آية الكرسي", "تتمة"), TafsirRepository.lookupNow(again.dao(), 272, AyahRef(2, 255))!!.parts)
        again.close()
    }

    /** The exported schema of every version matches what the code creates; upgrading runs only explicit migrations. */
    @Test fun schemaVersionsAndMigrationsKeepData() {
        // Create the database at version 1 straight from the exported schema (as a user's device has it)
        helper.createDatabase(name, 1).apply {
            execSQL("INSERT INTO tafsir_books (id, title, author, language, source, sourceUrl, bytes, activeGeneration, entryCount, importGeneration, importedEntries, state, progress, withdrawn, updateAvailable, updatedAt) " +
                "VALUES (272, 'تفسير الجلالين', 'المحلي', 'ar', 'Quranpedia', 'https://quranpedia.net', 0, 1, 1, 0, 0, 'idle', 0, 0, 0, 0)")
            execSQL("INSERT INTO tafsir_entries (bookId, generation, surah, ayah, part, text) VALUES (272, 1, 1, 2, 0, 'الحمد لله')")
            close()
        }
        // Validate (and migrate, once later versions exist) to the current version with the app's explicit migrations
        helper.runMigrationsAndValidate(name, TafsirDatabase.VERSION, true, *TafsirDatabase.MIGRATIONS).close()
        val db = Room.databaseBuilder(ctx, TafsirDatabase::class.java, name).addMigrations(*TafsirDatabase.MIGRATIONS).build()
        assertEquals(listOf("الحمد لله"), TafsirRepository.lookupNow(db.dao(), 272, AyahRef(1, 2))!!.parts)
        db.close()
        // Every step from 1 to the current version has an explicit migration (none needed while the version is 1)
        val steps = TafsirDatabase.MIGRATIONS.map { it.startVersion to it.endVersion }
        assertEquals((1 until TafsirDatabase.VERSION).map { it to it + 1 }, steps)
    }
}

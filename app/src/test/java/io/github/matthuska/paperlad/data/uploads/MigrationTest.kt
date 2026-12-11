package io.github.matthuska.paperlad.data.uploads

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Upgrading the app must keep the uploads already on the phone. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Test fun `1 to 2 keeps uploads and adds documentId`() {
        helper.createDatabase(DB, 1).use { db ->
            db.execSQL(
                "INSERT INTO uploads (id, fileName, title, pageCount, createdAt, status, taskId, error, attempts) " +
                    "VALUES (7, 'Scan.pdf', 'Gas bill', 2, 1000, 'UPLOADED', 'task-1', NULL, 1)",
            )
        }

        helper.runMigrationsAndValidate(DB, 2, true).use { db ->
            db.query("SELECT fileName, title, status, taskId, documentId FROM uploads WHERE id = 7").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Scan.pdf", c.getString(0))
                assertEquals("Gas bill", c.getString(1))
                assertEquals("UPLOADED", c.getString(2))
                assertEquals("task-1", c.getString(3))
                assertTrue(c.isNull(4))
            }
        }
    }

    @Test fun `2 to 3 adds empty tag lists`() {
        helper.createDatabase(DB, 2).use { db ->
            db.execSQL(
                "INSERT INTO uploads (id, fileName, title, pageCount, createdAt, status, taskId, error, attempts, documentId) " +
                    "VALUES (8, 'Scan.pdf', NULL, 1, 1000, 'CONSUMED', 'task-2', NULL, 1, 99)",
            )
        }
        helper.runMigrationsAndValidate(DB, 3, true).use { db ->
            db.query("SELECT documentId, tagIds FROM uploads WHERE id = 8").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(99, c.getInt(0))
                assertEquals("", c.getString(1))
            }
        }
    }

    @Test fun `3 to 4 marks existing uploads as having text`() {
        helper.createDatabase(DB, 3).use { db ->
            db.execSQL(
                "INSERT INTO uploads (id, fileName, title, pageCount, createdAt, status, taskId, error, attempts, documentId, tagIds) " +
                    "VALUES (9, 'Scan.pdf', NULL, 2, 1000, 'CONSUMED', 'task-3', NULL, 1, 100, '3')",
            )
        }
        helper.runMigrationsAndValidate(DB, 4, true).use { db ->
            db.query("SELECT tagIds, lowText FROM uploads WHERE id = 9").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("3", c.getString(0))
                assertEquals(0, c.getInt(1))
            }
        }
    }

    @Test fun `tag ids round-trip through the converter`() {
        val converters = Converters()
        assertEquals("3,14", converters.fromIds(listOf(3, 14)))
        assertEquals(listOf(3, 14), converters.toIds("3,14"))
        assertEquals(emptyList<Int>(), converters.toIds(""))
    }

    private companion object {
        const val DB = "migration-test"
    }
}

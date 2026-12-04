package pasac.sleepino.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SleepDatabaseMigrationTest {
 @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), SleepDatabase::class.java)

 @Test fun migrationFrom1PreservesHistoryAndRoutineCompletions() {
  val name = "sleep-migration-1-2"
  val first = BedtimeEntity("2026-11-28", "2026-11-28", 1_795_900_000_000L, 1_795_901_000_000L, 2)
  val second = BedtimeEntity("2026-11-29", "2026-11-29", 1_795_986_400_000L, 1_795_986_000_000L, 0)
  helper.createDatabase(name, 1).use { db ->
   for (entry in listOf(first, second)) {
    db.execSQL(
     "INSERT INTO bedtimes (`key`, ownerDate, scheduled, confirmed, snoozes) VALUES (?, ?, ?, ?, ?)",
     arrayOf<Any>(entry.key, entry.ownerDate, entry.scheduled, entry.confirmed, entry.snoozes)
    )
   }
   db.execSQL(
    "INSERT INTO routine_completions (ownerDate, itemId, completed) VALUES (?, ?, ?)",
    arrayOf<Any>(first.ownerDate, "teeth", first.confirmed)
   )
  }
  helper.runMigrationsAndValidate(name, 2, true, MIGRATION_1_2).use { db ->
   db.query("SELECT `key`, ownerDate, scheduled, confirmed, snoozes, manual, unscheduled FROM bedtimes ORDER BY `key`").use { cursor ->
    assertEquals(2, cursor.count)
    for (entry in listOf(first, second)) {
     assertTrue(cursor.moveToNext())
     assertEquals(entry.key, cursor.getString(0))
     assertEquals(entry.ownerDate, cursor.getString(1))
     assertEquals(entry.scheduled, cursor.getLong(2))
     assertEquals(entry.confirmed, cursor.getLong(3))
     assertEquals(entry.snoozes, cursor.getInt(4))
     assertEquals(0, cursor.getInt(5))
     assertEquals(0, cursor.getInt(6))
    }
   }
   db.query("SELECT ownerDate, itemId, completed FROM routine_completions").use { cursor ->
    assertTrue(cursor.moveToFirst())
    assertEquals(first.ownerDate, cursor.getString(0))
    assertEquals("teeth", cursor.getString(1))
    assertEquals(first.confirmed, cursor.getLong(2))
    assertFalse(cursor.moveToNext())
   }
  }
 }
}

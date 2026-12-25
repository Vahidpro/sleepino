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

 @Test fun migrationFrom2To3AddsNullableWakeAndQualityColumns() {
  val name = "sleep-migration-2-3"
  val entry = BedtimeEntity("2026-11-28", "2026-11-28", 1_795_900_000_000L, 1_795_901_000_000L, 1, manual = true, unscheduled = false)
  helper.createDatabase(name, 2).use { db ->
   db.execSQL(
    "INSERT INTO bedtimes (`key`, ownerDate, scheduled, confirmed, snoozes, manual, unscheduled) VALUES (?, ?, ?, ?, ?, ?, ?)",
    arrayOf<Any>(entry.key, entry.ownerDate, entry.scheduled, entry.confirmed, entry.snoozes, 1, 0)
   )
  }
  helper.runMigrationsAndValidate(name, 3, true, MIGRATION_2_3).use { db ->
   db.query("SELECT `key`, ownerDate, scheduled, confirmed, snoozes, manual, unscheduled, wakeConfirmed, quality FROM bedtimes").use { cursor ->
    assertTrue(cursor.moveToFirst())
    assertEquals(entry.key, cursor.getString(0))
    assertEquals(1, cursor.getInt(5))
    assertEquals(0, cursor.getInt(6))
    assertTrue(cursor.isNull(7))
    assertTrue(cursor.isNull(8))
    assertFalse(cursor.moveToNext())
   }
  }
 }

 @Test fun migrationFrom1To3ChainPreservesAllData() {
  val name = "sleep-migration-1-3"
  helper.createDatabase(name, 1).use { db ->
   db.execSQL(
    "INSERT INTO bedtimes (`key`, ownerDate, scheduled, confirmed, snoozes) VALUES (?, ?, ?, ?, ?)",
    arrayOf<Any>("2026-11-29", "2026-11-29", 1_795_986_400_000L, 1_795_986_000_000L, 0)
   )
  }
  helper.runMigrationsAndValidate(name, 3, true, MIGRATION_1_2, MIGRATION_2_3).use { db ->
   db.query("SELECT `key`, manual, unscheduled, wakeConfirmed, quality FROM bedtimes").use { cursor ->
    assertTrue(cursor.moveToFirst())
    assertEquals("2026-11-29", cursor.getString(0))
    assertEquals(0, cursor.getInt(1))
    assertEquals(0, cursor.getInt(2))
    assertTrue(cursor.isNull(3))
    assertTrue(cursor.isNull(4))
   }
  }
 }
}

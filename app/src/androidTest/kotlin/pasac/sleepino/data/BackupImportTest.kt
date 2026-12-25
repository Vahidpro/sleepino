package pasac.sleepino.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.Clock
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackupImportTest {
 @Test fun version1WithoutBedtimeFlagsPassesImportValidation() {
  val context = InstrumentationRegistry.getInstrumentation().targetContext
  val db = Room.inMemoryDatabaseBuilder(context, SleepDatabase::class.java).build()
  try {
   val manager = BackupManager(ConfigurationStore(context), db, Clock.systemUTC(), context)
   val backup = manager.validate("""
    {
     "schemaVersion": 1,
     "createdAt": 1795902000000,
     "configuration": {},
     "history": [{
      "key": "2026-11-28",
      "ownerDate": "2026-11-28",
      "scheduled": 1795900000000,
      "confirmed": 1795901000000,
      "snoozes": 2
     }]
    }
   """.trimIndent())
   assertEquals(1, backup.schemaVersion)
   assertEquals(
    BedtimeEntity("2026-11-28", "2026-11-28", 1_795_900_000_000L, 1_795_901_000_000L, 2),
    BedtimeEntity.from(backup.history.single())
   )
  } finally {
   db.close()
  }
 }

 @Test fun wakeCheckInFieldsRoundTripAndInvalidQualityIsRejected() {
  val context = InstrumentationRegistry.getInstrumentation().targetContext
  val db = Room.inMemoryDatabaseBuilder(context, SleepDatabase::class.java).build()
  try {
   val manager = BackupManager(ConfigurationStore(context), db, Clock.systemUTC(), context)
   val valid = manager.validate("""
    {
     "schemaVersion": 1,
     "createdAt": 1795902000000,
     "configuration": {},
     "history": [{
      "key": "2026-11-28",
      "ownerDate": "2026-11-28",
      "scheduled": 1795900000000,
      "confirmed": 1795901000000,
      "snoozes": 0,
      "wakeConfirmed": 1795929800000,
      "quality": 5
     }]
    }
   """.trimIndent())
   val entity = BedtimeEntity.from(valid.history.single())
   assertEquals(1_795_929_800_000L, entity.wakeConfirmed)
   assertEquals(5, entity.quality)

   val rejected = runCatching {
    manager.validate("""
     {
      "schemaVersion": 1,
      "createdAt": 1795902000000,
      "configuration": {},
      "history": [{
       "key": "2026-11-28",
       "ownerDate": "2026-11-28",
       "scheduled": 1795900000000,
       "confirmed": 1795901000000,
       "quality": 6
      }]
     }
    """.trimIndent())
   }.isFailure
   assertEquals(true, rejected)
  } finally {
   db.close()
  }
 }
}

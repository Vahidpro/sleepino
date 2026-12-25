package pasac.sleepino.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import pasac.sleepino.R
import pasac.sleepino.core.Configuration
import pasac.sleepino.core.DateOverride
import pasac.sleepino.core.DayRule
import pasac.sleepino.core.Preferences
import pasac.sleepino.core.SleepRule
import pasac.sleepino.core.TimeSlot
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test

class EditorsTest {
 @get:Rule val compose = createComposeRule()
 private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

 @Test fun sleepEditorSavesEveryNightDirectlyWithoutApplyTrap() {
  val configuration = Configuration(prefs = Preferences(weekStart = 1, baseBedtime = 23 * 60, baseWake = 7 * 60))
  var saved: List<SleepRule>? = null
  compose.setContent {
   SleepTheme(configuration.prefs) {
    Column(Modifier.verticalScroll(rememberScrollState())) {
     SleepEditor(
      config = configuration,
      onSave = { rules, _, _, _ -> saved = rules }
     )
    }
   }
  }

  compose.onNodeWithText(context.getString(R.string.sleep_mode_every_night)).assertExists()
  compose.onNodeWithText(context.getString(R.string.save)).performScrollTo().performClick()

  compose.runOnIdle {
   val rules = checkNotNull(saved)
   check(rules.size == 7 && rules.all { it.enabled && it.bedtime == 23 * 60 && it.wake == 7 * 60 })
  }
 }

 @Test fun activityEditorSavesSelectedDaysDirectlyWithoutApplyTrap() {
  val configuration = Configuration(prefs = Preferences(weekStart = 1))
  var saved: List<DayRule>? = null
  compose.setContent {
   SleepTheme(configuration.prefs) {
    Column(Modifier.verticalScroll(rememberScrollState())) {
     ActivityEditorContent(
      initialRules = (1..7).map { DayRule(it) },
      kind = pasac.sleepino.core.Kind.WORK,
      p = configuration.prefs,
      locale = context.resources.configuration.locales[0],
      onSave = { saved = it }
     )
    }
   }
  }

  compose.onNodeWithText(context.getString(R.string.weekdays)).performScrollTo().performClick().assertIsSelected()
  compose.onNodeWithText(context.getString(R.string.save)).performScrollTo().performClick()

  compose.runOnIdle {
   val rules = checkNotNull(saved)
   check(rules.filter { it.slots.isNotEmpty() }.map { it.day } == listOf(1, 2, 3, 4, 5))
   check(rules.first().slots == listOf(TimeSlot(540, 1020)))
  }
 }

 @Test fun overrideEditorSupportsQuickDateChipsAndOneTapDayOff() {
  val prefs = Preferences(zoneId = "UTC")
  val tomorrow = LocalDate.now(prefs.zone()).plusDays(1)
  var saved: DateOverride? = null
  compose.setContent {
   SleepTheme(prefs) {
    Column(Modifier.verticalScroll(rememberScrollState())) {
     OverrideEditorContent(
      config = Configuration(prefs = prefs),
      onSaveOverride = { saved = it },
      onDeleteOverride = {}
     )
    }
   }
  }

  compose.onNodeWithText(context.getString(R.string.tomorrow)).performScrollTo().performClick().assertIsSelected()
  compose.onNodeWithText(context.getString(R.string.override_quick_day_off)).performScrollTo().performClick().assertIsSelected()
  compose.onNodeWithText(context.getString(R.string.save)).performScrollTo().performClick()

  compose.runOnIdle {
   val result = checkNotNull(saved)
   check(result.date == tomorrow.toString())
   check(result.work == emptyList<TimeSlot>())
  }
 }

 @Test fun timePickerSwitchesBetweenDialAndKeyboard() {
  var selected: Int? = null
  compose.setContent {
   SleepTheme(Preferences()) { TimeButton(R.string.bedtime, 22 * 60 + 15, Preferences()) { selected = it } }
  }

  compose.onNodeWithText(context.getString(R.string.bedtime)).performClick()
  compose.onNodeWithContentDescription(context.getString(R.string.time_keyboard)).performClick()
  compose.onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("۲۱")
  compose.onNodeWithContentDescription(context.getString(R.string.time_dial)).assertExists().performClick()
  compose.onNodeWithContentDescription(context.getString(R.string.time_keyboard)).assertExists()
  compose.onNodeWithText(context.getString(R.string.done)).performClick()
  compose.runOnIdle { check(selected == 21 * 60 + 15) }
 }
}

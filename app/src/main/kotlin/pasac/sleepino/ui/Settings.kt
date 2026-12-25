@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
package pasac.sleepino.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pasac.sleepino.BuildConfig
import pasac.sleepino.R
import pasac.sleepino.core.*
import pasac.sleepino.platform.DeviceActivity
import pasac.sleepino.platform.Notifications
import pasac.sleepino.wear.WatchConnectionDialog
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.absoluteValue

@Composable
fun PageHeader(title: Int, onBack: () -> Unit) {
 Row(
  Modifier.fillMaxWidth().padding(vertical = 8.dp),
  verticalAlignment = Alignment.CenterVertically
 ) {
  IconButton(
   onClick = onBack,
   modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
  ) {
   AppIcon(Icons.AutoMirrored.Rounded.ArrowBack, R.string.back)
  }
  Spacer(Modifier.width(4.dp))
  Text(stringResource(title), style = MaterialTheme.typography.headlineMedium)
 }
}

private enum class SettingsModal { REMINDERS, DND, APPS, TIMEZONE, LICENSES, WATCH, CAFFEINE, SKY_PREVIEW }

@Composable
fun SettingsScreen(
 s: DashboardState,
 vm: AppViewModel,
 onBack: () -> Unit,
 onEditor: (String) -> Unit,
 page: SettingsPage = SettingsPage.HUB,
 onOpenPage: (SettingsPage) -> Unit = {}
) {
 val context = LocalContext.current
 val p = s.config.prefs
 var checkPermission by remember { mutableIntStateOf(0) }
 LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { checkPermission++ }

 fun prefs(f: (Preferences) -> Preferences) { vm.update { it.copy(prefs = f(it.prefs)) } }
 fun open(intent: Intent) { runCatching { context.startActivity(intent) }.onFailure { vm.message.tryEmit(R.string.error) } }

 val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let(vm::export) }
 val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::readBackup) }
 val holidayImport = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::importHolidays) }
 val noticePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
  checkPermission++
  vm.resume()
 }
 val sound = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
  if (uri != null) {
   runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
   prefs { it.copy(soundUri = uri.toString()) }
  }
 }
 val requestNotificationAccess = {
  if (Build.VERSION.SDK_INT >= 33 &&
   ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
  ) {
   noticePermission.launch(Manifest.permission.POST_NOTIFICATIONS)
  } else {
   open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
  }
 }

 val backup by vm.pendingBackup.collectAsState()
 val needPermChecks = page == SettingsPage.HUB || page == SettingsPage.PERMISSIONS
 val notificationsAllowed by produceState<Boolean?>(null, context, checkPermission, needPermChecks) {
  value = if (needPermChecks) withContext(Dispatchers.IO) { Notifications(context).allowed() } else null
 }
 val usageAllowed by produceState<Boolean?>(null, context, checkPermission, needPermChecks) {
  value = if (needPermChecks) withContext(Dispatchers.IO) { DeviceActivity(context).hasAccess() } else null
 }
 val dndAllowed = remember(checkPermission, p.dnd, needPermChecks) {
  if (needPermChecks) vm.controller.dnd.allowed() else true
 }
 val exactAllowed = remember(checkPermission, p.preciseAlarms, needPermChecks) {
  if (needPermChecks) vm.controller.canBePrecise() else true
 }
 val holidayStatus by produceState<HolidayDataStatus?>(null, vm.holidays, p.region, s.now, p.zoneId, s.holidayRevision, page) {
  value = if (page == SettingsPage.TIME && p.region == HolidayRegion.IRAN) {
   withContext(Dispatchers.IO) { vm.holidays.getDataStatus(p.region, s.now.atZone(p.zone()).year) }
  } else null
 }

 SettingsContent(
  s = s,
  onBack = onBack,
  onEditor = onEditor,
  onUpdate = vm::update,
  notificationsAllowed = notificationsAllowed,
  usageAllowed = usageAllowed,
  dndAllowed = dndAllowed,
  exactAllowed = exactAllowed,
  holidayStatus = holidayStatus,
  pendingBackup = backup,
  onEnableDndRule = { vm.controller.dnd.enableNewRule() },
  onRequestNotifications = requestNotificationAccess,
  onOpenIntent = ::open,
  onPickSound = { sound.launch(arrayOf("audio/*")) },
  onExportBackup = { export.launch(it) },
  onImportBackup = { restore.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
  onImportHolidays = { holidayImport.launch(arrayOf("application/json", "text/plain")) },
  onConfirmRestore = vm::restore,
  onDismissRestore = { vm.pendingBackup.value = null },
  onReset = vm::reset,
  page = page,
  onOpenPage = onOpenPage
 )
}

@Composable
internal fun SettingsContent(
 s: DashboardState,
 onBack: () -> Unit,
 onEditor: (String) -> Unit,
 onUpdate: ((Configuration) -> Configuration) -> Unit = {},
 notificationsAllowed: Boolean? = true,
 usageAllowed: Boolean? = true,
 dndAllowed: Boolean = true,
 exactAllowed: Boolean = true,
 holidayStatus: HolidayDataStatus? = null,
 pendingBackup: Backup? = null,
 onEnableDndRule: () -> Unit = {},
 onRequestNotifications: () -> Unit = {},
 onOpenIntent: (Intent) -> Unit = {},
 onPickSound: () -> Unit = {},
 onExportBackup: (String) -> Unit = {},
 onImportBackup: () -> Unit = {},
 onImportHolidays: () -> Unit = {},
 onConfirmRestore: () -> Unit = {},
 onDismissRestore: () -> Unit = {},
 onReset: () -> Unit = {},
 initialScrollIndex: Int = 0,
 page: SettingsPage = SettingsPage.HUB,
 onOpenPage: (SettingsPage) -> Unit = {}
) {
 val context = LocalContext.current
 val p = s.config.prefs
 val locale = LocalConfiguration.current.locales[0]
 var activeModal by rememberSaveable { mutableStateOf<SettingsModal?>(null) }
 var reset by remember { mutableStateOf(false) }
 val glass = LocalLiquidGlass.current
 val reduced = LocalReducedMotion.current
 val isInspection = LocalInspectionMode.current
 val effectiveScrollIndex = if (glass && initialScrollIndex > 0) initialScrollIndex - 1 else initialScrollIndex
 val listState = rememberLazyListState(initialFirstVisibleItemIndex = effectiveScrollIndex)
 var lastCovText by remember { mutableStateOf("") }
 var prevGlass by remember { mutableStateOf(glass) }
 var glassJustEnabled by remember { mutableStateOf(false) }
 if (glass != prevGlass) {
  glassJustEnabled = glass && !prevGlass
  prevGlass = glass
 }
 val headerEntryProgress = remember { Animatable(1f) }
 LaunchedEffect(glass) {
  if (glass && glassJustEnabled && !reduced && !isInspection) {
   headerEntryProgress.snapTo(0f)
   headerEntryProgress.animateTo(1f, enterSpec(false, MotionTokens.NavMs))
  } else {
   headerEntryProgress.snapTo(1f)
  }
 }

 fun prefs(f: (Preferences) -> Preferences) { onUpdate { it.copy(prefs = f(it.prefs)) } }

 if (p.region == HolidayRegion.IRAN && holidayStatus != null) {
  val from = holidayStatus.validFrom
  val to = holidayStatus.validTo
  lastCovText = if (from != null && to != null && holidayStatus.reliable) {
   stringResource(R.string.holiday_coverage, dateText(from, p, locale, true) + " – " + dateText(to, p, locale, true))
  } else stringResource(R.string.no_coverage)
 }

 val titleRes = when (page) {
  SettingsPage.HUB -> R.string.settings
  SettingsPage.APPEARANCE -> R.string.settings_appearance_row
  SettingsPage.TIME -> R.string.settings_time_row
  SettingsPage.PERMISSIONS -> R.string.permissions_and_reliability
  SettingsPage.DATA -> R.string.data_and_about
 }

 val today = remember(s.now, p.zoneId) { s.now.atZone(p.zone()).toLocalDate() }
 val upcomingOverrides = remember(s.config.overrides, today) {
  s.config.overrides.count { runCatching { LocalDate.parse(it.date) >= today }.getOrDefault(false) }
 }
 val missingPermissionsCount =
  (if (p.notifications && notificationsAllowed == false) 1 else 0) +
   (if (p.dnd && !dndAllowed) 1 else 0) +
   (if (Build.VERSION.SDK_INT >= 31 && p.preciseAlarms && !exactAllowed) 1 else 0)

 SettingsScaffold(
  titleRes = titleRes,
  onBack = onBack,
  listState = listState,
  headerEntryProgress = headerEntryProgress.value
 ) {
  when (page) {
   SettingsPage.HUB -> {
    item(key = "attention", contentType = "banner") {
     AnimatedVisibility(
      visible = missingPermissionsCount > 0,
      enter = sectionEnter(reduced),
      exit = sectionExit(reduced)
     ) {
      InlineWarningBanner(
       text = stringResource(R.string.settings_attention_banner_title),
       actionLabel = stringResource(R.string.settings_attention_banner_action),
       onAction = { onOpenPage(SettingsPage.PERMISSIONS) }
      )
     }
    }

    // Group 1: Schedule & Routine (Quick Setup + 5 direct 1-tap editors)
    item(key = "schedule", contentType = "group") {
     SettingsSection(R.string.schedule) {
      SettingsLink(
       title = R.string.quick_setup,
       subtitle = stringResource(R.string.quick_setup_subtitle),
       icon = Icons.Rounded.AutoFixHigh,
       iconTint = MaterialTheme.colorScheme.primary
      ) { onEditor("quick_setup") }
      RowDivider()
      SettingsLink(
       title = R.string.sleep_schedule,
       subtitle = sleepScheduleSummary(s.config, p, locale, context),
       icon = Icons.Rounded.Bedtime,
       iconTint = SleepColor
      ) { onEditor("sleep") }
      RowDivider()
      SettingsLink(
       title = R.string.work_schedule,
       subtitle = activityScheduleSummary(s.config.work, p, locale, context),
       icon = Icons.Rounded.WorkOutline,
       iconTint = WorkColor
      ) { onEditor("work") }
      RowDivider()
      SettingsLink(
       title = R.string.exercise_schedule,
       subtitle = activityScheduleSummary(s.config.exercise, p, locale, context),
       icon = Icons.Rounded.FitnessCenter,
       iconTint = ExerciseColor
      ) { onEditor("exercise") }
      RowDivider()
      SettingsLink(
       title = R.string.thinking_schedule,
       subtitle = activityScheduleSummary(s.config.thinking, p, locale, context),
       icon = Icons.Rounded.SelfImprovement,
       iconTint = ThinkingColor
      ) { onEditor("thinking") }
      RowDivider()
      SettingsLink(
       title = R.string.overrides,
       subtitle = if (upcomingOverrides > 0) stringResource(R.string.upcoming_count, number(upcomingOverrides, p, locale))
       else stringResource(R.string.override_subtitle_empty),
       icon = Icons.Rounded.EventBusy,
       iconTint = LateColor
      ) { onEditor("overrides") }
      RowDivider()
      SettingsLink(
       title = R.string.bedtime_routine,
       subtitle = stringResource(
        R.string.routine_items_summary,
        number(s.config.routine.size, p, locale),
        number(p.routineLeadMinutes, p, locale)
       ),
       icon = Icons.Rounded.Checklist,
       iconTint = FreeColor
      ) { onEditor("routine") }
     }
    }

    // Group 2: Reminders & Focus (4 rows)
    item(key = "reminders", contentType = "group") {
     SettingsSection(R.string.reminders_and_focus) {
      val reminderSubtitle = when {
       p.notifications && notificationsAllowed == false -> stringResource(R.string.notifications_blocked)
       !p.notifications -> stringResource(R.string.off)
       else -> remindersSummary(s.config, p, locale, context)
      }
      val reminderColor = if (p.notifications && notificationsAllowed == false) WarningAmber
      else MaterialTheme.colorScheme.onSurfaceVariant

      SplitSwitchRow(
       title = R.string.bedtime_reminders,
       subtitle = reminderSubtitle,
       subtitleColor = reminderColor,
       checked = p.notifications,
       icon = Icons.Rounded.NotificationsActive,
       iconTint = MaterialTheme.colorScheme.primary,
       onClick = { activeModal = SettingsModal.REMINDERS },
       onCheckedChange = { prefs { p0 -> p0.copy(notifications = it) } }
      )
      RowDivider()

      val dndSubtitle = when {
       !p.dnd -> stringResource(R.string.off)
       !dndAllowed -> stringResource(R.string.needs_access)
       else -> stringResource(
        R.string.dnd_summary,
        offsetLabel(p.dndStartOffset, p, locale, context),
        minutesText(p.dndEndMinutes, p, locale)
       )
      }
      val dndColor = if (p.dnd && !dndAllowed) WarningAmber else MaterialTheme.colorScheme.onSurfaceVariant

      SplitSwitchRow(
       title = R.string.dnd,
       subtitle = dndSubtitle,
       subtitleColor = dndColor,
       checked = p.dnd,
       icon = Icons.Rounded.DoNotDisturbOn,
       iconTint = SleepColor,
       onClick = { activeModal = SettingsModal.DND },
       onCheckedChange = { enabled ->
        if (enabled) onEnableDndRule()
        prefs { it.copy(dnd = enabled) }
       }
      )
      RowDivider()

      val appsCount = p.distractionPackages.size
      SettingsLink(
       title = R.string.late_night_app_reminders,
       subtitle = if (appsCount == 0) stringResource(R.string.off)
       else pluralStringResource(R.plurals.apps_selected, appsCount, number(appsCount, p, locale)),
       icon = Icons.Rounded.AppBlocking,
       iconTint = WorkColor
      ) { activeModal = SettingsModal.APPS }
      RowDivider()

      SplitSwitchRow(
       title = R.string.caffeine_cutoff,
       subtitle = if (!p.caffeineCutoffEnabled) stringResource(R.string.caffeine_off)
       else stringResource(R.string.caffeine_hours_before, number(p.caffeineCutoffHours, p, locale)),
       subtitleColor = MaterialTheme.colorScheme.onSurfaceVariant,
       checked = p.caffeineCutoffEnabled,
       icon = Icons.Rounded.LocalCafe,
       iconTint = WarningAmber,
       onClick = { activeModal = SettingsModal.CAFFEINE },
       onCheckedChange = { enabled -> prefs { it.copy(caffeineCutoffEnabled = enabled) } }
      )
     }
    }

    // Group 3: Personalize (3 rows)
    item(key = "personalize", contentType = "group") {
     SettingsSection(R.string.settings_personalize) {
      SettingsLink(
       title = R.string.settings_appearance_row,
       subtitle = appearanceSummary(p, context),
       icon = Icons.Rounded.Palette,
       iconTint = SleepColor
      ) { onOpenPage(SettingsPage.APPEARANCE) }
      RowDivider()
      SettingsLink(
       title = R.string.settings_time_row,
       subtitle = timeSummary(p, context),
       icon = Icons.Rounded.Schedule,
       iconTint = WorkColor
      ) { onOpenPage(SettingsPage.TIME) }
      RowDivider()
      SettingsLink(
       title = R.string.watch_connection,
       subtitle = stringResource(R.string.watch_connection_subtitle),
       icon = Icons.Rounded.Watch,
       iconTint = FreeColor
      ) { activeModal = SettingsModal.WATCH }
     }
    }

    // Group 4: System & Data (2 rows)
    item(key = "system_data", contentType = "group") {
     SettingsSection(R.string.settings_system_and_data) {
      val permSubtitle = if (missingPermissionsCount > 0) {
       stringResource(R.string.settings_permissions_attention, number(missingPermissionsCount, p, locale))
      } else {
       stringResource(R.string.settings_permissions_all_good)
      }
      val permTint = if (missingPermissionsCount > 0) WarningAmber else FreeColor
      SettingsLink(
       title = R.string.permissions_and_reliability,
       subtitle = permSubtitle,
       subtitleColor = permTint,
       icon = Icons.Rounded.VerifiedUser,
       iconTint = permTint
      ) { onOpenPage(SettingsPage.PERMISSIONS) }
      RowDivider()
      val version = number(BuildConfig.VERSION_NAME, p, locale)
      SettingsLink(
       title = R.string.data_and_about,
       subtitle = "${stringResource(R.string.app_name)} · $version",
       icon = Icons.Rounded.Storage,
       iconTint = MaterialTheme.colorScheme.onSurfaceVariant
      ) { onOpenPage(SettingsPage.DATA) }
     }
     Spacer(Modifier.height(20.dp))
    }
   }

   SettingsPage.APPEARANCE -> appearanceSubScreenItems(
    s = s,
    p = p,
    locale = locale,
    onPrefs = ::prefs,
    onOpenSkyPreview = { activeModal = SettingsModal.SKY_PREVIEW }
   )

   SettingsPage.TIME -> timeSubScreenItems(
    s = s,
    p = p,
    locale = locale,
    holidayStatus = holidayStatus,
    lastCovText = lastCovText,
    onPrefs = ::prefs,
    onImportHolidays = onImportHolidays,
    onOpenTimezone = { activeModal = SettingsModal.TIMEZONE }
   )

   SettingsPage.PERMISSIONS -> permissionsSubScreenItems(
    p = p,
    notificationsAllowed = notificationsAllowed,
    usageAllowed = usageAllowed,
    dndAllowed = dndAllowed,
    exactAllowed = exactAllowed,
    onPrefs = ::prefs,
    onRequestNotifications = onRequestNotifications,
    onOpenIntent = onOpenIntent
   )

   SettingsPage.DATA -> dataSubScreenItems(
    p = p,
    locale = locale,
    onExportBackup = onExportBackup,
    onImportBackup = onImportBackup,
    onRequestReset = { reset = true },
    onOpenLicenses = { activeModal = SettingsModal.LICENSES }
   )
  }
 }

 when (activeModal) {
  SettingsModal.REMINDERS -> RemindersSheet(
   config = s.config,
   notificationsAllowed = notificationsAllowed == true,
   usageAllowed = usageAllowed == true,
   onRequestNotifications = onRequestNotifications,
   onRequestUsageAccess = { onOpenIntent(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) },
   onPickSound = onPickSound,
   onUpdate = onUpdate,
   onDismiss = { activeModal = null }
  )
  SettingsModal.DND -> DndSheet(
   p = p,
   locale = locale,
   dndAllowed = dndAllowed,
   onRequestDndAccess = { onOpenIntent(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) },
   onUpdate = { f -> prefs(f) },
   onDismiss = { activeModal = null }
  )
  SettingsModal.APPS -> AppPickerSheet(
   p = p,
   locale = locale,
   usageAllowed = usageAllowed == true,
   onRequestUsageAccess = { onOpenIntent(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) },
   onOpenDigitalWellbeing = { onOpenIntent(Intent("android.settings.WELLBEING_SETTINGS")) },
   onChange = { pkgs -> prefs { it.copy(distractionPackages = pkgs) } },
   onDismiss = { activeModal = null }
  )
  SettingsModal.TIMEZONE -> TimezonePickerSheet(
   p = p,
   now = s.now,
   onSelect = { zoneId -> prefs { it.copy(zoneId = zoneId) }; activeModal = null },
   onDismiss = { activeModal = null }
  )
  SettingsModal.LICENSES -> LicensesSheet(onDismiss = { activeModal = null })
  SettingsModal.WATCH -> WatchConnectionDialog(onDismiss = { activeModal = null })
  SettingsModal.CAFFEINE -> CaffeineCutoffSheet(
   p = p,
   locale = locale,
   onUpdate = { f -> prefs(f) },
   onDismiss = { activeModal = null }
  )
  SettingsModal.SKY_PREVIEW -> SkyPreviewDialog(
   now = s.now,
   onDismiss = { activeModal = null }
  )
  null -> {}
 }

 if (pendingBackup != null) {
  ConfirmDialog(R.string.restore_title, R.string.restore_body, onConfirmRestore, onDismissRestore)
 }
 if (reset) {
  ConfirmDialog(R.string.reset, R.string.reset_body, { onReset(); reset = false }, { reset = false })
 }
}

@Composable
internal fun SettingsSection(title: Int, content: @Composable ColumnScope.() -> Unit) {
 val glass = LocalLiquidGlass.current
 Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
  Text(
   stringResource(title),
   Modifier.padding(horizontal = if (glass) 6.dp else 4.dp),
   style = if (glass) MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp) else MaterialTheme.typography.titleSmall,
   color = MaterialTheme.colorScheme.primary
  )
  Panel(Modifier.fillMaxWidth(), content = content)
 }
}

@Composable
internal fun SettingsIconBadge(icon: ImageVector, tint: Color, modifier: Modifier = Modifier) {
 val dark = MaterialTheme.colorScheme.background.red < 0.3f
 val reduced = LocalReducedMotion.current
 val animatedTint by animateColorAsState(tint, enterSpec(reduced, MotionTokens.StandardMs), label = "settings-badge-tint")
 Box(
  modifier
   .size(36.dp)
   .clip(RoundedCornerShape(11.dp))
   .background(animatedTint.copy(alpha = if (dark) 0.18f else 0.13f)),
  contentAlignment = Alignment.Center
 ) {
  Icon(icon, contentDescription = null, tint = animatedTint, modifier = Modifier.size(20.dp))
 }
}

@Composable
internal fun RowDivider() {
 AppDivider()
}

@Composable
internal fun permissionLabel(allowed: Boolean): String =
 stringResource(if (allowed) R.string.allowed else R.string.needs_access)

@Composable
private fun SplitSwitchRow(
 title: Int,
 subtitle: String,
 subtitleColor: Color,
 checked: Boolean,
 icon: ImageVector? = null,
 iconTint: Color = MaterialTheme.colorScheme.primary,
 onClick: () -> Unit,
 onCheckedChange: (Boolean) -> Unit
) {
 val label = stringResource(title)
 val reduced = LocalReducedMotion.current
 val animatedSubtitleColor by animateColorAsState(subtitleColor, enterSpec(reduced), label = "split-switch-color")
 val interactions = remember { MutableInteractionSource() }
 Row(
  Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)),
  verticalAlignment = Alignment.CenterVertically
 ) {
  Row(
   Modifier.weight(1f).tactilePress(interactions)
    .clickable(interactionSource = interactions, indication = LocalIndication.current, role = Role.Button, onClick = onClick)
    .padding(vertical = 8.dp),
   verticalAlignment = Alignment.CenterVertically
  ) {
   if (icon != null) {
    SettingsIconBadge(icon, iconTint)
    Spacer(Modifier.width(12.dp))
   }
   Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Text(label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    SettingValue(subtitle, color = animatedSubtitleColor)
   }
  }
  Spacer(Modifier.width(12.dp))
  AppSwitch(
   checked = checked,
   onCheckedChange = onCheckedChange,
   modifier = Modifier.semantics { contentDescription = label }
  )
 }
}

@Composable
internal fun ThemeSegmentedRow(theme: ThemeMode, onSelect: (ThemeMode) -> Unit) {
 val options = listOf(
  ThemeMode.SYSTEM to R.string.system,
  ThemeMode.LIGHT to R.string.light,
  ThemeMode.DARK to R.string.dark,
  ThemeMode.AMOLED to R.string.amoled
 )
 AppSegmentedRow(
  labels = options.map { it.second },
  selectedIndex = options.indexOfFirst { it.first == theme }.coerceAtLeast(0),
  onSelect = { onSelect(options[it].first) }
 )
}

private fun appearanceSummary(p: Preferences, context: Context): String {
 val themeName = context.getString(
  when (p.theme) {
   ThemeMode.SYSTEM -> R.string.system
   ThemeMode.LIGHT -> R.string.light
   ThemeMode.DARK -> R.string.dark
   ThemeMode.AMOLED -> R.string.amoled
  }
 )
 val parts = buildList {
  add(themeName)
  if (p.liquidGlass) add(context.getString(R.string.liquid_glass))
  if (p.dynamicColor && Build.VERSION.SDK_INT >= 31) {
   add(context.getString(R.string.dynamic_colors))
  } else {
   AccentPreset.entries.firstOrNull { it.id == p.accent }?.let { add(context.getString(it.label)) }
  }
 }
 return parts.joinToString(" · ")
}

private fun timeSummary(p: Preferences, context: Context): String {
 val lang = context.getString(
  when (p.language) {
   "fa" -> R.string.persian
   "en" -> R.string.english
   else -> R.string.system
  }
 )
 val parts = listOf(
  lang,
  if (p.clock24) "24h" else "12h",
  if (p.jalali) context.getString(R.string.date_format) else "Gregorian"
 )
 return parts.joinToString(" · ")
}

internal fun sleepScheduleSummary(config: Configuration, p: Preferences, locale: Locale, context: Context): String {
 val effective = (1..7).mapNotNull { day ->
  val rule = config.sleep.firstOrNull { it.day == day }?.takeIf { it.enabled }
  when {
   rule != null -> if (rule.useWakeTime) Triple(rule.bedtime, rule.wake, true) else Triple(rule.bedtime, rule.durationMinutes, false)
   p.baseSleep -> Triple(p.baseBedtime, p.baseWake, true)
   else -> null
  }
 }
 if (effective.isEmpty()) return context.getString(R.string.not_set)
 fun formatWindow(w: Triple<Int, Int, Boolean>): String = if (w.third) {
  "${minutesText(w.first, p, locale)} – ${minutesText(w.second, p, locale)}"
 } else {
  "${minutesText(w.first, p, locale)} · ${duration(context, w.second * 60L, p)}"
 }
 if (config.sleep.none { it.enabled } && p.baseSleep) {
  return context.getString(R.string.default_bedtime_summary, "${minutesText(p.baseBedtime, p, locale)} – ${minutesText(p.baseWake, p, locale)}")
 }
 val distinct = effective.distinct()
 if (effective.size == 7 && distinct.size == 1) {
  return context.getString(R.string.every_day_summary, formatWindow(distinct.first()))
 }
 if (effective.size == 7) {
  val weekdays = (1..5).map { effective[it - 1] }.distinct()
  val weekends = (6..7).map { effective[it - 1] }.distinct()
  if (weekdays.size == 1 && weekends.size == 1) {
   return context.getString(
    R.string.weekdays_weekends_summary,
    minutesText(weekdays.first().first, p, locale),
    minutesText(weekends.first().first, p, locale)
   )
  }
 }
 return if (distinct.size == 1) {
  context.getString(R.string.nights_per_week_summary, number(effective.size, p, locale), formatWindow(distinct.first()))
 } else {
  context.getString(R.string.nights_per_week_custom, number(effective.size, p, locale))
 }
}

internal fun activityScheduleSummary(rules: List<DayRule>, p: Preferences, locale: Locale, context: Context): String {
 val active = rules.filter { it.slots.isNotEmpty() }
 if (active.isEmpty()) return context.getString(R.string.not_set)
 val singleSlots = active.mapNotNull { it.slots.singleOrNull() }
 if (singleSlots.size == active.size && singleSlots.distinct().size == 1) {
  val slot = singleSlots.first()
  val range = "${minutesText(slot.start, p, locale)} – ${minutesText(slot.end, p, locale)}"
  return if (active.size == 7) context.getString(R.string.every_day_summary, range)
  else context.getString(R.string.days_per_week_summary, number(active.size, p, locale), range)
 }
 return context.getString(R.string.days_per_week, number(active.size, p, locale))
}

internal fun offsetLabel(offsetMinutes: Int, p: Preferences, locale: Locale, context: Context): String = when {
 offsetMinutes == 0 -> context.getString(R.string.at_bedtime)
 offsetMinutes == -60 -> context.getString(R.string.hour_before)
 offsetMinutes < 0 -> context.getString(R.string.min_before, number(offsetMinutes.absoluteValue, p, locale))
 else -> context.getString(R.string.min_after, number(offsetMinutes, p, locale))
}

private fun remindersSummary(config: Configuration, p: Preferences, locale: Locale, context: Context): String {
 val offsets = buildSet {
  config.reminders.filter { it.enabled }.forEach { add(it.offsetMinutes) }
  if (p.minimumScheduledReminder) add(0)
 }.sorted()
 val leadPart = if (offsets.isEmpty()) context.getString(R.string.on)
 else offsets.take(3).joinToString(" · ") { offsetLabel(it, p, locale, context) }
 return "$leadPart · ${context.getString(R.string.snooze_short, number(p.snoozeMinutes, p, locale))}"
}

@Composable
internal fun timezoneSummary(p: Preferences, now: Instant, locale: Locale): String {
 if (p.zoneId == "system") return stringResource(R.string.timezone_auto)
 val zone = runCatching { ZoneId.of(p.zoneId) }.getOrNull() ?: return p.zoneId
 val offset = zone.rules.getOffset(now)
 val offsetStr = if (offset.totalSeconds == 0) "UTC+00:00" else "UTC${offset.id}"
 return "${p.zoneId} (${number(offsetStr, p, locale)})"
}

internal enum class AccentPreset(val id: String, val swatch: Long, val label: Int) {
 VIOLET("violet", 0xFFAF9CF7, R.string.violet),
 TEAL("teal", 0xFF75CEB9, R.string.teal),
 BLUE("blue", 0xFF7BB6EF, R.string.blue),
 ROSE("rose", 0xFFF0A7C3, R.string.preset_rose),
 AMBER("amber", 0xFFF1BD75, R.string.preset_amber),
 JADE("jade", 0xFF9FCD91, R.string.preset_jade),
 CORAL("coral", 0xFFF3A790, R.string.preset_coral),
 SLATE("slate", 0xFFA8B9D3, R.string.preset_slate)
}

@Composable
internal fun ThemePresets(accent: String?, onSelect: (AccentPreset) -> Unit) {
 val glass = LocalLiquidGlass.current
 val reduced = LocalReducedMotion.current
 val selected = AccentPreset.entries.firstOrNull { it.id == accent }
 var lastSelected by remember { mutableStateOf<AccentPreset?>(null) }
 if (selected != null) lastSelected = selected

 Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
  Text(stringResource(R.string.theme_presets), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
  AnimatedVisibility(selected != null, enter = pillEnter(reduced), exit = pillExit(reduced)) {
   lastSelected?.let { preset ->
    AnimatedValueText(
     stringResource(preset.label),
     style = MaterialTheme.typography.bodySmall,
     color = MaterialTheme.colorScheme.onSurfaceVariant,
     label = "preset-name"
    )
   }
  }
 }
 FlowRow(Modifier.fillMaxWidth().selectableGroup(), maxItemsInEachRow = 4) {
  for (preset in AccentPreset.entries) {
   val name = stringResource(preset.label)
   val chosen = selected == preset
   val swatchInt = remember { MutableInteractionSource() }
   val checkEnter = if (reduced) EnterTransition.None else fadeIn(enterSpec(false, MotionTokens.FastMs)) + scaleIn(enterSpec(false, MotionTokens.FastMs), initialScale = 0.45f)
   val checkExit = if (reduced) ExitTransition.None else fadeOut(exitSpec(false, 120)) + scaleOut(exitSpec(false, 120), targetScale = 0.45f)
   Box(
    Modifier.weight(1f).heightIn(min = 48.dp).tactilePress(swatchInt, 0.90f).clip(RoundedCornerShape(12.dp))
     .selectable(selected = chosen, interactionSource = swatchInt, indication = LocalIndication.current, role = Role.RadioButton, onClick = { onSelect(preset) })
     .semantics { contentDescription = name },
    contentAlignment = Alignment.Center
   ) {
    if (glass) {
     val swatchColor = Color(preset.swatch)
     val theme = LocalLiquidGlassTheme.current
     val ringColor = if (theme.dark) Color.White else Color(0xFF1B2130)
     val borderWidth by animateDpAsState(if (chosen) 2.dp else 1.dp, enterSpec(reduced, MotionTokens.FastMs), label = "swatch-border-w")
     val borderColor by animateColorAsState(if (chosen) ringColor else Color.White.copy(alpha = 0.65f), enterSpec(reduced, MotionTokens.FastMs), label = "swatch-border-c")
     Box(
      Modifier
       .size(GlassMetrics.SwatchSize)
       .clip(CircleShape)
       .background(swatchColor)
       .drawBehind {
        drawCircle(
         Brush.radialGradient(
          listOf(Color.White.copy(alpha = 0.48f), Color.Transparent),
          center = Offset(size.width * 0.30f, size.height * 0.28f),
          radius = size.width * 0.65f
         )
        )
       }
       .border(width = borderWidth, color = borderColor, shape = CircleShape),
      contentAlignment = Alignment.Center
     ) {
      androidx.compose.animation.AnimatedVisibility(visible = chosen, enter = checkEnter, exit = checkExit) {
       AppIcon(Icons.Rounded.Check, null, Color(0xFF1B2130), Modifier.size(17.dp))
      }
     }
    } else {
     Box(Modifier.size(32.dp).background(Color(preset.swatch), CircleShape), contentAlignment = Alignment.Center) {
      androidx.compose.animation.AnimatedVisibility(visible = chosen, enter = checkEnter, exit = checkExit) {
       AppIcon(Icons.Rounded.Check, null, Color(0xFF1B2130), Modifier.size(18.dp))
      }
     }
    }
   }
  }
 }
}

private fun Modifier.settingExpandAction(expanded: Boolean?, onClick: () -> Unit): Modifier =
 if (expanded == null) this else semantics {
  val toggle = { onClick(); true }
  if (expanded) collapse(action = toggle) else expand(action = toggle)
 }

@Composable
private fun SettingChevron(expanded: Boolean) {
 val reduced = LocalReducedMotion.current
 val rotation by animateFloatAsState(if (expanded) 180f else 0f, motionSpec(reduced), label = "settings chevron")
 val tint by animateColorAsState(
  if (expanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
  motionSpec(reduced),
  label = "settings chevron color"
 )
 AppIcon(Icons.Rounded.ExpandMore, null, tint, Modifier.size(22.dp).graphicsLayer { rotationZ = rotation })
}

@Composable
private fun SettingValue(
 value: String?,
 style: TextStyle = MaterialTheme.typography.bodySmall,
 color: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
 Crossfade(value, animationSpec = motionSpec(LocalReducedMotion.current), label = "settings value") { text ->
  if (text != null) {
   Text(
    text,
    modifier = if (text == value) Modifier else Modifier.clearAndSetSemantics {},
    style = style,
    color = color,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis
   )
  }
 }
}

@Composable
fun SettingsLink(
 title: Int,
 subtitle: String? = null,
 expanded: Boolean? = null,
 icon: ImageVector? = null,
 subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
 iconTint: Color = MaterialTheme.colorScheme.primary,
 onClick: () -> Unit
) {
 val reduced = LocalReducedMotion.current
 val animatedSubtitleColor by animateColorAsState(subtitleColor, enterSpec(reduced), label = "settings-link-color")
 val interactions = remember { MutableInteractionSource() }
 Row(
  Modifier.fillMaxWidth().tactilePress(interactions).clip(RoundedCornerShape(12.dp))
   .settingExpandAction(expanded, onClick)
   .clickable(interactionSource = interactions, indication = LocalIndication.current, role = Role.Button, onClick = onClick)
   .padding(vertical = 9.dp),
  verticalAlignment = Alignment.CenterVertically
 ) {
  if (icon != null) {
   SettingsIconBadge(icon, iconTint)
   Spacer(Modifier.width(12.dp))
  }
  Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
   Text(stringResource(title), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
   SettingValue(subtitle, color = animatedSubtitleColor)
  }
  Spacer(Modifier.width(6.dp))
  if (expanded == null) AppIcon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
  else SettingChevron(expanded)
 }
}

@Composable
fun <T> ChoiceRow(title: Int, value: T, choices: List<Pair<T, String>>, modifier: Modifier = Modifier, onChange: (T) -> Unit) {
 var open by remember { mutableStateOf(false) }
 val reduced = LocalReducedMotion.current
 val glass = LocalLiquidGlass.current
 val theme = LocalLiquidGlassTheme.current
 Box(modifier) {
  SettingsLink(title, choices.firstOrNull { it.first == value }?.second, expanded = open) { open = !open }
  DropdownMenu(
   expanded = open,
   onDismissRequest = { open = false },
   shape = if (glass) RoundedCornerShape(22.dp) else MenuDefaults.shape,
   containerColor = if (glass) glassMenuColor(theme) else MenuDefaults.containerColor,
   tonalElevation = if (glass) 0.dp else MenuDefaults.TonalElevation,
   shadowElevation = if (glass) 12.dp else MenuDefaults.ShadowElevation,
   border = if (glass) BorderStroke(1.dp, glassRimSubtle(theme)) else null
  ) {
   for ((option, label) in choices) {
    val chosen = option == value
    val highlight by animateColorAsState(
     if (chosen) MaterialTheme.colorScheme.primary.copy(alpha = if (glass) .16f else .12f) else Color.Transparent,
     motionSpec(reduced), label = "selected option"
    )
    val checkAlpha by animateFloatAsState(if (chosen) 1f else 0f, motionSpec(reduced), label = "option checkmark")
    DropdownMenuItem(
     text = { Text(label) },
     onClick = { if (open) { open = false; onChange(option) } },
     modifier = Modifier
      .then(if (glass) Modifier.padding(horizontal = 6.dp).clip(RoundedCornerShape(12.dp)) else Modifier)
      .drawBehind { drawRect(highlight) }
      .semantics {
       selected = chosen
       if (!open) hideFromAccessibility()
      },
     trailingIcon = { AppIcon(Icons.Rounded.Check, null, modifier = Modifier.size(22.dp).graphicsLayer { alpha = checkAlpha }) }
    )
   }
  }
 }
}

@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package pasac.sleepino.ui

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import pasac.sleepino.BuildConfig
import pasac.sleepino.R
import pasac.sleepino.core.*
import pasac.sleepino.sky.SkyIllustration
import pasac.sleepino.sky.skyPalette
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle as DayNameStyle
import java.util.Locale

enum class SettingsPage(val route: String) {
 HUB("settings"),
 APPEARANCE("settings/appearance"),
 TIME("settings/time"),
 PERMISSIONS("settings/permissions"),
 DATA("settings/data")
}

@Composable
internal fun SettingsScaffold(
 titleRes: Int,
 onBack: () -> Unit,
 listState: LazyListState,
 headerEntryProgress: Float = 1f,
 content: LazyListScope.() -> Unit
) {
 val glass = LocalLiquidGlass.current
 val listContent: @Composable (PaddingValues) -> Unit = { padding ->
  Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
   LazyColumn(
    Modifier.fillMaxSize().widthIn(max = 800.dp),
    state = listState,
    contentPadding = padding,
    verticalArrangement = Arrangement.spacedBy(16.dp)
   ) {
    if (!glass) {
     item(key = "header", contentType = "header") {
      PageHeader(titleRes, onBack)
     }
    }
    content()
   }
  }
 }

 if (glass) {
  val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
  val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
  LiquidGlassScrollScreen(
   scrollTick = { listState.firstVisibleItemIndex * 100_000 + listState.firstVisibleItemScrollOffset },
   header = {
    LiquidGlassFloatingHeader(
     titleRes,
     onBack,
     Modifier.align(Alignment.TopCenter).graphicsLayer {
      alpha = headerEntryProgress
      translationY = (1f - headerEntryProgress) * -12.dp.toPx()
     }
    )
   }
  ) {
   listContent(PaddingValues(start = 20.dp, end = 20.dp, top = statusTop + 68.dp, bottom = navBottom + 28.dp))
  }
 } else {
  listContent(PaddingValues(horizontal = 20.dp, vertical = 10.dp))
 }
}

internal fun LazyListScope.appearanceSubScreenItems(
 s: DashboardState,
 p: Preferences,
 locale: Locale,
 onPrefs: ((Preferences) -> Preferences) -> Unit,
 onOpenSkyPreview: () -> Unit
) {
 item(key = "appearance_preview", contentType = "preview") {
  AppearanceLivePreviewCard(
   s = s,
   p = p,
   locale = locale,
   onClick = onOpenSkyPreview,
   modifier = Modifier.fillMaxWidth().staggeredReveal(0, key = "appearance")
  )
 }
 item(key = "theme_style", contentType = "group") {
  Box(Modifier.staggeredReveal(1, key = "appearance")) {
   SettingsSection(R.string.settings_theme_and_style) {
    Text(stringResource(R.string.theme), style = MaterialTheme.typography.bodyLarge)
    ThemeSegmentedRow(p.theme) { selected -> onPrefs { it.copy(theme = selected) } }
    RowDivider()
    SwitchRow(
     title = R.string.liquid_glass,
     checked = p.liquidGlass,
     onChecked = { v -> onPrefs { it.copy(liquidGlass = v) } },
     description = R.string.liquid_glass_explanation
    )
    if (Build.VERSION.SDK_INT >= 31) {
     RowDivider()
     SwitchRow(R.string.dynamic_colors, p.dynamicColor, { v -> onPrefs { it.copy(dynamicColor = v) } })
    }
    RowDivider()
    ThemePresets(p.accent.takeUnless { p.dynamicColor && Build.VERSION.SDK_INT >= 31 }) { selected ->
     onPrefs { it.copy(accent = selected.id, dynamicColor = false) }
    }
   }
  }
 }
 item(key = "home_screen", contentType = "group") {
  Box(Modifier.staggeredReveal(2, key = "appearance")) {
   HomeScreenDisplaySection(p = p, onPrefs = onPrefs)
  }
 }
 item(key = "sky_motion", contentType = "group") {
  Box(Modifier.staggeredReveal(3, key = "appearance")) {
   SettingsSection(R.string.settings_sky_and_motion) {
    SwitchRow(R.string.reduce_motion, p.reduceMotion, { v -> onPrefs { it.copy(reduceMotion = v) } })
    RowDivider()
    SwitchRow(
     title = R.string.sky_parallax,
     checked = p.skyParallax,
     onChecked = { v -> onPrefs { it.copy(skyParallax = v) } },
     description = R.string.sky_parallax_desc
    )
    RowDivider()
    SwitchRow(
     title = R.string.interactive_sky,
     checked = p.interactiveSky,
     onChecked = { v -> onPrefs { it.copy(interactiveSky = v) } },
     description = R.string.interactive_sky_desc
    )
    RowDivider()
    SettingsLink(
     title = R.string.sky_preview,
     subtitle = stringResource(R.string.sky_preview_subtitle),
     icon = Icons.Rounded.AutoAwesome,
     iconTint = SleepColor,
     onClick = onOpenSkyPreview
    )
   }
  }
  Spacer(Modifier.height(16.dp))
 }
}

@Composable
private fun AppearanceLivePreviewCard(
 s: DashboardState,
 p: Preferences,
 locale: Locale,
 onClick: () -> Unit,
 modifier: Modifier = Modifier
) {
 val reduced = LocalReducedMotion.current
 val isInspection = LocalInspectionMode.current
 val palette = skyPalette(SkyPhase.NIGHT)
 val lunar = remember(s.now) { lunarPhaseFraction(s.now) }
 val shape = RoundedCornerShape(24.dp)
 val interactions = remember { MutableInteractionSource() }
 val localDate = s.now.atZone(p.zone()).toLocalDate()
 val datePreview = remember(localDate, p.showYear, p.jalali, p.language, locale) {
  if (p.showYear) dateText(localDate, p, locale, short = false)
  else dateText(localDate, p, locale, short = true)
 }
 val workDay = s.today.workdays > 0
 val pillBgTarget = when {
  p.minimalHome -> Color.Transparent
  p.liquidGlass -> Color.White.copy(alpha = 0.16f)
  else -> Color.Black.copy(alpha = 0.22f)
 }
 val pillBg by animateColorAsState(pillBgTarget, enterSpec(reduced, MotionTokens.ThemeMs), label = "preview-pill-bg")
 val pillScale by animateFloatAsState(
  if (p.minimalHome) 1.12f else 1f,
  enterSpec(reduced, MotionTokens.ThemeMs),
  label = "preview-pill-scale"
 )
 val rowSizeMod = if (reduced || isInspection) Modifier else Modifier.animateContentSize(enterSpec(false))

 Box(
  modifier
   .height(152.dp)
   .tactilePress(interactions, 0.985f)
   .clip(shape)
   .background(Brush.verticalGradient(listOf(palette.top, palette.mid, palette.bottom)))
   .clickable(interactionSource = interactions, indication = LocalIndication.current, role = Role.Button, onClick = onClick)
 ) {
  SkyIllustration(
   phase = SkyPhase.NIGHT,
   reduced = reduced,
   modifier = Modifier.fillMaxSize(),
   lunarPhase = lunar
  )
  Column(
   Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp),
   verticalArrangement = Arrangement.SpaceBetween,
   horizontalAlignment = Alignment.CenterHorizontally
  ) {
   AnimatedVisibility(
    visible = !p.minimalHome,
    enter = topBarEnter(reduced),
    exit = topBarExit(reduced)
   ) {
    AnimatedValueText(
     datePreview,
     style = MaterialTheme.typography.labelMedium,
     color = palette.muted,
     maxLines = 1,
     overflow = TextOverflow.Ellipsis,
     label = "preview-date"
    )
   }
   Surface(
    shape = CircleShape,
    color = pillBg,
    modifier = Modifier.graphicsLayer { scaleX = pillScale; scaleY = pillScale }
   ) {
    AnimatedValueText(
     minutesText(p.baseBedtime, p, locale),
     Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
     style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
     color = palette.ink,
     label = "preview-bedtime"
    )
   }
   AnimatedVisibility(
    visible = !p.minimalHome,
    enter = sectionEnter(reduced),
    exit = sectionExit(reduced)
   ) {
    Row(
     modifier = rowSizeMod,
     horizontalArrangement = Arrangement.spacedBy(8.dp),
     verticalAlignment = Alignment.CenterVertically
    ) {
     androidx.compose.animation.AnimatedVisibility(
      visible = p.showDayType,
      enter = badgeEnter(reduced),
      exit = badgeExit(reduced)
     ) {
      Surface(shape = CircleShape, color = palette.ink.copy(alpha = 0.14f)) {
       Text(
        stringResource(if (workDay) R.string.work_day else R.string.rest_day),
        Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
        color = palette.muted
       )
      }
     }
     androidx.compose.animation.AnimatedVisibility(
      visible = p.showBedtime && s.occurrence != null,
      enter = badgeEnter(reduced),
      exit = badgeExit(reduced)
     ) {
      s.occurrence?.let { occ ->
       Surface(shape = CircleShape, color = palette.ink.copy(alpha = 0.14f)) {
        Text(
         clockText(occ.start, p, locale),
         Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
         style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
         color = palette.muted
        )
       }
      }
     }
     androidx.compose.animation.AnimatedVisibility(
      visible = !p.showDayType && (!p.showBedtime || s.occurrence == null),
      enter = badgeEnter(reduced),
      exit = badgeExit(reduced)
     ) {
      Text(
       stringResource(R.string.settings_live_preview_hint),
       style = MaterialTheme.typography.labelSmall,
       color = palette.muted.copy(alpha = 0.85f)
      )
     }
    }
   }
  }
 }
}

internal fun LazyListScope.timeSubScreenItems(
 s: DashboardState,
 p: Preferences,
 locale: Locale,
 holidayStatus: HolidayDataStatus?,
 lastCovText: String,
 onPrefs: ((Preferences) -> Preferences) -> Unit,
 onImportHolidays: () -> Unit,
 onOpenTimezone: () -> Unit
) {
 item(key = "language_format", contentType = "group") {
  Box(Modifier.staggeredReveal(0, key = "time")) {
   SettingsSection(R.string.settings_language_and_format) {
    ChoiceRow(
     title = R.string.language,
     value = p.language,
     choices = listOf(
      "system" to stringResource(R.string.system),
      "en" to stringResource(R.string.english),
      "fa" to stringResource(R.string.persian)
     )
    ) { v -> onPrefs { it.copy(language = v, jalali = if (v == "fa") true else it.jalali) } }
    RowDivider()
    SwitchRow(R.string.date_format, p.jalali, { v -> onPrefs { it.copy(jalali = v) } })
    RowDivider()
    SwitchRow(R.string.clock_24, p.clock24, { v -> onPrefs { it.copy(clock24 = v) } })
   }
  }
 }
 item(key = "schedule_calc", contentType = "group") {
  Box(Modifier.staggeredReveal(1, key = "time")) {
   SettingsSection(R.string.settings_schedule_calculation) {
    SwitchRow(
     title = R.string.count_work_remaining,
     checked = p.countWorkRemaining,
     onChecked = { v -> onPrefs { it.copy(countWorkRemaining = v) } },
     description = R.string.count_work_remaining_explanation
    )
    RowDivider()
    ChoiceRow(
     title = R.string.week_start,
     value = p.weekStart,
     choices = (1..7).map { it to DayOfWeek.of(it).getDisplayName(DayNameStyle.FULL, locale) }
    ) { v -> onPrefs { it.copy(weekStart = v) } }
   }
  }
 }
 item(key = "region_timezone", contentType = "group") {
  Box(Modifier.staggeredReveal(2, key = "time")) {
   SettingsSection(R.string.settings_region_and_timezone) {
    ChoiceRow(
     title = R.string.holiday_region,
     value = p.region,
     choices = listOf(
      HolidayRegion.IRAN to stringResource(R.string.iran),
      HolidayRegion.US to stringResource(R.string.united_states),
      HolidayRegion.NONE to stringResource(R.string.no_holidays)
     )
    ) { v -> onPrefs { it.copy(region = v) } }
    val reduced = LocalReducedMotion.current
    AnimatedVisibility(
     visible = p.region == HolidayRegion.IRAN && holidayStatus != null,
     enter = sectionEnter(reduced),
     exit = sectionExit(reduced)
    ) {
     if (lastCovText.isNotEmpty()) {
      Row(
       Modifier.fillMaxWidth().padding(vertical = 4.dp),
       verticalAlignment = Alignment.CenterVertically,
       horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
       AnimatedValueText(
        lastCovText,
        Modifier.weight(1f),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        label = "holiday-coverage"
       )
       TextButton(onClick = onImportHolidays) {
        Text(stringResource(R.string.update_holiday_file))
       }
      }
     }
    }
    RowDivider()
    SettingsLink(
     title = R.string.timezone,
     subtitle = timezoneSummary(p, s.now, locale),
     icon = Icons.Rounded.Public,
     iconTint = WorkColor,
     onClick = onOpenTimezone
    )
   }
  }
  Spacer(Modifier.height(16.dp))
 }
}

internal fun LazyListScope.permissionsSubScreenItems(
 p: Preferences,
 notificationsAllowed: Boolean?,
 usageAllowed: Boolean?,
 dndAllowed: Boolean,
 exactAllowed: Boolean,
 onPrefs: ((Preferences) -> Preferences) -> Unit,
 onRequestNotifications: () -> Unit,
 onOpenIntent: (Intent) -> Unit
) {
 item(key = "permissions_list", contentType = "group") {
  val context = LocalContext.current
  val reduced = LocalReducedMotion.current
  Box(Modifier.staggeredReveal(0, key = "permissions")) {
   SettingsSection(R.string.permissions_and_reliability) {
    SettingsLink(
     title = R.string.notifications,
     subtitle = permissionLabel(notificationsAllowed == true),
     subtitleColor = if (notificationsAllowed == true) FreeColor else WarningAmber,
     icon = Icons.Rounded.Notifications,
     iconTint = if (notificationsAllowed == true) FreeColor else WarningAmber,
     onClick = onRequestNotifications
    )
    RowDivider()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
     SwitchRow(
      title = R.string.exact_alarms,
      checked = p.preciseAlarms,
      onChecked = { v -> onPrefs { it.copy(preciseAlarms = v) } },
      description = R.string.exact_explanation
     )
     AnimatedVisibility(
      visible = Build.VERSION.SDK_INT >= 31 && p.preciseAlarms && !exactAllowed,
      enter = sectionEnter(reduced),
      exit = sectionExit(reduced)
     ) {
      TextButton(
       onClick = { onOpenIntent(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:${context.packageName}".toUri())) },
       contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
      ) {
       Text(stringResource(R.string.needs_system_permission), color = WarningAmber)
      }
     }
    }
    RowDivider()
    SettingsLink(
     title = R.string.usage_access,
     subtitle = permissionLabel(usageAllowed == true),
     subtitleColor = if (usageAllowed == true) FreeColor else MaterialTheme.colorScheme.onSurfaceVariant,
     icon = Icons.Rounded.Insights,
     iconTint = WorkColor
    ) { onOpenIntent(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
    RowDivider()
    SettingsLink(
     title = R.string.dnd_access,
     subtitle = permissionLabel(dndAllowed),
     subtitleColor = if (dndAllowed) FreeColor else MaterialTheme.colorScheme.onSurfaceVariant,
     icon = Icons.Rounded.DoNotDisturbOn,
     iconTint = SleepColor
    ) { onOpenIntent(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
    RowDivider()
    SettingsLink(
     title = R.string.battery,
     subtitle = stringResource(R.string.battery_subtitle),
     icon = Icons.Rounded.BatteryChargingFull,
     iconTint = ExerciseColor
    ) { onOpenIntent(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())) }
   }
  }
  Spacer(Modifier.height(16.dp))
 }
}

internal fun LazyListScope.dataSubScreenItems(
 p: Preferences,
 locale: Locale,
 onExportBackup: (String) -> Unit,
 onImportBackup: () -> Unit,
 onRequestReset: () -> Unit,
 onOpenLicenses: () -> Unit
) {
 item(key = "backup_reset", contentType = "group") {
  Box(Modifier.staggeredReveal(0, key = "data")) {
   SettingsSection(R.string.settings_backup_and_reset) {
    SettingsLink(
     title = R.string.export_backup,
     icon = Icons.Rounded.Upload,
     iconTint = WorkColor
    ) { onExportBackup("sleepino-backup-${LocalDate.now()}.json") }
    RowDivider()
    SettingsLink(
     title = R.string.import_backup,
     icon = Icons.Rounded.Download,
     iconTint = FreeColor
    ) { onImportBackup() }
    RowDivider()
    val resetInt = remember { MutableInteractionSource() }
    Row(
     Modifier.fillMaxWidth().tactilePress(resetInt).clip(RoundedCornerShape(12.dp))
      .clickable(interactionSource = resetInt, indication = LocalIndication.current, role = Role.Button, onClick = onRequestReset)
      .padding(vertical = 10.dp),
     verticalAlignment = Alignment.CenterVertically
    ) {
     SettingsIconBadge(Icons.Rounded.DeleteForever, MaterialTheme.colorScheme.error)
     Spacer(Modifier.width(12.dp))
     Text(stringResource(R.string.reset), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
    }
   }
  }
 }
 item(key = "about", contentType = "group") {
  Box(Modifier.staggeredReveal(1, key = "data")) {
   SettingsSection(R.string.settings_about_section) {
    val version = number(BuildConfig.VERSION_NAME, p, locale)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
     Text("${stringResource(R.string.app_name)} · $version", style = MaterialTheme.typography.titleMedium)
     Text(stringResource(R.string.privacy_short), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    RowDivider()
    SettingsLink(
     title = R.string.open_source_licenses,
     icon = Icons.Rounded.Description,
     iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
     onClick = onOpenLicenses
    )
   }
  }
  Spacer(Modifier.height(16.dp))
 }
}

@Composable
internal fun HomeScreenDisplaySection(p: Preferences, onPrefs: ((Preferences) -> Preferences) -> Unit) {
 SettingsSection(R.string.home_screen) {
  SwitchRow(R.string.show_year, p.showYear, { v -> onPrefs { it.copy(showYear = v) } })
  RowDivider()
  SwitchRow(R.string.show_bedtime, p.showBedtime, { v -> onPrefs { it.copy(showBedtime = v) } })
  RowDivider()
  SwitchRow(R.string.show_day_type, p.showDayType, { v -> onPrefs { it.copy(showDayType = v) } })
  RowDivider()
  SwitchRow(
   title = R.string.minimal_home,
   checked = p.minimalHome,
   onChecked = { v -> onPrefs { it.copy(minimalHome = v) } },
   description = R.string.minimal_home_desc
  )
 }
}

package pasac.sleepino.ui
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import pasac.sleepino.R
import pasac.sleepino.core.*
@Composable fun Onboarding(s: DashboardState,vm: AppViewModel,onEditor: (String)->Unit,onBegin: ()->Unit) {
 val p=s.config.prefs
 val context=LocalContext.current
 val locale=LocalConfiguration.current.locales[0]
 val beginInteractions=remember { MutableInteractionSource() }
 val instant = LocalReducedMotion.current || LocalInspectionMode.current
 var hasEntered by rememberSaveable { mutableStateOf(instant) }
 val entrance = remember { Animatable(if (hasEntered || instant) 1f else 0f) }
 LaunchedEffect(instant) {
  if (instant || hasEntered) {
   entrance.snapTo(1f)
   hasEntered = true
  } else {
   entrance.animateTo(1f, enterSpec(false, 420))
   hasEntered = true
  }
 }
 val slidePx = with(LocalDensity.current) { 10.dp.toPx() }
 fun Modifier.staggeredStep(startFraction: Float): Modifier = graphicsLayer {
  val t = ((entrance.value - startFraction) / (1f - startFraction).coerceAtLeast(0.01f)).coerceIn(0f, 1f)
  alpha = t
  translationY = (1f - t) * slidePx
 }

 if (LocalLiquidGlass.current) {
  LiquidGlassBackdropHost(Modifier.fillMaxSize(), backdrop = { AmbientGlassBackdrop() }) {
   Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).windowInsetsPadding(WindowInsets.safeDrawing).padding(26.dp),
    verticalArrangement = Arrangement.spacedBy(22.dp)
   ) {
    Spacer(Modifier.height(10.dp))
    LiquidGlassSurface(
     modifier = Modifier.staggeredStep(0f),
     shape = RoundedCornerShape(28.dp),
     tone = GlassTone.PILL,
     tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
     refract = true,
     cornerRadiusHint = 28.dp
    ) {
     Icon(Icons.Rounded.Bedtime, null, Modifier.padding(22.dp).size(38.dp), tint = MaterialTheme.colorScheme.primary)
    }
    Column(Modifier.staggeredStep(0.14f), verticalArrangement = Arrangement.spacedBy(22.dp)) {
     Text(stringResource(R.string.welcome_title), style = MaterialTheme.typography.headlineLarge)
     Text(stringResource(R.string.welcome_body), color = MaterialTheme.colorScheme.onSurfaceVariant)
     Text(stringResource(R.string.onboarding_optional), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Column(Modifier.staggeredStep(0.28f), verticalArrangement = Arrangement.spacedBy(22.dp)) {
     Panel(Modifier.fillMaxWidth()) {
      SettingsLink(R.string.sleep_schedule, sleepScheduleSummary(s.config, p, locale, context)) { onEditor("sleep") }
      AppDivider()
      SettingsLink(R.string.work_schedule, activityScheduleSummary(s.config.work, p, locale, context)) { onEditor("work") }
      AppDivider()
      SettingsLink(R.string.exercise_schedule, activityScheduleSummary(s.config.exercise, p, locale, context)) { onEditor("exercise") }
     }
     Panel(Modifier.fillMaxWidth()) {
      ChoiceRow(R.string.language, p.language, listOf("system" to stringResource(R.string.system), "fa" to stringResource(R.string.persian), "en" to stringResource(R.string.english))) { v ->
       vm.update { it.copy(prefs = it.prefs.copy(language = v, jalali = if (v == "fa") true else it.prefs.jalali)) }
      }
      AppDivider()
      ChoiceRow(R.string.holiday_region, p.region, listOf(HolidayRegion.IRAN to stringResource(R.string.iran), HolidayRegion.US to stringResource(R.string.united_states), HolidayRegion.NONE to stringResource(R.string.no_holidays))) { v ->
       vm.update { it.copy(prefs = it.prefs.copy(region = v)) }
      }
     }
    }
    LiquidGlassButton(
     onClick = { vm.update { it.copy(prefs = it.prefs.copy(onboarded = true)) }; onBegin() },
     modifier = Modifier.fillMaxWidth().heightIn(min = GlassMetrics.ButtonHeight).staggeredStep(0.42f),
     shape = CircleShape
    ) { Text(stringResource(R.string.begin)) }
    Spacer(Modifier.height(10.dp))
   }
  }
  return
 }
 Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(26.dp),verticalArrangement=Arrangement.spacedBy(22.dp)) {
  Spacer(Modifier.height(18.dp))
  Surface(Modifier.staggeredStep(0f),shape=RoundedCornerShape(26.dp),color=MaterialTheme.colorScheme.primaryContainer){Icon(Icons.Rounded.Bedtime,null,Modifier.padding(22.dp).size(38.dp),tint=MaterialTheme.colorScheme.primary)}
  Column(Modifier.staggeredStep(0.14f), verticalArrangement = Arrangement.spacedBy(22.dp)) {
   Text(stringResource(R.string.welcome_title),style=MaterialTheme.typography.headlineLarge)
   Text(stringResource(R.string.welcome_body),color=MaterialTheme.colorScheme.onSurfaceVariant)
   Text(stringResource(R.string.onboarding_optional),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
  }
  Column(Modifier.staggeredStep(0.28f), verticalArrangement = Arrangement.spacedBy(22.dp)) {
   Panel(Modifier.fillMaxWidth()) {
    SettingsLink(R.string.sleep_schedule,sleepScheduleSummary(s.config,p,locale,context)){onEditor("sleep")}
    SettingsLink(R.string.work_schedule,activityScheduleSummary(s.config.work,p,locale,context)){onEditor("work")}
    SettingsLink(R.string.exercise_schedule,activityScheduleSummary(s.config.exercise,p,locale,context)){onEditor("exercise")}
   }
   ChoiceRow(R.string.language,p.language,listOf("system" to stringResource(R.string.system),"fa" to stringResource(R.string.persian),"en" to stringResource(R.string.english))){v->vm.update{it.copy(prefs=it.prefs.copy(language=v,jalali=if(v=="fa") true else it.prefs.jalali))}}
   ChoiceRow(R.string.holiday_region,p.region,listOf(HolidayRegion.IRAN to stringResource(R.string.iran),HolidayRegion.US to stringResource(R.string.united_states),HolidayRegion.NONE to stringResource(R.string.no_holidays))){v->vm.update{it.copy(prefs=it.prefs.copy(region=v))}}
  }
  Button(onClick={vm.update{it.copy(prefs=it.prefs.copy(onboarded=true))};onBegin()},modifier=Modifier.fillMaxWidth().heightIn(min=58.dp).pressScale(beginInteractions).staggeredStep(0.42f),shape=RoundedCornerShape(18.dp),interactionSource=beginInteractions){Text(stringResource(R.string.begin))}
  Spacer(Modifier.height(10.dp))
 }
}

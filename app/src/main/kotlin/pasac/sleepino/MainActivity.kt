package pasac.sleepino

import android.content.Intent
import android.content.res.Configuration
import android.view.View
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.absoluteValue
import androidx.core.os.LocaleListCompat
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.navigation.compose.*
import dagger.hilt.android.AndroidEntryPoint
import pasac.sleepino.core.Preferences
import pasac.sleepino.core.ThemeMode
import pasac.sleepino.core.bedtimeDisplay
import pasac.sleepino.sky.skyPalette
import pasac.sleepino.ui.*
import kotlinx.coroutines.launch
import java.util.Locale

@AndroidEntryPoint class MainActivity: AppCompatActivity() {
 private val vm: AppViewModel by viewModels()
 private var requestedAction by mutableStateOf<String?>(null)
 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState);enableEdgeToEdge()
  requestedAction=if(savedInstanceState==null)intent.action else null
  setContent {
   val s by vm.state.collectAsStateWithLifecycle()
   val prefs=s?.config?.prefs?:Preferences()
   AppLanguageResources(prefs.language) { SleepTheme(prefs) {
    val reduced = LocalReducedMotion.current
    Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background) {
     Crossfade(targetState = s == null, animationSpec = enterSpec(reduced), label = "app-bootstrap") { loading ->
      if (loading) {
       Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
      } else {
       val state = s ?: return@Crossfade
       val nav = rememberNavController()
       val firstRoute = remember { if (prefs.onboarded) "dashboard" else "welcome" }
       var editor by rememberSaveable { mutableStateOf<String?>(null) }
       var homePage by rememberSaveable { mutableIntStateOf(0) }
       val backStack by nav.currentBackStackEntryAsState()
       val currentRoute = backStack?.destination?.route
       val view = LocalView.current
       val darkTheme = when (prefs.theme) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.LIGHT -> false; else -> true }
       val lightBars = if (!prefs.liquidGlass) false else if (currentRoute == "dashboard" && homePage == 0) {
        val phase = bedtimeDisplay(state.config, state.now, state.occurrence, state.confirmed, state.activeSession, state.holidays).phase
        skyPalette(phase).ink.luminance() < 0.25f
       } else !darkTheme
       if (!view.isInEditMode) {
        SideEffect {
         val controller = WindowCompat.getInsetsController(window, view)
         controller.isAppearanceLightStatusBars = lightBars
         controller.isAppearanceLightNavigationBars = lightBars
        }
       }
       val snackbar = remember { SnackbarHostState() }
       val scope = rememberCoroutineScope()
       val resources = LocalResources.current
       val confirmed: (String) -> Unit = {
        scope.launch { snackbar.showSnackbar(resources.getString(R.string.sleep_confirmed)) }
       }
       LaunchedEffect(vm, resources) { vm.message.collect { snackbar.showSnackbar(resources.getString(it)) } }
       LaunchedEffect(vm, resources) {
        vm.deletedRecords.collect { record ->
         val result = snackbar.showSnackbar(resources.getString(R.string.log_deleted), resources.getString(R.string.undo),
          withDismissAction = true, duration = SnackbarDuration.Long)
         if (result == SnackbarResult.ActionPerformed) vm.restoreRecord(record)
        }
       }
       LaunchedEffect(prefs.language) { val locales = if (prefs.language == "system") LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(prefs.language); if (AppCompatDelegate.getApplicationLocales() != locales) AppCompatDelegate.setApplicationLocales(locales) }
       LaunchedEffect(requestedAction) { if (requestedAction == ACTION_SLEEP) { requestedAction = null; vm.confirm(confirmed) } }
       LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.resume() }
       val scaffoldBg by animateColorAsState(
        if (prefs.liquidGlass) Color.Transparent else MaterialTheme.colorScheme.background,
        enterSpec(reduced, MotionTokens.ThemeMs),
        label = "scaffold-bg"
       )
       val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
       Scaffold(
        snackbarHost = {
         if (prefs.liquidGlass) LiquidGlassSnackbarHost(snackbar, Modifier.navigationBarsPadding())
         else SnackbarHost(snackbar)
        },
        containerColor = scaffoldBg,
        contentWindowInsets = if (prefs.liquidGlass) WindowInsets(0) else ScaffoldDefaults.contentWindowInsets
       ) { padding ->
        Box(
         Modifier.fillMaxSize().then(if (prefs.liquidGlass) Modifier else Modifier.padding(padding)),
         contentAlignment = Alignment.TopCenter
        ) {
         NavHost(
          nav,
          startDestination = firstRoute,
          modifier = Modifier.fillMaxSize(),
          enterTransition = { navEnter(reduced, isPop = false, isRtl = isRtl) },
          exitTransition = { navExit(reduced, isPop = false, isRtl = isRtl) },
          popEnterTransition = { navEnter(reduced, isPop = true, isRtl = isRtl) },
          popExitTransition = { navExit(reduced, isPop = true, isRtl = isRtl) }
         ) {
          composable("welcome") {
           val begin = dropUnlessResumed { nav.navigate("dashboard") { popUpTo("welcome") { inclusive = true } } }
           Onboarding(state, vm, { editor = it }, begin)
          }
          composable("dashboard") {
           val openSettings = dropUnlessResumed { nav.navigate("settings") { launchSingleTop = true } }
           HomePages(
            dashboard = { onReports, pagerOffset -> Dashboard(state, vm, openSettings, onReports, { editor = it }, confirmed, pagerOffsetFraction = pagerOffset) },
            reports = { onBack -> StatisticsScreen(state, vm, onBack = onBack, onSettings = openSettings) },
            onPageChanged = { homePage = it }
           )
          }
          composable("settings") {
           SettingsScreen(
            s = state,
            vm = vm,
            onBack = dropUnlessResumed { nav.popBackStack() },
            onEditor = { editor = it },
            page = SettingsPage.HUB,
            onOpenPage = { page -> nav.navigate(page.route) { launchSingleTop = true } }
           )
          }
          for (subPage in listOf(SettingsPage.APPEARANCE, SettingsPage.TIME, SettingsPage.PERMISSIONS, SettingsPage.DATA)) {
           composable(subPage.route) {
            SettingsScreen(
             s = state,
             vm = vm,
             onBack = dropUnlessResumed { nav.popBackStack() },
             onEditor = { editor = it },
             page = subPage,
             onOpenPage = { page -> nav.navigate(page.route) { launchSingleTop = true } }
            )
           }
          }
         }
         editor?.let { EditorSheet(it, state, vm) { editor = null } }
        }
       }
      }
     }
    }
   } }
  }
 }
 override fun onNewIntent(intent: Intent){super.onNewIntent(intent);setIntent(intent);requestedAction=intent.action}
 companion object {const val ACTION_SLEEP="pasac.sleepino.SLEEP_FROM_SHORTCUT"}
}

@Composable
internal fun AppLanguageResources(language: String, content: @Composable () -> Unit) {
 val context = LocalContext.current
 val configuration = LocalConfiguration.current
 val resources = LocalResources.current
 // Compose can render before AppCompat reapplies the selected locale to the activity.
 val localized = remember(context,configuration,language) {
  if (language == "system" || language == configuration.locales[0].language) null
  else context.createConfigurationContext(Configuration(configuration).apply {
   setLocale(Locale.forLanguageTag(language))
  }).resources
 }
 val direction = if (localized == null) LocalLayoutDirection.current
  else if (localized.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL) LayoutDirection.Rtl
  else LayoutDirection.Ltr
 CompositionLocalProvider(
  LocalResources provides (localized ?: resources),
  LocalConfiguration provides (localized?.configuration ?: configuration),
  LocalLayoutDirection provides direction,
  content = content
 )
}

@Composable
internal fun HomePages(
 dashboard: @Composable (onReports: () -> Unit, pagerOffsetFraction: Float) -> Unit,
 reports: @Composable (onBack: () -> Unit) -> Unit,
 onPageChanged: (Int) -> Unit = {}
) {
 val pager = rememberPagerState { 2 }
 val scope = rememberCoroutineScope()
 val reduced = LocalReducedMotion.current
 LaunchedEffect(pager.currentPage) { onPageChanged(pager.currentPage) }
 fun goToPage(page: Int) {
  scope.launch {
   if (reduced) pager.scrollToPage(page)
   else pager.animateScrollToPage(page, animationSpec = spring(dampingRatio = 0.86f, stiffness = 380f))
  }
 }
 HorizontalPager(
  state = pager,
  modifier = Modifier.fillMaxSize()
 ) { page ->
  val pageOffset = (pager.currentPage - page) + pager.currentPageOffsetFraction
  Box(
   Modifier.fillMaxSize().graphicsLayer {
    if (!reduced) {
     val offset = pageOffset.absoluteValue.coerceIn(0f, 1f)
     if (offset > 0.001f) {
      val scale = 1f - 0.03f * offset
      scaleX = scale
      scaleY = scale
      alpha = 1f - 0.14f * offset
     }
    }
   }
  ) {
   if (page == 0) dashboard({ goToPage(1) }, (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, 1f)) else reports { goToPage(0) }
  }
 }
}

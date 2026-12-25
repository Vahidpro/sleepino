package pasac.sleepino.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text as semanticsText
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal object MotionTokens {
 const val PressDownMs = 85
 const val PressReleaseMs = 155
 const val FastMs = 150
 const val StandardMs = 220
 const val HeroSwapMs = 240
 const val ExitMs = 170
 const val NavMs = 280
 const val ThemeMs = 340
 const val ChartMs = 320
 const val SkyMs = 560
 val EmphasisEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
 val ExitEasing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
 val StandardEasing = FastOutSlowInEasing
}

internal fun <T> enterSpec(
 reduced: Boolean,
 durationMillis: Int = MotionTokens.StandardMs
): FiniteAnimationSpec<T> =
 if (reduced) snap() else tween(durationMillis, easing = MotionTokens.EmphasisEasing)

internal fun <T> exitSpec(
 reduced: Boolean,
 durationMillis: Int = MotionTokens.ExitMs
): FiniteAnimationSpec<T> =
 if (reduced) snap() else tween(durationMillis, easing = MotionTokens.ExitEasing)

internal fun <T> softSpring(
 reduced: Boolean,
 visibilityThreshold: T? = null
): FiniteAnimationSpec<T> =
 if (reduced) snap() else spring(dampingRatio = 0.82f, stiffness = 460f, visibilityThreshold = visibilityThreshold)

internal fun pillEnter(reduced: Boolean): EnterTransition = if (reduced) EnterTransition.None else
 fadeIn(enterSpec(false, MotionTokens.FastMs)) +
  scaleIn(enterSpec(false, MotionTokens.StandardMs), initialScale = 0.88f) +
  expandHorizontally(enterSpec(false, MotionTokens.StandardMs), expandFrom = Alignment.CenterHorizontally)

internal fun pillExit(reduced: Boolean): ExitTransition = if (reduced) ExitTransition.None else
 fadeOut(exitSpec(false, MotionTokens.FastMs)) +
  scaleOut(exitSpec(false, MotionTokens.FastMs), targetScale = 0.88f) +
  shrinkHorizontally(exitSpec(false, MotionTokens.ExitMs), shrinkTowards = Alignment.CenterHorizontally)

internal fun chipIconEnter(reduced: Boolean): EnterTransition = if (reduced) EnterTransition.None else
 fadeIn(enterSpec(false, MotionTokens.FastMs)) +
  scaleIn(enterSpec(false, MotionTokens.FastMs), initialScale = 0.55f) +
  expandHorizontally(enterSpec(false, MotionTokens.FastMs), expandFrom = Alignment.Start)

internal fun chipIconExit(reduced: Boolean): ExitTransition = if (reduced) ExitTransition.None else
 fadeOut(exitSpec(false, 120)) +
  scaleOut(exitSpec(false, 120), targetScale = 0.55f) +
  shrinkHorizontally(exitSpec(false, 120), shrinkTowards = Alignment.Start)

internal fun badgeEnter(reduced: Boolean): EnterTransition = if (reduced) EnterTransition.None else
 fadeIn(enterSpec(false, MotionTokens.StandardMs)) +
  scaleIn(enterSpec(false, MotionTokens.StandardMs), initialScale = 0.90f)

internal fun badgeExit(reduced: Boolean): ExitTransition = if (reduced) ExitTransition.None else
 fadeOut(exitSpec(false, MotionTokens.FastMs)) +
  scaleOut(exitSpec(false, MotionTokens.FastMs), targetScale = 0.90f)

internal fun topBarEnter(reduced: Boolean): EnterTransition = if (reduced) EnterTransition.None else
 fadeIn(enterSpec(false, MotionTokens.ThemeMs)) +
  slideInVertically(enterSpec(false, MotionTokens.ThemeMs)) { -(it * 0.45f).toInt() } +
  expandVertically(enterSpec(false, MotionTokens.ThemeMs), expandFrom = Alignment.Top)

internal fun topBarExit(reduced: Boolean): ExitTransition = if (reduced) ExitTransition.None else
 fadeOut(exitSpec(false, MotionTokens.StandardMs)) +
  slideOutVertically(exitSpec(false, MotionTokens.StandardMs)) { -(it * 0.45f).toInt() } +
  shrinkVertically(exitSpec(false, MotionTokens.StandardMs), shrinkTowards = Alignment.Top)

internal fun minimalRevealEnter(reduced: Boolean): EnterTransition = if (reduced) EnterTransition.None else
 fadeIn(enterSpec(false, MotionTokens.StandardMs)) +
  slideInVertically(enterSpec(false, MotionTokens.StandardMs)) { -(it * 0.35f).toInt() } +
  scaleIn(enterSpec(false, MotionTokens.StandardMs), initialScale = 0.92f)

internal fun minimalRevealExit(reduced: Boolean): ExitTransition = if (reduced) ExitTransition.None else
 fadeOut(exitSpec(false, MotionTokens.ExitMs)) +
  slideOutVertically(exitSpec(false, MotionTokens.ExitMs)) { -(it * 0.35f).toInt() } +
  scaleOut(exitSpec(false, MotionTokens.ExitMs), targetScale = 0.92f)

internal fun slideDirectionSign(forward: Boolean, isRtl: Boolean): Int =
 if (forward xor isRtl) 1 else -1

private fun instantTransform(): ContentTransform = ContentTransform(
 targetContentEnter = EnterTransition.None,
 initialContentExit = ExitTransition.None,
 sizeTransform = SizeTransform(clip = false) { _, _ -> snap() }
)

internal fun swapTransform(
 reduced: Boolean,
 durationMillis: Int = MotionTokens.StandardMs,
 scale: Float = 0.96f
): ContentTransform {
 if (reduced) return instantTransform()
 val outMs = minOf(MotionTokens.ExitMs, durationMillis)
 return ContentTransform(
  targetContentEnter = fadeIn(enterSpec(false, durationMillis)) +
   scaleIn(enterSpec(false, durationMillis), initialScale = scale),
  initialContentExit = fadeOut(exitSpec(false, outMs)) +
   scaleOut(exitSpec(false, outMs), targetScale = scale),
  sizeTransform = SizeTransform(clip = false) { _, _ -> enterSpec(false, durationMillis) }
 )
}

internal fun subtleFadeTransform(
 reduced: Boolean,
 durationMillis: Int = MotionTokens.StandardMs
): ContentTransform {
 if (reduced) return instantTransform()
 val outMs = minOf(MotionTokens.ExitMs, durationMillis)
 return ContentTransform(
  targetContentEnter = fadeIn(enterSpec(false, durationMillis)),
  initialContentExit = fadeOut(exitSpec(false, outMs)),
  sizeTransform = SizeTransform(clip = false) { _, _ -> enterSpec(false, durationMillis) }
 )
}

internal fun directionalSlideTransform(
 reduced: Boolean,
 forward: Boolean,
 isRtl: Boolean,
 slideFraction: Float = 0.14f
): ContentTransform {
 if (reduced) return instantTransform()
 val dir = slideDirectionSign(forward, isRtl)
 return ContentTransform(
  targetContentEnter = fadeIn(enterSpec(false, MotionTokens.StandardMs)) +
   slideInHorizontally(enterSpec(false, MotionTokens.StandardMs)) { (it * slideFraction * dir).toInt() },
  initialContentExit = fadeOut(exitSpec(false, MotionTokens.ExitMs)) +
   slideOutHorizontally(exitSpec(false, MotionTokens.ExitMs)) { (-it * slideFraction * dir).toInt() },
  sizeTransform = SizeTransform(clip = false) { _, _ -> enterSpec(false, MotionTokens.StandardMs) }
 )
}

internal fun verticalTickerTransform(
 reduced: Boolean,
 increasing: Boolean,
 slideFraction: Float = 0.22f,
 durationMillis: Int = MotionTokens.StandardMs
): ContentTransform {
 if (reduced) return instantTransform()
 val dir = if (increasing) 1 else -1
 val outMs = minOf(MotionTokens.ExitMs, durationMillis)
 return ContentTransform(
  targetContentEnter = fadeIn(enterSpec(false, durationMillis)) +
   slideInVertically(enterSpec(false, durationMillis)) { (it * slideFraction * dir).toInt() },
  initialContentExit = fadeOut(exitSpec(false, outMs)) +
   slideOutVertically(exitSpec(false, outMs)) { (-it * slideFraction * dir).toInt() },
  sizeTransform = SizeTransform(clip = false) { _, _ -> enterSpec(false, durationMillis) }
 )
}

internal fun navEnter(reduced: Boolean, isPop: Boolean, isRtl: Boolean): EnterTransition {
 if (reduced) return EnterTransition.None
 val sign = slideDirectionSign(!isPop, isRtl)
 val base = fadeIn(enterSpec(false, MotionTokens.NavMs)) +
  slideInHorizontally(enterSpec(false, MotionTokens.NavMs)) { (it * 0.08f * sign).toInt() }
 return if (isPop) base + scaleIn(enterSpec(false, MotionTokens.NavMs), initialScale = 0.985f) else base
}

internal fun navExit(reduced: Boolean, isPop: Boolean, isRtl: Boolean): ExitTransition {
 if (reduced) return ExitTransition.None
 val sign = slideDirectionSign(!isPop, isRtl)
 return fadeOut(exitSpec(false, MotionTokens.ExitMs)) +
  slideOutHorizontally(exitSpec(false, MotionTokens.ExitMs)) { (it * -0.05f * sign).toInt() }
}

@Composable
internal fun AnimatedValueText(
 text: String,
 modifier: Modifier = Modifier,
 style: TextStyle = LocalTextStyle.current,
 color: Color = Color.Unspecified,
 textAlign: TextAlign? = null,
 maxLines: Int = Int.MAX_VALUE,
 overflow: TextOverflow = TextOverflow.Clip,
 fontWeight: FontWeight? = null,
 label: String = "animated-value-text"
) {
 val reduced = LocalReducedMotion.current
 val driftPx = with(LocalDensity.current) { 4.dp.toPx().toInt() }
 AnimatedContent(
  targetState = text,
  modifier = modifier,
  transitionSpec = {
   if (reduced) {
    (EnterTransition.None togetherWith ExitTransition.None)
     .using(SizeTransform(clip = false) { _, _ -> snap() })
   } else {
    ((fadeIn(enterSpec(false, MotionTokens.FastMs)) +
     slideInVertically(enterSpec(false, MotionTokens.StandardMs)) { driftPx }) togetherWith
     fadeOut(exitSpec(false, 130)))
     .using(SizeTransform(clip = false) { _, _ -> enterSpec(false, MotionTokens.StandardMs) })
   }
  },
  label = label
 ) { shown ->
  Text(
   text = shown,
   modifier = Modifier.hideOutgoingContent(shown != text),
   style = style,
   color = color,
   textAlign = textAlign,
   maxLines = maxLines,
   overflow = overflow,
   fontWeight = fontWeight
  )
 }
}

@Composable
internal fun Modifier.dialogEntryMotion(): Modifier {
 val instant = LocalReducedMotion.current || LocalInspectionMode.current
 val progress = remember { Animatable(if (instant) 1f else 0f) }
 LaunchedEffect(instant) {
  if (instant) progress.snapTo(1f)
  else progress.animateTo(1f, enterSpec(false, MotionTokens.StandardMs))
 }
 val slidePx = with(LocalDensity.current) { 12.dp.toPx() }
 return graphicsLayer {
  val p = progress.value
  alpha = p
  scaleX = 0.92f + 0.08f * p
  scaleY = 0.92f + 0.08f * p
  translationY = (1f - p) * slidePx
 }
}

@Composable
internal fun Modifier.overlayEntryMotion(): Modifier {
 val instant = LocalReducedMotion.current || LocalInspectionMode.current
 val progress = remember { Animatable(if (instant) 1f else 0f) }
 LaunchedEffect(instant) {
  if (instant) progress.snapTo(1f)
  else progress.animateTo(1f, enterSpec(false, MotionTokens.NavMs))
 }
 val slidePx = with(LocalDensity.current) { 10.dp.toPx() }
 return graphicsLayer {
  val p = progress.value
  alpha = p
  scaleX = 0.95f + 0.05f * p
  scaleY = 0.95f + 0.05f * p
  translationY = (1f - p) * slidePx
 }
}

@Composable
internal fun AnimatedDialogEntry(
 modifier: Modifier = Modifier,
 content: @Composable () -> Unit
) {
 Box(modifier.dialogEntryMotion()) {
  content()
 }
}

@Composable
internal fun Modifier.tactilePress(
 interactionSource: InteractionSource,
 targetScale: Float = 0.982f
): Modifier {
 val pressed by interactionSource.collectIsPressedAsState()
 val reduced = LocalReducedMotion.current
 val scale by animateFloatAsState(
  targetValue = if (pressed && !reduced) targetScale else 1f,
  animationSpec = if (reduced) snap() else tween(
   durationMillis = if (pressed) MotionTokens.PressDownMs else MotionTokens.PressReleaseMs,
   easing = MotionTokens.StandardEasing
  ),
  label = "tactile-press"
 )
 return graphicsLayer {
  scaleX = scale
  scaleY = scale
 }
}

@Composable
internal fun animateColorSchemeAsState(target: ColorScheme, reduced: Boolean): ColorScheme {
 if (reduced || LocalInspectionMode.current) return target
 val spec = enterSpec<Color>(false, MotionTokens.ThemeMs)
 val primary by animateColorAsState(target.primary, spec, label = "scheme-primary")
 val onPrimary by animateColorAsState(target.onPrimary, spec, label = "scheme-onPrimary")
 val primaryContainer by animateColorAsState(target.primaryContainer, spec, label = "scheme-primaryContainer")
 val onPrimaryContainer by animateColorAsState(target.onPrimaryContainer, spec, label = "scheme-onPrimaryContainer")
 val secondary by animateColorAsState(target.secondary, spec, label = "scheme-secondary")
 val onSecondary by animateColorAsState(target.onSecondary, spec, label = "scheme-onSecondary")
 val background by animateColorAsState(target.background, spec, label = "scheme-background")
 val onBackground by animateColorAsState(target.onBackground, spec, label = "scheme-onBackground")
 val surface by animateColorAsState(target.surface, spec, label = "scheme-surface")
 val onSurface by animateColorAsState(target.onSurface, spec, label = "scheme-onSurface")
 val surfaceVariant by animateColorAsState(target.surfaceVariant, spec, label = "scheme-surfaceVariant")
 val onSurfaceVariant by animateColorAsState(target.onSurfaceVariant, spec, label = "scheme-onSurfaceVariant")
 val outline by animateColorAsState(target.outline, spec, label = "scheme-outline")
 val outlineVariant by animateColorAsState(target.outlineVariant, spec, label = "scheme-outlineVariant")
 val error by animateColorAsState(target.error, spec, label = "scheme-error")
 val onError by animateColorAsState(target.onError, spec, label = "scheme-onError")
 return target.copy(
  primary = primary,
  onPrimary = onPrimary,
  primaryContainer = primaryContainer,
  onPrimaryContainer = onPrimaryContainer,
  secondary = secondary,
  onSecondary = onSecondary,
  background = background,
  onBackground = onBackground,
  surface = surface,
  onSurface = onSurface,
  surfaceVariant = surfaceVariant,
  onSurfaceVariant = onSurfaceVariant,
  outline = outline,
  outlineVariant = outlineVariant,
  error = error,
  onError = onError
 )
}

internal fun staggerDelayMillis(index: Int): Long = (index.coerceIn(0, 5) * 45L)

@Composable
internal fun OdometerText(
 text: String,
 modifier: Modifier = Modifier,
 style: TextStyle = LocalTextStyle.current,
 color: Color = Color.Unspecified,
 textAlign: TextAlign? = null,
 increasing: Boolean = true,
 label: String = "odometer-text"
) {
 val reduced = LocalReducedMotion.current || LocalInspectionMode.current
 if (reduced) {
  Text(
   text = text,
   modifier = modifier,
   style = style,
   color = color,
   textAlign = textAlign,
   maxLines = 1
  )
  return
 }
 CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
  Row(
   modifier = modifier.clearAndSetSemantics { this.semanticsText = AnnotatedString(text) },
   verticalAlignment = Alignment.CenterVertically,
   horizontalArrangement = Arrangement.Center
  ) {
   text.forEachIndexed { index, ch ->
    val isDigit = ch.isDigit() || ch in '۰'..'۹'
    if (isDigit) {
     AnimatedContent(
      targetState = ch,
      transitionSpec = {
       verticalTickerTransform(
        reduced = false,
        increasing = increasing,
        slideFraction = 0.45f,
        durationMillis = MotionTokens.StandardMs
       )
      },
      label = "$label-$index"
     ) { digit ->
      Text(
       text = digit.toString(),
       modifier = Modifier.hideOutgoingContent(digit != ch),
       style = style,
       color = color,
       maxLines = 1
      )
     }
    } else {
     Text(
      text = ch.toString(),
      style = style,
      color = color,
      maxLines = 1
     )
    }
   }
  }
 }
}

@Composable
internal fun AnimatedProgressRing(
 progress: Float,
 color: Color,
 trackColor: Color,
 modifier: Modifier = Modifier,
 strokeWidth: Dp = 5.dp
) {
 val reduced = LocalReducedMotion.current || LocalInspectionMode.current
 val animated by animateFloatAsState(
  targetValue = progress.coerceIn(0f, 1f),
  animationSpec = enterSpec(reduced, MotionTokens.ChartMs),
  label = "progress-ring"
 )
 Canvas(modifier) {
  val strokePx = strokeWidth.toPx()
  val inset = strokePx / 2f
  val arcSize = Size(size.width - strokePx, size.height - strokePx)
  if (arcSize.minDimension <= 0f) return@Canvas
  drawArc(
   color = trackColor,
   startAngle = 0f,
   sweepAngle = 360f,
   useCenter = false,
   topLeft = Offset(inset, inset),
   size = arcSize,
   style = Stroke(width = strokePx, cap = StrokeCap.Round)
  )
  val sweep = animated * 360f
  if (sweep > 0.5f) {
   drawArc(
    color = color,
    startAngle = -90f,
    sweepAngle = sweep,
    useCenter = false,
    topLeft = Offset(inset, inset),
    size = arcSize,
    style = Stroke(width = strokePx, cap = StrokeCap.Round)
   )
   if (animated > 0.03f) {
    val rad = (-90f + sweep) * (PI.toFloat() / 180f)
    val radius = arcSize.minDimension / 2f
    val tip = Offset(center.x + cos(rad) * radius, center.y + sin(rad) * radius)
    drawCircle(color = color.copy(alpha = 0.28f), radius = strokePx * 1.15f, center = tip)
   }
  }
 }
}

@Composable
internal fun SleepCelebrationRipple(
 trigger: Int,
 accentColor: Color,
 modifier: Modifier = Modifier
) {
 val reduced = LocalReducedMotion.current || LocalInspectionMode.current
 val progress = remember { Animatable(0f) }
 LaunchedEffect(trigger) {
  if (trigger > 0 && !reduced) {
   progress.snapTo(0f)
   progress.animateTo(1f, tween(durationMillis = 900, easing = MotionTokens.EmphasisEasing))
   progress.snapTo(0f)
  }
 }
 val p = progress.value
 if (p <= 0f || p >= 1f) return
 Canvas(modifier.fillMaxSize()) {
  val origin = Offset(size.width * 0.5f, size.height * 0.72f)
  val maxR = size.maxDimension * 0.85f
  val fade = (1f - p) * (1f - p)
  drawCircle(
   brush = Brush.radialGradient(
    listOf(accentColor.copy(alpha = 0.24f * fade), Color.Transparent),
    center = origin,
    radius = maxR * (0.18f + 0.82f * p)
   ),
   radius = maxR * (0.18f + 0.82f * p),
   center = origin
  )
  drawCircle(
   color = Color.White.copy(alpha = 0.22f * fade),
   radius = maxR * (0.10f + 0.65f * p),
   center = origin,
   style = Stroke(width = 2.dp.toPx())
  )
  for (i in 0 until 12) {
   val spreadX = ((i - 5.5f) / 6f) * size.width * 0.42f * (0.35f + 0.65f * p)
   val riseY = size.height * (0.12f + (i % 4) * 0.08f) * p
   val sway = sin(p * PI.toFloat() * 2f + i * 1.1f) * 8.dp.toPx()
   val pt = Offset(origin.x + spreadX + sway, origin.y - riseY)
   drawCircle(
    color = if (i % 2 == 0) accentColor.copy(alpha = 0.75f * fade) else Color.White.copy(alpha = 0.70f * fade),
    radius = (2.2f + (i % 3) * 0.8f).dp.toPx() * (1f - p * 0.35f),
    center = pt
   )
  }
 }
}

@Composable
internal fun Modifier.staggeredReveal(index: Int, key: Any = Unit): Modifier {
 val instant = LocalReducedMotion.current || LocalInspectionMode.current
 var revealed by rememberSaveable(key, index) { mutableStateOf(instant) }
 val progress = remember { Animatable(if (instant || revealed) 1f else 0f) }
 LaunchedEffect(instant, revealed) {
  if (instant || revealed) {
   progress.snapTo(1f)
  } else {
   delay(staggerDelayMillis(index))
   progress.animateTo(1f, enterSpec(false, MotionTokens.StandardMs))
   revealed = true
  }
 }
 val slidePx = with(LocalDensity.current) { 10.dp.toPx() }
 return graphicsLayer {
  val p = progress.value
  alpha = p
  translationY = (1f - p) * slidePx
 }
}

@Composable
internal fun rememberSkyTiltOffset(enabled: Boolean): State<Offset> {
 val reduced = LocalReducedMotion.current || LocalInspectionMode.current
 val context = LocalContext.current
 val lifecycleOwner = LocalLifecycleOwner.current
 val maxPx = with(LocalDensity.current) { 14.dp.toPx() }
 val state = remember { mutableStateOf(Offset.Zero) }

 DisposableEffect(enabled, reduced, context, lifecycleOwner, maxPx) {
  if (!enabled || reduced) {
   state.value = Offset.Zero
   return@DisposableEffect onDispose { }
  }
  val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
  val sensor = manager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
   ?: manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
  if (manager == null || sensor == null) {
   state.value = Offset.Zero
   return@DisposableEffect onDispose { }
  }
  var baseX: Float? = null
  var baseY: Float? = null
  var filteredX = 0f
  var filteredY = 0f
  var registered = false

  val listener = object : SensorEventListener {
   override fun onSensorChanged(event: SensorEvent) {
    val gx = event.values.getOrNull(0) ?: return
    val gy = event.values.getOrNull(1) ?: return
    if (baseX == null || baseY == null) {
     baseX = gx
     baseY = gy
    }
    val targetX = (-(gx - (baseX ?: 0f)) / 5f).coerceIn(-1f, 1f) * maxPx
    val targetY = ((gy - (baseY ?: 0f)) / 5f).coerceIn(-1f, 1f) * maxPx
    val alpha = 0.08f
    filteredX += (targetX - filteredX) * alpha
    filteredY += (targetY - filteredY) * alpha
    state.value = Offset(filteredX, filteredY)
   }
   override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
  }

  fun startListening() {
   if (!registered) {
    manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
    registered = true
   }
  }

  fun stopListening() {
   if (registered) {
    manager.unregisterListener(listener)
    registered = false
   }
  }

  if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) startListening()
  val observer = LifecycleEventObserver { _, event ->
   if (event == Lifecycle.Event.ON_RESUME) startListening()
   else if (event == Lifecycle.Event.ON_PAUSE) stopListening()
  }
  lifecycleOwner.lifecycle.addObserver(observer)

  onDispose {
   lifecycleOwner.lifecycle.removeObserver(observer)
   stopListening()
   state.value = Offset.Zero
  }
 }
 return state
}

@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package pasac.sleepino.ui

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import pasac.sleepino.R
import kotlin.math.roundToInt

val LocalLiquidGlass = staticCompositionLocalOf { false }

@Immutable
data class LiquidGlassThemeState(
 val enabled: Boolean = false,
 val dark: Boolean = true,
 val amoled: Boolean = false,
 val accent: Color = SleepColor
)

val LocalLiquidGlassTheme = staticCompositionLocalOf { LiquidGlassThemeState() }

internal object GlassMetrics {
 val IconButtonTouch = 48.dp
 val IconButtonVisual = 44.dp
 val IconGlyphSize = 20.dp
 val HeaderPillHeight = 44.dp
 val HeaderTitleSize = 16.sp
 val DateTitleSize = 14.5.sp
 val DateYearSize = 11.5.sp
 val SheetTitleSize = 20.sp
 val ControlPillHeight = 44.dp
 val BadgeHeight = 34.dp
 val ButtonHeight = 48.dp
 val ButtonFontSize = 14.sp
 val ChipHeight = 36.dp
 val ChipFontSize = 13.sp
 val SegmentedThumbHeight = 36.dp
 val SegmentedFontSize = 12.5.sp
 val SwatchSize = 32.dp
 val PanelRadius = 26.dp
 val HeroCardRadius = 32.dp
 val BorderWidth = 0.9.dp
}

@Composable
internal fun glassSheetTitleStyle(): TextStyle =
 if (LocalLiquidGlass.current) {
  MaterialTheme.typography.titleLarge.copy(
   fontSize = GlassMetrics.SheetTitleSize,
   lineHeight = 26.sp,
   fontWeight = FontWeight.SemiBold
  )
 } else {
  MaterialTheme.typography.headlineMedium
 }

enum class GlassTone {
 PANEL,
 FLOATING_BAR,
 PILL,
 HERO_CARD,
 CHIP,
 SHEET,
 DIALOG,
 INSET
}

@Stable
class LiquidGlassBackdropState internal constructor(
 internal val blurredLayer: GraphicsLayer,
 internal val rawLayer: GraphicsLayer
) {
 internal var originInRoot by mutableStateOf(Offset.Zero)
}

val LocalGlassBackdrop = compositionLocalOf<LiquidGlassBackdropState?> { null }
internal val LocalGlassShimmerShift = compositionLocalOf { 0f }

private class RootPositionHolder {
 var value by mutableStateOf(Offset.Zero)
}

private const val LIQUID_GLASS_REFRACTION_AGSL = """
uniform shader backdrop;
uniform float2 size;
uniform float cornerRadius;
uniform float strength;

float roundedBoxSdf(float2 p, float2 halfSize, float r) {
    float2 q = abs(p) - halfSize + float2(r);
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

half4 main(float2 fragCoord) {
    float2 halfSize = size * 0.5;
    float r = clamp(cornerRadius, 1.0, min(halfSize.x, halfSize.y));
    float2 p = fragCoord - halfSize;
    float d = roundedBoxSdf(p, halfSize, r);
    float bezel = min(min(halfSize.x, halfSize.y) * 0.40, 18.0);
    // Inside the rounded box d < 0 and on the edge d == 0: 0 in center, 1 at edge.
    float rim = smoothstep(-bezel, 0.0, d);
    float eps = 1.5;
    float2 grad = float2(
        roundedBoxSdf(p + float2(eps, 0.0), halfSize, r) - roundedBoxSdf(p - float2(eps, 0.0), halfSize, r),
        roundedBoxSdf(p + float2(0.0, eps), halfSize, r) - roundedBoxSdf(p - float2(0.0, eps), halfSize, r)
    );
    float gLen = max(length(grad), 0.0001);
    float2 normal = grad / gLen;
    float bend = rim * rim * rim;
    float disp = bend * strength;
    float2 maxCoord = max(size - float2(0.5), float2(0.5));
    float2 cR = clamp(fragCoord - normal * (disp * 1.10), float2(0.5), maxCoord);
    float2 cG = clamp(fragCoord - normal * disp, float2(0.5), maxCoord);
    float2 cB = clamp(fragCoord - normal * (disp * 0.90), float2(0.5), maxCoord);
    half rCh = backdrop.eval(cR).r;
    half4 gSample = backdrop.eval(cG);
    half bCh = backdrop.eval(cB).b;
    half aCh = gSample.a;
    float fresnel = pow(rim, 2.0) * max(0.0, dot(-normal, normalize(float2(0.65, 0.76))));
    half3 col = clamp(half3(rCh, gSample.g, bCh) + half3(fresnel * 0.07 * aCh), half3(0.0), half3(aCh));
    return half4(col, aCh);
}
"""

@RequiresApi(31)
private fun applyBlurEffect(layer: GraphicsLayer, blurPx: Float) {
 layer.renderEffect = BlurEffect(blurPx, blurPx, TileMode.Clamp)
}

@RequiresApi(33)
private fun applyRefractionEffect(
 layer: GraphicsLayer,
 shader: RuntimeShader,
 width: Float,
 height: Float,
 cornerRadiusPx: Float,
 strengthPx: Float
) {
 shader.setFloatUniform("size", width, height)
 shader.setFloatUniform("cornerRadius", cornerRadiusPx)
 shader.setFloatUniform("strength", strengthPx)
 layer.renderEffect = android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "backdrop").asComposeRenderEffect()
}

@Composable
fun LiquidGlassBackdropHost(
 modifier: Modifier = Modifier,
 blurRadius: Dp = 26.dp,
 backdrop: @Composable BoxScope.() -> Unit,
 content: @Composable BoxScope.() -> Unit
) {
 val canBlur = Build.VERSION.SDK_INT >= 31 && !LocalInspectionMode.current
 val blurredLayer = rememberGraphicsLayer()
 val rawLayer = rememberGraphicsLayer()
 val state = remember(blurredLayer, rawLayer) { LiquidGlassBackdropState(blurredLayer, rawLayer) }
 val blurPx = with(LocalDensity.current) { blurRadius.toPx().coerceAtLeast(1f) }

 Box(
  modifier.onGloballyPositioned { coords ->
   if (coords.isAttached) state.originInRoot = coords.positionInRoot()
  }
 ) {
  Box(
   Modifier
    .matchParentSize()
    .then(
     if (canBlur) {
      Modifier.drawWithContent {
       val w = size.width.roundToInt()
       val h = size.height.roundToInt()
       if (Build.VERSION.SDK_INT >= 31 && drawContext.canvas.nativeCanvas.isHardwareAccelerated && w > 0 && h > 0) {
        val intSize = IntSize(w, h)
        rawLayer.record(intSize) {
         this@drawWithContent.drawContent()
        }
        applyBlurEffect(blurredLayer, blurPx)
        blurredLayer.record(intSize) {
         drawLayer(rawLayer)
        }
        drawLayer(rawLayer)
       } else {
        drawContent()
       }
      }
     } else {
      Modifier
     }
    ),
   content = backdrop
  )
  CompositionLocalProvider(LocalGlassBackdrop provides if (canBlur) state else null) {
   content()
  }
 }
}

@Composable
fun LiquidGlassScrollScreen(
 modifier: Modifier = Modifier,
 scrollTick: () -> Int = { 0 },
 topFadeHeight: Dp = 66.dp,
 header: @Composable BoxScope.() -> Unit,
 content: @Composable BoxScope.() -> Unit
) {
 val canBlur = Build.VERSION.SDK_INT >= 31 && !LocalInspectionMode.current
 val density = LocalDensity.current
 val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
 val fadeEndPx = with(density) { (statusTop + topFadeHeight).toPx() }
 val fadeBandPx = with(density) { 22.dp.toPx() }
 val fadedContent: @Composable BoxScope.() -> Unit = {
  Box(
   Modifier
    .fillMaxSize()
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
     drawContent()
     val endY = fadeEndPx.coerceAtMost(size.height)
     val startY = (endY - fadeBandPx).coerceAtLeast(0f)
     if (endY > 0f) {
      drawRect(
       brush = Brush.verticalGradient(
        0f to Color.Transparent,
        (startY / endY).coerceIn(0f, 1f) to Color.Transparent,
        1f to Color.Black,
        startY = 0f,
        endY = endY
       ),
       size = Size(size.width, endY),
       blendMode = BlendMode.DstIn
      )
     }
    },
   content = content
  )
 }

 if (!canBlur) {
  Box(modifier.fillMaxSize()) {
   AmbientGlassBackdrop(Modifier.matchParentSize())
   fadedContent()
   header()
  }
  return
 }

 LiquidGlassBackdropHost(
  modifier = modifier.fillMaxSize(),
  blurRadius = 28.dp,
  backdrop = { AmbientGlassBackdrop(Modifier.matchParentSize()) }
 ) {
  val ambientState = LocalGlassBackdrop.current
  val scrollBlurLayer = rememberGraphicsLayer()
  val scrollRawLayer = rememberGraphicsLayer()
  val scrollState = remember(scrollBlurLayer, scrollRawLayer) {
   LiquidGlassBackdropState(scrollBlurLayer, scrollRawLayer)
  }
  val headerBlurPx = with(density) { 22.dp.toPx() }

  val reduced = LocalReducedMotion.current
  val shimmerShift by remember(reduced) {
   derivedStateOf {
    if (reduced) 0f else kotlin.math.sin(scrollTick() * 0.0028f) * 0.14f
   }
  }
  Box(
   Modifier
    .fillMaxSize()
    .onGloballyPositioned { coords ->
     if (coords.isAttached) scrollState.originInRoot = coords.positionInRoot()
    }
  ) {
   Box(
    Modifier
     .fillMaxSize()
     .drawWithContent {
      scrollTick()
      val w = size.width.roundToInt()
      val h = size.height.roundToInt()
      if (Build.VERSION.SDK_INT >= 31 && drawContext.canvas.nativeCanvas.isHardwareAccelerated && w > 0 && h > 0) {
       val intSize = IntSize(w, h)
       scrollRawLayer.record(intSize) {
        this@drawWithContent.drawContent()
       }
       applyBlurEffect(scrollBlurLayer, headerBlurPx)
       scrollBlurLayer.record(intSize) {
        drawLayer(scrollRawLayer)
       }
       drawLayer(scrollRawLayer)
      } else {
       drawContent()
      }
     }
   ) {
    if (ambientState != null) {
     Box(
      Modifier
       .matchParentSize()
       .drawBehind {
        if (ambientState.rawLayer.size.width > 0 && ambientState.rawLayer.size.height > 0) {
         drawLayer(ambientState.rawLayer)
        }
       }
     )
    }
    CompositionLocalProvider(LocalGlassShimmerShift provides shimmerShift) {
     fadedContent()
    }
   }
   CompositionLocalProvider(
    LocalGlassBackdrop provides scrollState,
    LocalGlassShimmerShift provides shimmerShift
   ) {
    header()
   }
  }
 }
}

@Composable
fun AmbientGlassBackdrop(modifier: Modifier = Modifier) {
 val theme = LocalLiquidGlassTheme.current
 val reduced = LocalReducedMotion.current || LocalInspectionMode.current
 val accent = theme.accent
 val (tTop, tMid, tBottom) = when {
  theme.dark && theme.amoled -> Triple(Color.Black, Color.Black, Color.Black)
  theme.dark -> Triple(
   lerp(Color(0xFF070C1B), accent, 0.08f),
   lerp(Color(0xFF0D1429), accent, 0.05f),
   Color(0xFF060A16)
  )
  else -> Triple(
   lerp(Color(0xFFE6EEFA), accent, 0.12f),
   Color(0xFFF3F6FC),
   lerp(Color(0xFFE9EFF9), FreeColor, 0.10f)
  )
 }
 val tBloom1 = if (theme.dark && theme.amoled) accent.copy(alpha = 0.10f) else accent.copy(alpha = 0.18f)
 val tBloom2 = when {
  theme.dark && theme.amoled -> Color(0xFF2E6BFF).copy(alpha = 0.07f)
  theme.dark -> Color(0xFF3D8BFF).copy(alpha = 0.14f)
  else -> Color(0xFF72BDF9).copy(alpha = 0.18f)
 }
 val tBloom3 = when {
  theme.dark && theme.amoled -> FreeColor.copy(alpha = 0.06f)
  theme.dark -> FreeColor.copy(alpha = 0.10f)
  else -> Color(0xFF7CE0CA).copy(alpha = 0.13f)
 }
 val tBloom4 = when {
  theme.dark && theme.amoled -> lerp(accent, Color(0xFF9C6BFF), 0.45f).copy(alpha = 0.09f)
  theme.dark -> lerp(accent, Color(0xFFA070FF), 0.45f).copy(alpha = 0.16f)
  else -> lerp(Color(0xFFF4C4DD), accent, 0.35f).copy(alpha = 0.15f)
 }
 val colorSpec = enterSpec<Color>(reduced, MotionTokens.ThemeMs)
 val topColor by animateColorAsState(tTop, colorSpec, label = "ambient-top")
 val midColor by animateColorAsState(tMid, colorSpec, label = "ambient-mid")
 val bottomColor by animateColorAsState(tBottom, colorSpec, label = "ambient-bottom")
 val bloom1 by animateColorAsState(tBloom1, colorSpec, label = "ambient-b1")
 val bloom2 by animateColorAsState(tBloom2, colorSpec, label = "ambient-b2")
 val bloom3 by animateColorAsState(tBloom3, colorSpec, label = "ambient-b3")
 val bloom4 by animateColorAsState(tBloom4, colorSpec, label = "ambient-b4")
 val b3CenterX = if (!theme.dark) 0.78f else if (theme.amoled) 0.20f else 0.15f
 val b3CenterY = if (!theme.dark) 0.58f else if (theme.amoled) 0.68f else 0.65f
 val b4CenterX = if (!theme.dark) 0.18f else 0.86f
 val b4CenterY = if (!theme.dark) 0.86f else 0.88f

 Canvas(modifier.fillMaxSize()) {
  if (size.minDimension <= 0f) return@Canvas
  val w = size.width
  val h = size.height
  drawRect(Brush.verticalGradient(listOf(topColor, midColor, bottomColor)))
  drawRadialBloom(Offset(w * 0.10f, h * 0.11f), w * 1.30f, bloom1)
  drawRadialBloom(Offset(w * 0.92f, h * 0.24f), w * 1.25f, bloom2)
  drawRadialBloom(Offset(w * b3CenterX, h * b3CenterY), w * 1.28f, bloom3)
  drawRadialBloom(Offset(w * b4CenterX, h * b4CenterY), w * 1.32f, bloom4)
 }
}

private fun DrawScope.drawRadialBloom(center: Offset, radius: Float, color: Color) {
 drawCircle(
  brush = Brush.radialGradient(listOf(color, Color.Transparent), center = center, radius = radius),
  radius = radius,
  center = center
 )
}

@Composable
internal fun Modifier.glassPressScale(interactionSource: InteractionSource): Modifier {
 val pressed by interactionSource.collectIsPressedAsState()
 val reduced = LocalReducedMotion.current
 val scale by animateFloatAsState(
  targetValue = if (pressed && !reduced) 0.962f else 1f,
  animationSpec = if (reduced) androidx.compose.animation.core.snap()
  else if (pressed) motionSpec(false, MotionTokens.PressDownMs)
  else spring(dampingRatio = 0.62f, stiffness = 520f),
  label = "glass-press-scale"
 )
 return graphicsLayer {
  scaleX = scale
  scaleY = scale
 }
}

@Composable
fun Modifier.liquidGlass(
 shape: Shape,
 tone: GlassTone,
 overLightBackdrop: Boolean? = null,
 tint: Color? = null,
 refract: Boolean = false,
 cornerRadiusHint: Dp = 28.dp,
 borderHighlight: Color? = null,
 borderWidth: Dp = GlassMetrics.BorderWidth,
 pressProgress: Float = 0f,
 shadowScale: Float = 1f,
 chromeAlpha: Float = 1f
): Modifier {
 val theme = LocalLiquidGlassTheme.current
 val backdrop = LocalGlassBackdrop.current
 val shimmerShift = if (LocalReducedMotion.current) 0f else LocalGlassShimmerShift.current
 val isLight = overLightBackdrop ?: !theme.dark
 val isInspection = LocalInspectionMode.current
 val canRefract = refract && Build.VERSION.SDK_INT >= 33 && !isInspection
 val runtimeShader = remember(canRefract) {
  if (canRefract) runCatching { RuntimeShader(LIQUID_GLASS_REFRACTION_AGSL) }.getOrNull() else null
 }
 val lensLayer = if (canRefract && runtimeShader != null) rememberGraphicsLayer() else null
 val posHolder = remember { RootPositionHolder() }
 val density = LocalDensity.current
 val cornerHintPx = with(density) { cornerRadiusHint.toPx() }
 val refractionStrengthPx = with(density) { 3.dp.toPx() }
 val borderPx = with(density) { borderWidth.toPx() }
 val reducedTheme = LocalReducedMotion.current || isInspection
 val themeSpec = enterSpec<Color>(reducedTheme, MotionTokens.ThemeMs)
 val animatedAccent by animateColorAsState(theme.accent, themeSpec, label = "glass-accent")
 val baseVeilTarget = when (tone) {
  GlassTone.HERO_CARD -> if (isLight) Color.White.copy(alpha = 0.36f) else Color(0xFF081022).copy(alpha = 0.24f)
  GlassTone.FLOATING_BAR -> when {
   isLight -> Color.White.copy(alpha = 0.68f)
   theme.amoled -> Color(0xFF080B13).copy(alpha = 0.72f)
   else -> Color(0xFF0E162B).copy(alpha = 0.60f)
  }
  GlassTone.PILL -> when {
   isLight -> Color.White.copy(alpha = 0.52f)
   theme.amoled -> Color(0xFF06080F).copy(alpha = 0.54f)
   else -> Color(0xFF0B1328).copy(alpha = 0.38f)
  }
  GlassTone.PANEL -> when {
   isLight -> Color.White.copy(alpha = 0.70f)
   theme.amoled -> Color(0xFF090C14).copy(alpha = 0.72f)
   else -> Color(0xFF0E162B).copy(alpha = 0.58f)
  }
  GlassTone.CHIP -> if (isLight) Color.White.copy(alpha = 0.56f) else Color.White.copy(alpha = 0.09f)
  GlassTone.INSET -> if (isLight) Color(0xFF1A2238).copy(alpha = 0.06f) else Color.White.copy(alpha = 0.07f)
  GlassTone.SHEET, GlassTone.DIALOG -> when {
   isLight -> Color(0xFFF6F8FD).copy(alpha = 0.90f)
   theme.amoled -> Color(0xFF0A0D16).copy(alpha = 0.93f)
   else -> Color(0xFF10182E).copy(alpha = 0.87f)
  }
 }
 val floatingSolidTarget = when {
  isLight -> Color(0xFFF3F6FD).copy(alpha = 0.86f)
  theme.amoled -> Color(0xFF080B13).copy(alpha = 0.88f)
  else -> Color(0xFF0E162B).copy(alpha = 0.82f)
 }
 val animatedVeil by animateColorAsState(baseVeilTarget, themeSpec, label = "glass-veil")
 val animatedFloatingSolidVeil by animateColorAsState(floatingSolidTarget, themeSpec, label = "glass-floating-solid-veil")

 return this
  .onGloballyPositioned { coords ->
   if (coords.isAttached) posHolder.value = coords.positionInRoot()
  }
  .drawBehind {
   if (size.minDimension <= 0f || chromeAlpha <= 0.002f) return@drawBehind
   val useLayer = chromeAlpha < 0.999f
   if (useLayer) {
    val pad = 16.dp.toPx()
    drawContext.canvas.saveLayer(
     Rect(-pad, -pad, size.width + pad, size.height + pad),
     Paint().apply { alpha = chromeAlpha.coerceIn(0f, 1f) }
    )
   }
   try {
   val outline = shape.createOutline(size, layoutDirection, this)
   val outlinePath = Path().apply { addOutline(outline) }

   // 1. Crisp zero-bleed exterior feathered drop shadow
   val shadowAlphaBase = when (tone) {
    GlassTone.HERO_CARD, GlassTone.FLOATING_BAR, GlassTone.PILL -> if (isLight) 0.06f else 0.20f
    GlassTone.SHEET, GlassTone.DIALOG -> if (isLight) 0.10f else 0.28f
    GlassTone.PANEL -> if (isLight) 0.05f else 0.16f
    GlassTone.CHIP, GlassTone.INSET -> if (isLight) 0.02f else 0.08f
   } * shadowScale
   if (shadowAlphaBase > 0.001f) {
    val maxSpreadPx = (if (tone == GlassTone.CHIP || tone == GlassTone.INSET) 3f else 5.5f).dp.toPx() * shadowScale
    val maxOffsetYPx = (if (tone == GlassTone.CHIP || tone == GlassTone.INSET) 1.2f else 2.5f).dp.toPx() * shadowScale
    clipPath(outlinePath, ClipOp.Difference) {
     val steps = 8
     for (i in 1..steps) {
      val frac = i / steps.toFloat()
      val spread = maxSpreadPx * frac
      val yOffset = maxOffsetYPx * frac
      val alpha = shadowAlphaBase * (1f - frac) * (1f - frac) * 0.26f
      translate(top = yOffset) {
       drawPath(
        path = outlinePath,
        color = Color.Black.copy(alpha = alpha),
        style = Stroke(width = spread * 2f, join = StrokeJoin.Round)
       )
      }
     }
    }
   }

   // 2. Clipped optical glass interior
   clipPath(outlinePath) {
    val hw = drawContext.canvas.nativeCanvas.isHardwareAccelerated
    val wInt = size.width.roundToInt()
    val hInt = size.height.roundToInt()
    val activeBackdrop = if (backdrop != null && hw && wInt > 0 && hInt > 0 &&
     backdrop.blurredLayer.size.width > 0 && backdrop.blurredLayer.size.height > 0
    ) backdrop else null
    if (activeBackdrop != null) {
     val dx = posHolder.value.x - activeBackdrop.originInRoot.x
     val dy = posHolder.value.y - activeBackdrop.originInRoot.y
     if (lensLayer != null && runtimeShader != null && Build.VERSION.SDK_INT >= 33) {
      val rPx = minOf(cornerHintPx, size.minDimension * 0.5f)
      applyRefractionEffect(lensLayer, runtimeShader, size.width, size.height, rPx, refractionStrengthPx)
      lensLayer.record(IntSize(wInt, hInt)) {
       translate(-dx, -dy) {
        drawLayer(activeBackdrop.blurredLayer)
       }
      }
      drawLayer(lensLayer)
     } else {
      translate(-dx, -dy) {
       drawLayer(activeBackdrop.blurredLayer)
      }
     }
    }

    // Translucent glass veil tailored for tone & backdrop luminance
    val veil = if (tone == GlassTone.FLOATING_BAR && activeBackdrop == null) {
     animatedFloatingSolidVeil
    } else {
     animatedVeil
    }
    drawRect(veil)

    if (tint != null) {
     drawRect(
      Brush.verticalGradient(
       listOf(
        tint.copy(alpha = (tint.alpha * 1.08f).coerceAtMost(1f)),
        tint.copy(alpha = (tint.alpha * 0.86f).coerceAtMost(1f))
       )
      )
     )
    }

    // Diagonal multi-stop luminous sheen
    val bodyGradient = if (isLight) {
     Brush.linearGradient(
      0.0f to Color.White.copy(alpha = 0.38f),
      0.45f to Color.White.copy(alpha = 0.08f),
      1.0f to animatedAccent.copy(alpha = 0.06f),
      start = Offset.Zero,
      end = Offset(size.width, size.height)
     )
    } else {
     Brush.linearGradient(
      0.0f to Color.White.copy(alpha = if (tone == GlassTone.HERO_CARD) 0.12f else 0.08f),
      0.45f to Color.White.copy(alpha = 0.02f),
      1.0f to animatedAccent.copy(alpha = 0.05f),
      start = Offset.Zero,
      end = Offset(size.width, size.height)
     )
    }
    drawRect(bodyGradient)

    // Soft top lip shimmer
    drawRect(
     brush = Brush.verticalGradient(
      0.0f to Color.White.copy(alpha = if (isLight) 0.28f else 0.11f),
      0.26f to Color.Transparent
     )
    )

    if (pressProgress > 0.001f) {
     drawRect(Color.White.copy(alpha = pressProgress * if (isLight) 0.18f else 0.11f))
    }

    if (tone != GlassTone.CHIP && tone != GlassTone.INSET) {
     drawPath(
      path = outlinePath,
      color = Color.White.copy(alpha = if (isLight) 0.40f else 0.09f),
      style = Stroke(width = 0.5.dp.toPx())
     )
    }
   }

   // 3. Outer directional specular rim
   val rimDx = size.width * shimmerShift
   val rimBrush = if (isLight) {
    Brush.linearGradient(
     0.0f to Color.White.copy(alpha = 0.96f),
     0.22f to Color.White.copy(alpha = 0.72f),
     0.50f to lerp(Color.White, animatedAccent, 0.25f).copy(alpha = 0.24f),
     0.78f to Color.White.copy(alpha = 0.46f),
     1.0f to Color.White.copy(alpha = 0.74f),
     start = Offset(rimDx, 0f),
     end = Offset(size.width + rimDx, size.height)
    )
   } else {
    val startAlpha = if (tone == GlassTone.HERO_CARD || tone == GlassTone.PILL) 0.60f else 0.50f
    Brush.linearGradient(
     0.0f to Color.White.copy(alpha = startAlpha),
     0.24f to Color.White.copy(alpha = 0.28f),
     0.50f to lerp(Color.White, animatedAccent, 0.35f).copy(alpha = 0.10f),
     0.78f to Color.White.copy(alpha = 0.16f),
     1.0f to Color.White.copy(alpha = 0.28f),
     start = Offset(rimDx, 0f),
     end = Offset(size.width + rimDx, size.height)
    )
   }
   drawPath(outlinePath, rimBrush, style = Stroke(width = borderPx))

   // Focused top-edge lip glint
   drawPath(
    path = outlinePath,
    brush = Brush.verticalGradient(
     0.0f to Color.White.copy(alpha = if (isLight) 0.90f else 0.36f),
     0.38f to Color.Transparent
    ),
    style = Stroke(width = borderPx * 0.95f)
   )

   if (borderHighlight != null) {
    drawPath(outlinePath, borderHighlight, style = Stroke(width = 1.6.dp.toPx()))
   }
   } finally {
    if (useLayer) drawContext.canvas.restore()
   }
  }
}

@Composable
fun LiquidGlassSurface(
 modifier: Modifier = Modifier,
 shape: Shape = RoundedCornerShape(GlassMetrics.PanelRadius),
 tone: GlassTone = GlassTone.PANEL,
 overLightBackdrop: Boolean? = null,
 tint: Color? = null,
 refract: Boolean = false,
 cornerRadiusHint: Dp = GlassMetrics.PanelRadius,
 borderHighlight: Color? = null,
 contentColor: Color = MaterialTheme.colorScheme.onSurface,
 chromeAlpha: Float = 1f,
 content: @Composable BoxScope.() -> Unit
) {
 CompositionLocalProvider(
  LocalContentColor provides contentColor,
  LocalGlassBackdrop provides null
 ) {
  Box(
   modifier = modifier
    .liquidGlass(
     shape = shape,
     tone = tone,
     overLightBackdrop = overLightBackdrop,
     tint = tint,
     refract = refract,
     cornerRadiusHint = cornerRadiusHint,
     borderHighlight = borderHighlight,
     chromeAlpha = chromeAlpha
    )
    .then(if (chromeAlpha > 0.02f) Modifier.clip(shape) else Modifier),
   content = content
  )
 }
}

@Composable
fun LiquidGlassIconButton(
 onClick: () -> Unit,
 modifier: Modifier = Modifier,
 overLightBackdrop: Boolean? = null,
 tone: GlassTone = GlassTone.PILL,
 contentColor: Color = MaterialTheme.colorScheme.onSurface,
 enabled: Boolean = true,
 content: @Composable () -> Unit
) {
 val interactions = remember { MutableInteractionSource() }
 val pressed by interactions.collectIsPressedAsState()
 val reduced = LocalReducedMotion.current
 val pressProgress by animateFloatAsState(
  if (pressed) 1f else 0f,
  motionSpec(reduced, 110),
  label = "glass-icon-press"
 )
 val enabledAlpha by animateFloatAsState(
  if (enabled) 1f else 0.42f,
  enterSpec(reduced, MotionTokens.FastMs),
  label = "glass-icon-enabled"
 )
 CompositionLocalProvider(LocalContentColor provides contentColor) {
  Box(
   modifier = modifier
    .size(GlassMetrics.IconButtonTouch)
    .glassPressScale(interactions)
    .alpha(enabledAlpha)
    .clip(CircleShape)
    .clickable(
     interactionSource = interactions,
     indication = null,
     enabled = enabled,
     role = Role.Button,
     onClick = onClick
    ),
   contentAlignment = Alignment.Center
  ) {
   Box(
    Modifier
     .size(GlassMetrics.IconButtonVisual)
     .liquidGlass(
      shape = CircleShape,
      tone = tone,
      overLightBackdrop = overLightBackdrop,
      refract = true,
      cornerRadiusHint = GlassMetrics.IconButtonVisual * 0.5f,
      pressProgress = pressProgress
     )
     .clip(CircleShape),
    contentAlignment = Alignment.Center
   ) {
    content()
   }
  }
 }
}

@Composable
fun LiquidGlassPill(
 modifier: Modifier = Modifier,
 overLightBackdrop: Boolean? = null,
 tone: GlassTone = GlassTone.PILL,
 tint: Color? = null,
 onClick: (() -> Unit)? = null,
 contentColor: Color = MaterialTheme.colorScheme.onSurface,
 contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
 content: @Composable RowScope.() -> Unit
) {
 val interactions = remember { MutableInteractionSource() }
 val pressed by interactions.collectIsPressedAsState()
 val pressProgress by animateFloatAsState(
  if (pressed && onClick != null) 1f else 0f,
  motionSpec(LocalReducedMotion.current, 110),
  label = "glass-pill-press"
 )
 CompositionLocalProvider(LocalContentColor provides contentColor) {
  Row(
   modifier = modifier
    .then(if (onClick != null) Modifier.glassPressScale(interactions) else Modifier)
    .liquidGlass(
     shape = CircleShape,
     tone = tone,
     overLightBackdrop = overLightBackdrop,
     tint = tint,
     refract = true,
     cornerRadiusHint = 26.dp,
     pressProgress = pressProgress
    )
    .clip(CircleShape)
    .then(
     if (onClick != null) {
      Modifier.clickable(
       interactionSource = interactions,
       indication = null,
       role = Role.Button,
       onClick = onClick
      )
     } else Modifier
    )
    .padding(contentPadding),
   horizontalArrangement = Arrangement.Center,
   verticalAlignment = Alignment.CenterVertically,
   content = content
  )
 }
}

@Composable
fun LiquidGlassButton(
 onClick: () -> Unit,
 modifier: Modifier = Modifier,
 containerTint: Color = MaterialTheme.colorScheme.primary,
 contentColor: Color = MaterialTheme.colorScheme.onPrimary,
 enabled: Boolean = true,
 shape: Shape = CircleShape,
 contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
 content: @Composable RowScope.() -> Unit
) {
 val interactions = remember { MutableInteractionSource() }
 val pressed by interactions.collectIsPressedAsState()
 val reduced = LocalReducedMotion.current
 val pressProgress by animateFloatAsState(
  if (pressed) 1f else 0f,
  motionSpec(reduced, 100),
  label = "glass-button-press"
 )
 val enabledAlpha by animateFloatAsState(
  if (enabled) 1f else 0.42f,
  enterSpec(reduced, MotionTokens.FastMs),
  label = "glass-button-enabled"
 )
 val tintSpec = enterSpec<Color>(reduced || LocalInspectionMode.current, MotionTokens.ThemeMs)
 val animContainerTint by animateColorAsState(containerTint, tintSpec, label = "glass-btn-tint")
 val animContentColor by animateColorAsState(contentColor, tintSpec, label = "glass-btn-ink")
 val topTint = lerp(animContainerTint, Color.White, 0.16f).copy(alpha = 0.88f)
 val bottomTint = animContainerTint.copy(alpha = 0.78f)
 val rimColor = lerp(animContainerTint, Color.White, 0.72f)

 val buttonTextStyle = MaterialTheme.typography.labelLarge.copy(
  fontSize = GlassMetrics.ButtonFontSize,
  lineHeight = 18.sp,
  fontWeight = FontWeight.SemiBold
 )

 CompositionLocalProvider(LocalContentColor provides animContentColor) {
  ProvideTextStyle(buttonTextStyle) {
   Row(
    modifier = modifier
     .heightIn(min = GlassMetrics.ButtonHeight)
     .glassPressScale(interactions)
     .alpha(enabledAlpha)
     .drawBehind {
      if (size.minDimension <= 0f) return@drawBehind
      val outline = shape.createOutline(size, layoutDirection, this)
      val path = Path().apply { addOutline(outline) }
      clipPath(path, ClipOp.Difference) {
       val steps = 6
       val maxSpreadPx = 5.dp.toPx()
       val maxOffsetYPx = 2.dp.toPx()
       for (i in 1..steps) {
        val frac = i / steps.toFloat()
        val spread = maxSpreadPx * frac
        val alpha = (1f - frac) * (1f - frac) * 0.10f
        translate(top = maxOffsetYPx * frac) {
         drawPath(path, animContainerTint.copy(alpha = alpha), style = Stroke(width = spread * 2f, join = StrokeJoin.Round))
        }
       }
      }
      clipPath(path) {
       drawRect(Brush.verticalGradient(listOf(topTint, bottomTint)))
       drawRect(
        Brush.verticalGradient(
         0.0f to Color.White.copy(alpha = 0.36f),
         0.48f to Color.White.copy(alpha = 0.04f),
         1.0f to Color.Transparent
        )
       )
       if (pressProgress > 0.001f) {
        drawRect(Color.White.copy(alpha = pressProgress * 0.16f))
       }
      }
      drawPath(
       path = path,
       brush = Brush.linearGradient(
        0.0f to Color.White.copy(alpha = 0.72f),
        0.5f to rimColor.copy(alpha = 0.32f),
        1.0f to Color.White.copy(alpha = 0.50f),
        start = Offset.Zero,
        end = Offset(size.width, size.height)
       ),
       style = Stroke(width = GlassMetrics.BorderWidth.toPx())
      )
     }
     .clip(shape)
     .clickable(
      interactionSource = interactions,
      indication = null,
      enabled = enabled,
      role = Role.Button,
      onClick = onClick
     )
     .padding(contentPadding),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically,
    content = content
   )
  }
 }
}

@Composable
fun LiquidGlassOutlinedButton(
 onClick: () -> Unit,
 modifier: Modifier = Modifier,
 overLightBackdrop: Boolean? = null,
 contentColor: Color = MaterialTheme.colorScheme.onSurface,
 enabled: Boolean = true,
 shape: Shape = CircleShape,
 contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
 content: @Composable RowScope.() -> Unit
) {
 val interactions = remember { MutableInteractionSource() }
 val pressed by interactions.collectIsPressedAsState()
 val reduced = LocalReducedMotion.current
 val pressProgress by animateFloatAsState(
  if (pressed) 1f else 0f,
  motionSpec(reduced, 100),
  label = "glass-outlined-press"
 )
 val enabledAlpha by animateFloatAsState(
  if (enabled) 1f else 0.42f,
  enterSpec(reduced, MotionTokens.FastMs),
  label = "glass-outlined-enabled"
 )
 val buttonTextStyle = MaterialTheme.typography.labelLarge.copy(
  fontSize = GlassMetrics.ButtonFontSize,
  lineHeight = 18.sp,
  fontWeight = FontWeight.SemiBold
 )
 CompositionLocalProvider(LocalContentColor provides contentColor) {
  ProvideTextStyle(buttonTextStyle) {
   Row(
    modifier = modifier
     .heightIn(min = GlassMetrics.ButtonHeight)
     .glassPressScale(interactions)
     .alpha(enabledAlpha)
     .liquidGlass(
      shape = shape,
      tone = GlassTone.PILL,
      overLightBackdrop = overLightBackdrop,
      refract = true,
      cornerRadiusHint = 26.dp,
      pressProgress = pressProgress
     )
     .clip(shape)
     .clickable(
      interactionSource = interactions,
      indication = null,
      enabled = enabled,
      role = Role.Button,
      onClick = onClick
     )
     .padding(contentPadding),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically,
    content = content
   )
  }
 }
}

@Composable
fun LiquidGlassTonalButton(
 onClick: () -> Unit,
 modifier: Modifier = Modifier,
 enabled: Boolean = true,
 shape: Shape = CircleShape,
 contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
 content: @Composable RowScope.() -> Unit
) {
 val theme = LocalLiquidGlassTheme.current
 val reduced = LocalReducedMotion.current
 val interactions = remember { MutableInteractionSource() }
 val pressed by interactions.collectIsPressedAsState()
 val pressProgress by animateFloatAsState(
  if (pressed) 1f else 0f,
  motionSpec(reduced, 100),
  label = "glass-tonal-press"
 )
 val enabledAlpha by animateFloatAsState(
  if (enabled) 1f else 0.42f,
  enterSpec(reduced, MotionTokens.FastMs),
  label = "glass-tonal-enabled"
 )
 val accent = MaterialTheme.colorScheme.primary
 val tintSpec = enterSpec<Color>(reduced || LocalInspectionMode.current, MotionTokens.ThemeMs)
 val tintColor by animateColorAsState(accent.copy(alpha = if (theme.dark) 0.26f else 0.20f), tintSpec, label = "glass-tonal-tint")
 val textColor by animateColorAsState(if (theme.dark) lerp(accent, Color.White, 0.65f) else MaterialTheme.colorScheme.primary, tintSpec, label = "glass-tonal-ink")
 val buttonTextStyle = MaterialTheme.typography.labelLarge.copy(
  fontSize = GlassMetrics.ButtonFontSize,
  lineHeight = 18.sp,
  fontWeight = FontWeight.SemiBold
 )

 CompositionLocalProvider(LocalContentColor provides textColor) {
  ProvideTextStyle(buttonTextStyle) {
   Row(
    modifier = modifier
     .heightIn(min = GlassMetrics.ButtonHeight)
     .glassPressScale(interactions)
     .alpha(enabledAlpha)
     .liquidGlass(
      shape = shape,
      tone = GlassTone.PILL,
      tint = tintColor,
      refract = false,
      cornerRadiusHint = 26.dp,
      borderHighlight = accent.copy(alpha = 0.35f),
      pressProgress = pressProgress
     )
     .clip(shape)
     .clickable(
      interactionSource = interactions,
      indication = null,
      enabled = enabled,
      role = Role.Button,
      onClick = onClick
     )
     .padding(contentPadding),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically,
    content = content
   )
  }
 }
}

@Composable
fun LiquidGlassFloatingHeader(
 title: Int,
 onBack: () -> Unit,
 modifier: Modifier = Modifier,
 trailing: (@Composable () -> Unit)? = null
) {
 val titleStyle = MaterialTheme.typography.titleMedium.copy(
  fontSize = GlassMetrics.HeaderTitleSize,
  lineHeight = 20.sp,
  fontWeight = FontWeight.SemiBold
 )
 Row(
  modifier = modifier
   .widthIn(max = 800.dp)
   .fillMaxWidth()
   .statusBarsPadding()
   .padding(horizontal = 14.dp, vertical = 8.dp),
  verticalAlignment = Alignment.CenterVertically,
  horizontalArrangement = Arrangement.spacedBy(8.dp)
 ) {
  LiquidGlassIconButton(onClick = onBack, tone = GlassTone.FLOATING_BAR) {
   AppIcon(
    Icons.AutoMirrored.Rounded.ArrowBack,
    R.string.back,
    tint = MaterialTheme.colorScheme.onSurface,
    modifier = Modifier.size(GlassMetrics.IconGlyphSize)
   )
  }
  Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
   LiquidGlassPill(
    modifier = Modifier.heightIn(min = GlassMetrics.HeaderPillHeight),
    tone = GlassTone.FLOATING_BAR,
    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp)
   ) {
    AnimatedValueText(
     stringResource(title),
     style = titleStyle,
     maxLines = 1,
     overflow = TextOverflow.Ellipsis,
     label = "glass-header-title"
    )
   }
  }
  if (trailing != null) {
   trailing()
  } else {
   Spacer(Modifier.size(GlassMetrics.IconButtonTouch))
  }
 }
}

@Composable
fun LiquidGlassSnackbarHost(hostState: SnackbarHostState, modifier: Modifier = Modifier) {
 val instant = LocalReducedMotion.current || LocalInspectionMode.current
 val slidePx = with(LocalDensity.current) { 14.dp.toPx() }
 SnackbarHost(hostState = hostState, modifier = modifier) { data ->
  val offsetProgress = remember(data) { Animatable(if (instant) 1f else 0f) }
  LaunchedEffect(data, instant) {
   if (instant) offsetProgress.snapTo(1f)
   else offsetProgress.animateTo(1f, enterSpec(false, MotionTokens.StandardMs))
  }
  LiquidGlassSurface(
   modifier = Modifier
    .padding(horizontal = 16.dp, vertical = 8.dp)
    .widthIn(max = 520.dp)
    .graphicsLayer {
     val p = offsetProgress.value
     alpha = p
     translationY = (1f - p) * slidePx
    },
   shape = RoundedCornerShape(24.dp),
   tone = GlassTone.FLOATING_BAR,
   refract = true,
   cornerRadiusHint = 24.dp
  ) {
   Row(
    Modifier.padding(start = 18.dp, end = if (data.visuals.actionLabel != null) 8.dp else 18.dp, top = 10.dp, bottom = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp)
   ) {
    Text(
     data.visuals.message,
     Modifier.weight(1f, fill = false),
     style = MaterialTheme.typography.bodyMedium,
     color = MaterialTheme.colorScheme.onSurface
    )
    data.visuals.actionLabel?.let { label ->
     TextButton(onClick = { data.performAction() }) {
      Text(label, fontWeight = FontWeight.SemiBold)
     }
    }
   }
  }
 }
}

@Composable
fun AppSwitch(
 checked: Boolean,
 onCheckedChange: ((Boolean) -> Unit)?,
 modifier: Modifier = Modifier
) {
 if (!LocalLiquidGlass.current) {
  Switch(checked = checked, onCheckedChange = onCheckedChange, modifier = modifier)
  return
 }
 val theme = LocalLiquidGlassTheme.current
 val reduced = LocalReducedMotion.current
 val interactions = remember { MutableInteractionSource() }
 val pressed by interactions.collectIsPressedAsState()
 val animSpec = motionSpec<Float>(reduced, 180)
 val colorSpec = motionSpec<Color>(reduced, 180)
 val dpSpring = softSpring(reduced, Dp.VisibilityThreshold)

 val accent = MaterialTheme.colorScheme.primary
 val trackFill by animateColorAsState(
  when {
   checked -> accent.copy(alpha = if (theme.dark) 0.85f else 0.90f)
   theme.dark -> Color.White.copy(alpha = 0.14f)
   else -> Color(0xFF1A2238).copy(alpha = 0.14f)
  },
  animationSpec = colorSpec,
  label = "glass-switch-track"
 )
 val rimColor by animateColorAsState(
  when {
   checked -> Color.White.copy(alpha = 0.45f)
   theme.dark -> Color.White.copy(alpha = 0.24f)
   else -> Color.White.copy(alpha = 0.72f)
  },
  animationSpec = colorSpec,
  label = "glass-switch-rim"
 )
 val thumbWidth by animateDpAsState(
  if (pressed && !reduced && onCheckedChange != null) 27.dp else 24.dp,
  animationSpec = dpSpring,
  label = "glass-switch-thumb-w"
 )
 val thumbOffset by animateDpAsState(
  if (checked) (44.dp - thumbWidth) else 0.dp,
  animationSpec = dpSpring,
  label = "glass-switch-offset"
 )
 val thumbGlow by animateFloatAsState(if (checked) 1f else 0f, animationSpec = animSpec, label = "glass-switch-glow")

 val pillContent: @Composable () -> Unit = {
  Box(
   Modifier
    .size(width = 50.dp, height = 30.dp)
    .drawBehind {
     val radius = size.height * 0.5f
     drawRoundRect(trackFill, cornerRadius = CornerRadius(radius, radius))
     if (thumbGlow > 0.01f) {
      drawRoundRect(
       Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f * thumbGlow), Color.Transparent)),
       cornerRadius = CornerRadius(radius, radius)
      )
     }
     drawRoundRect(rimColor, cornerRadius = CornerRadius(radius, radius), style = Stroke(width = 0.9.dp.toPx()))
    }
    .padding(3.dp),
   contentAlignment = Alignment.CenterStart
  ) {
   Box(
    Modifier
     .offset(x = thumbOffset)
     .size(width = thumbWidth, height = 24.dp)
     .drawBehind {
      val radius = size.height * 0.5f
      drawRoundRect(Color.Black.copy(alpha = if (theme.dark) 0.24f else 0.12f), topLeft = Offset(0f, 1.2.dp.toPx()), cornerRadius = CornerRadius(radius, radius))
      drawRoundRect(Color.White, cornerRadius = CornerRadius(radius, radius))
      drawRoundRect(
       Brush.verticalGradient(listOf(Color.White, Color(0xFFEBF0FA))),
       cornerRadius = CornerRadius(radius, radius)
      )
     }
   )
  }
 }

 if (onCheckedChange != null) {
  Box(
   modifier = modifier
    .sizeIn(minWidth = 50.dp, minHeight = 48.dp)
    .clip(CircleShape)
    .toggleable(
     value = checked,
     interactionSource = interactions,
     indication = null,
     role = Role.Switch,
     onValueChange = onCheckedChange
    ),
   contentAlignment = Alignment.Center
  ) {
   pillContent()
  }
 } else {
  Box(modifier = modifier, contentAlignment = Alignment.Center) {
   pillContent()
  }
 }
}

@Composable
fun AppSegmentedRow(
 labels: List<Int>,
 selectedIndex: Int,
 onSelect: (Int) -> Unit,
 modifier: Modifier = Modifier,
 showCheckIcon: Boolean = false
) {
 if (!LocalLiquidGlass.current) {
  SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
   labels.forEachIndexed { index, labelRes ->
    SegmentedButton(
     selected = selectedIndex == index,
     onClick = { onSelect(index) },
     shape = SegmentedButtonDefaults.itemShape(index = index, count = labels.size),
     icon = if (showCheckIcon) {
      { SegmentedButtonDefaults.Icon(selectedIndex == index) }
     } else {
      {}
     }
    ) {
     Text(stringResource(labelRes), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
   }
  }
  return
 }

 val theme = LocalLiquidGlassTheme.current
 val reduced = LocalReducedMotion.current
 val density = LocalDensity.current
 var rowHeightPx by remember { mutableIntStateOf(0) }
 val safeIndex = selectedIndex.coerceIn(0, (labels.size - 1).coerceAtLeast(0))

 BoxWithConstraints(
  modifier
   .fillMaxWidth()
   .liquidGlass(shape = CircleShape, tone = GlassTone.INSET, cornerRadiusHint = 22.dp, shadowScale = 0f)
   .padding(3.dp)
 ) {
  val slotWidth = if (labels.isEmpty()) 0.dp else maxWidth / labels.size
  val thumbOffset by animateDpAsState(slotWidth * safeIndex, softSpring(reduced, Dp.VisibilityThreshold), label = "glass-seg-offset")
  val thumbHeight = with(density) { rowHeightPx.toDp() }.coerceAtLeast(GlassMetrics.SegmentedThumbHeight)
  val thumbTint by animateColorAsState(
   if (theme.dark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.85f),
   enterSpec(reduced || LocalInspectionMode.current, MotionTokens.ThemeMs),
   label = "glass-seg-thumb-tint"
  )

  if (labels.isNotEmpty()) {
   Box(
    Modifier
     .offset(x = thumbOffset)
     .width(slotWidth)
     .height(thumbHeight)
     .align(Alignment.CenterStart)
     .liquidGlass(
      shape = CircleShape,
      tone = GlassTone.PILL,
      tint = thumbTint,
      refract = false,
      cornerRadiusHint = 18.dp,
      shadowScale = 0.35f
     )
   )
  }

  Row(
   Modifier
    .fillMaxWidth()
    .selectableGroup()
    .onSizeChanged { rowHeightPx = it.height },
   verticalAlignment = Alignment.CenterVertically
  ) {
   labels.forEachIndexed { index, labelRes ->
    val selected = index == safeIndex
    val textColor by animateColorAsState(
     if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
     motionSpec(reduced, 180),
     label = "glass-seg-text"
    )
    Row(
     Modifier
      .weight(1f)
      .heightIn(min = GlassMetrics.SegmentedThumbHeight)
      .clip(CircleShape)
      .selectable(selected = selected, role = Role.RadioButton, onClick = { onSelect(index) })
      .padding(horizontal = 4.dp, vertical = 6.dp),
     horizontalArrangement = Arrangement.Center,
     verticalAlignment = Alignment.CenterVertically
    ) {
     AnimatedVisibility(
      visible = showCheckIcon && selected,
      enter = chipIconEnter(reduced),
      exit = chipIconExit(reduced)
     ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
       Icon(Icons.Rounded.Check, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
       Spacer(Modifier.width(4.dp))
      }
     }
     Text(
      stringResource(labelRes),
      style = MaterialTheme.typography.labelMedium.copy(
       fontSize = GlassMetrics.SegmentedFontSize,
       lineHeight = 16.sp,
       fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
      ),
      color = textColor,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
     )
    }
   }
  }
 }
}

@Composable
fun AppFilterChip(
 selected: Boolean,
 onClick: () -> Unit,
 label: @Composable () -> Unit,
 modifier: Modifier = Modifier
) {
 if (!LocalLiquidGlass.current) {
  val interactions = remember { MutableInteractionSource() }
  FilterChip(
   selected = selected,
   onClick = onClick,
   label = label,
   interactionSource = interactions,
   modifier = modifier.pressScale(interactions)
  )
  return
 }
 val theme = LocalLiquidGlassTheme.current
 val reduced = LocalReducedMotion.current
 val isInspection = LocalInspectionMode.current
 val accent = MaterialTheme.colorScheme.primary
 val interactions = remember { MutableInteractionSource() }
 val pressed by interactions.collectIsPressedAsState()
 val pressProgress by animateFloatAsState(if (pressed) 1f else 0f, motionSpec(reduced, 100), label = "glass-chip-press")
 val tint by animateColorAsState(
  if (selected) accent.copy(alpha = if (theme.dark) 0.28f else 0.20f) else Color.Transparent,
  motionSpec(reduced, 180),
  label = "glass-chip-tint"
 )
 val rim by animateColorAsState(
  if (selected) accent.copy(alpha = if (theme.dark) 0.75f else 0.65f) else Color.Transparent,
  motionSpec(reduced, 180),
  label = "glass-chip-rim"
 )
 val contentColor by animateColorAsState(
  if (selected) {
   if (theme.dark) lerp(accent, Color.White, 0.72f) else MaterialTheme.colorScheme.onSurface
  } else {
   MaterialTheme.colorScheme.onSurfaceVariant
  },
  motionSpec(reduced, 180),
  label = "glass-chip-ink"
 )

 CompositionLocalProvider(LocalContentColor provides contentColor) {
  ProvideTextStyle(
   MaterialTheme.typography.labelMedium.copy(
    fontSize = GlassMetrics.ChipFontSize,
    lineHeight = 16.sp,
    fontWeight = FontWeight.Medium
   )
  ) {
   Row(
    modifier = modifier
     .heightIn(min = GlassMetrics.ChipHeight)
     .then(if (reduced || isInspection) Modifier else Modifier.animateContentSize(enterSpec(false, MotionTokens.FastMs)))
     .glassPressScale(interactions)
     .liquidGlass(
      shape = CircleShape,
      tone = GlassTone.CHIP,
      tint = tint.takeIf { it.alpha > 0.001f },
      refract = false,
      cornerRadiusHint = 18.dp,
      borderHighlight = rim.takeIf { it.alpha > 0.001f },
      pressProgress = pressProgress,
      shadowScale = 0f
     )
     .clip(CircleShape)
     .selectable(
      selected = selected,
      interactionSource = interactions,
      indication = null,
      role = Role.Checkbox,
      onClick = onClick
     )
     .padding(horizontal = 14.dp, vertical = 6.dp),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalAlignment = Alignment.CenterVertically
   ) {
    AnimatedVisibility(
     visible = selected,
     enter = chipIconEnter(reduced),
     exit = chipIconExit(reduced)
    ) {
     Icon(Icons.Rounded.Check, null, Modifier.size(15.dp), tint = if (theme.dark) lerp(accent, Color.White, 0.65f) else accent)
    }
    label()
   }
  }
 }
}

@Composable
fun AppDivider(modifier: Modifier = Modifier) {
 if (!LocalLiquidGlass.current) {
  HorizontalDivider(modifier, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
  return
 }
 val theme = LocalLiquidGlassTheme.current
 val reduced = LocalReducedMotion.current || LocalInspectionMode.current
 val centerColor by animateColorAsState(
  if (theme.dark) Color.White.copy(alpha = 0.14f) else Color(0xFF1B2338).copy(alpha = 0.10f),
  enterSpec(reduced, MotionTokens.ThemeMs),
  label = "glass-divider"
 )
 Box(
  modifier
   .fillMaxWidth()
   .height(0.75.dp)
   .background(Brush.horizontalGradient(listOf(Color.Transparent, centerColor, centerColor, Color.Transparent)))
 )
}

@Composable
fun AppModalBottomSheet(
 onDismissRequest: () -> Unit,
 sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
 sheetGesturesEnabled: Boolean = true,
 properties: ModalBottomSheetProperties = ModalBottomSheetProperties(),
 content: @Composable ColumnScope.() -> Unit
) {
 if (!LocalLiquidGlass.current) {
  ModalBottomSheet(
   onDismissRequest = onDismissRequest,
   sheetState = sheetState,
   sheetGesturesEnabled = sheetGesturesEnabled,
   properties = properties,
   containerColor = MaterialTheme.colorScheme.background,
   content = content
  )
  return
 }
 val theme = LocalLiquidGlassTheme.current
 val sheetShape = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp)
 ModalBottomSheet(
  onDismissRequest = onDismissRequest,
  sheetState = sheetState,
  sheetGesturesEnabled = sheetGesturesEnabled,
  properties = properties,
  shape = sheetShape,
  containerColor = Color.Transparent,
  scrimColor = Color.Black.copy(alpha = if (theme.dark) 0.50f else 0.24f),
  contentWindowInsets = { WindowInsets(0) },
  dragHandle = null
 ) {
  Column(
   Modifier
    .fillMaxWidth()
    .liquidGlass(shape = sheetShape, tone = GlassTone.SHEET, cornerRadiusHint = 34.dp)
    .clip(sheetShape)
    .navigationBarsPadding()
  ) {
   Box(
    Modifier
     .fillMaxWidth()
     .padding(top = 12.dp, bottom = 10.dp),
    contentAlignment = Alignment.Center
   ) {
    Box(
     Modifier
      .size(width = 40.dp, height = 4.5.dp)
      .clip(CircleShape)
      .background(if (theme.dark) Color.White.copy(alpha = 0.28f) else Color(0xFF1D2436).copy(alpha = 0.22f))
    )
   }
   CompositionLocalProvider(LocalGlassBackdrop provides null) {
    content()
   }
  }
 }
}

@Composable
fun AppDialogSurface(
 modifier: Modifier = Modifier,
 shape: Shape = RoundedCornerShape(28.dp),
 content: @Composable () -> Unit
) {
 AnimatedDialogEntry {
  if (!LocalLiquidGlass.current) {
   Surface(modifier = modifier, shape = shape, color = MaterialTheme.colorScheme.surface, content = content)
  } else {
   LiquidGlassSurface(
    modifier = modifier,
    shape = RoundedCornerShape(30.dp),
    tone = GlassTone.DIALOG,
    cornerRadiusHint = 30.dp
   ) {
    content()
   }
  }
 }
}

@Composable
fun AppAlertDialog(
 onDismissRequest: () -> Unit,
 title: @Composable () -> Unit,
 text: (@Composable () -> Unit)? = null,
 confirmButton: @Composable () -> Unit,
 dismissButton: (@Composable () -> Unit)? = null
) {
 if (!LocalLiquidGlass.current) {
  AlertDialog(
   onDismissRequest = onDismissRequest,
   modifier = Modifier.dialogEntryMotion(),
   title = title,
   text = text,
   confirmButton = confirmButton,
   dismissButton = dismissButton
  )
  return
 }
 Dialog(onDismissRequest = onDismissRequest) {
  AppDialogSurface(Modifier.widthIn(max = 360.dp).fillMaxWidth()) {
   Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
    ProvideTextStyle(MaterialTheme.typography.headlineSmall) {
     title()
    }
    text?.let { body ->
     CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
      ProvideTextStyle(MaterialTheme.typography.bodyMedium) {
       body()
      }
     }
    }
    Row(
     Modifier.fillMaxWidth().padding(top = 4.dp),
     horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
     verticalAlignment = Alignment.CenterVertically
    ) {
     dismissButton?.invoke()
     confirmButton()
    }
   }
  }
 }
}

@Composable
fun Modifier.liquidBarSheen(shape: Shape): Modifier {
 if (!LocalLiquidGlass.current) return this
 return this.drawWithContent {
  drawContent()
  if (size.minDimension <= 0f) return@drawWithContent
  val outline = shape.createOutline(size, layoutDirection, this)
  val path = Path().apply { addOutline(outline) }
  clipPath(path) {
   drawRect(
    Brush.verticalGradient(
     0.0f to Color.White.copy(alpha = 0.26f),
     0.42f to Color.White.copy(alpha = 0.06f),
     1.0f to Color.Transparent
    )
   )
  }
  drawPath(
   path = path,
   brush = Brush.verticalGradient(0.0f to Color.White.copy(alpha = 0.40f), 0.50f to Color.Transparent),
   style = Stroke(width = 0.6.dp.toPx())
  )
 }
}

internal fun glassMenuColor(theme: LiquidGlassThemeState): Color = when {
 !theme.dark -> Color(0xFFF6F8FD)
 theme.amoled -> Color(0xFF0E121E)
 else -> Color(0xFF141D36)
}

internal fun glassRimSubtle(theme: LiquidGlassThemeState): Color =
 if (theme.dark) Color.White.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.85f)

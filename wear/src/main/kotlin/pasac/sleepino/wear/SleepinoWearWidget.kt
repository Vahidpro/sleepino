@file:Suppress("RestrictedApiAndroidX")

package pasac.sleepino.wear

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.remote.creation.compose.action.rememberPendingIntentAction
import androidx.compose.remote.creation.compose.layout.RemoteAlignment
import androidx.compose.remote.creation.compose.layout.RemoteArrangement
import androidx.compose.remote.creation.compose.layout.RemoteBox
import androidx.compose.remote.creation.compose.layout.RemoteCanvas
import androidx.compose.remote.creation.compose.layout.RemoteColumn
import androidx.compose.remote.creation.compose.layout.RemoteComposable
import androidx.compose.remote.creation.compose.layout.RemoteDrawScope
import androidx.compose.remote.creation.compose.layout.RemoteOffset
import androidx.compose.remote.creation.compose.layout.RemoteRow
import androidx.compose.remote.creation.compose.layout.RemoteSize
import androidx.compose.remote.creation.compose.layout.RemoteText
import androidx.compose.remote.creation.compose.modifier.RemoteModifier
import androidx.compose.remote.creation.compose.modifier.background
import androidx.compose.remote.creation.compose.modifier.clickable
import androidx.compose.remote.creation.compose.modifier.clip
import androidx.compose.remote.creation.compose.modifier.fillMaxSize
import androidx.compose.remote.creation.compose.modifier.padding
import androidx.compose.remote.creation.compose.modifier.size
import androidx.compose.remote.creation.compose.shapes.RemoteRoundedCornerShape
import androidx.compose.remote.creation.compose.state.RemoteColor
import androidx.compose.remote.creation.compose.state.RemoteFloat
import androidx.compose.remote.creation.compose.state.RemotePaint
import androidx.compose.remote.creation.compose.state.RemotePaintingStyle
import androidx.compose.remote.creation.compose.state.RemoteStrokeCap
import androidx.compose.remote.creation.compose.state.asRemoteTextUnit
import androidx.compose.remote.creation.compose.state.rc
import androidx.compose.remote.creation.compose.state.rdp
import androidx.compose.remote.creation.compose.state.rf
import androidx.compose.remote.creation.compose.state.rs
import androidx.compose.remote.creation.compose.text.RemoteFontWeight
import androidx.compose.remote.creation.compose.text.RemoteTextAlign
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.wear.AssociateWithGlanceWearWidget
import androidx.glance.wear.GlanceWearWidget
import androidx.glance.wear.GlanceWearWidgetService
import androidx.glance.wear.WearWidgetBrush
import androidx.glance.wear.WearWidgetData
import androidx.glance.wear.WearWidgetDocument
import androidx.glance.wear.core.ActiveWearWidgetHandle
import androidx.glance.wear.core.ContainerInfo
import androidx.glance.wear.core.WearWidgetEvent
import androidx.glance.wear.core.WearWidgetParams
import androidx.glance.wear.core.WearWidgetVisibleEvent
import androidx.glance.wear.verticalGradient
import java.io.IOException
import java.time.Clock
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import pasac.sleepino.core.BedtimeDisplay
import pasac.sleepino.core.BedtimeStage
import pasac.sleepino.core.Configuration
import pasac.sleepino.core.Preferences
import pasac.sleepino.core.SkyPhase
import pasac.sleepino.core.WatchPlan
import pasac.sleepino.core.bedtimeDisplay
import pasac.sleepino.sky.SkyPalette
import pasac.sleepino.sky.skyPalette

@AssociateWithGlanceWearWidget(SleepinoWearWidget::class)
class SleepinoWearWidgetService : GlanceWearWidgetService() {
    override val widget: GlanceWearWidget = SleepinoWearWidget()
}

class SleepinoWearWidget : GlanceWearWidget() {
    private val clock = Clock.systemUTC()

    override suspend fun provideWidgetData(
        context: Context,
        params: WearWidgetParams
    ): WearWidgetData {
        val repository = WatchRepository.get(context)
        val plan = repository.plan.first()
        val now = clock.instant()
        val resources = watchResources(context, plan)
        val display = if (plan != null) {
            plan.display(now, plan.holidayProvider())
        } else {
            val fallbackConfig = Configuration(prefs = Preferences(zoneId = ZoneId.systemDefault().id, baseSleep = false))
            bedtimeDisplay(fallbackConfig, now, null, false, null, null)
        }
        val palette = skyPalette(display.phase)
        val accent = phaseAccent(display.phase, palette.actionColor)
        val progress = bedtimeProgress(display, plan)
        val isRtl = watchLocale(resources, plan).language == "fa"
        val isSmall = params.containerType == ContainerInfo.CONTAINER_TYPE_SMALL

        val headline = when {
            plan == null -> resources.getString(R.string.connect_phone)
            display.stage == BedtimeStage.UNCONFIGURED -> resources.getString(R.string.no_plan)
            display.stage == BedtimeStage.RESTING -> resources.getString(R.string.resting)
            else -> formatDuration(display.minutes, resources, plan)
        }
        val caption = when {
            plan == null || display.stage == BedtimeStage.UNCONFIGURED -> null
            else -> display.caption(resources, plan)
        }
        val bedtimeClock = if (plan != null) display.bedtimeClock(resources, plan) else null
        val model = WidgetUiModel(
            phase = display.phase,
            palette = palette,
            accent = accent,
            progress = progress,
            showProgress = plan != null && display.stage != BedtimeStage.UNCONFIGURED,
            headline = headline,
            caption = caption,
            bedtimeClock = bedtimeClock,
            isRtl = isRtl
        )

        return WearWidgetDocument(
            background = WearWidgetBrush.verticalGradient(
                listOf(palette.top.rc, palette.mid.rc, palette.bottom.rc)
            )
        ) {
            SleepinoWidgetContent(model = model, isSmall = isSmall, params = params)
        }
    }

    override suspend fun onAdded(context: Context, widgetHandle: ActiveWearWidgetHandle) {
        runCatching {
            withTimeoutOrNull(4_000) { WatchRepository.get(context).refresh() }
            triggerUpdate(context, widgetHandle.instanceId)
        }
    }

    override suspend fun onEvents(context: Context, events: List<WearWidgetEvent>) {
        val visible = events.filterIsInstance<WearWidgetVisibleEvent>()
        if (visible.isEmpty()) return
        try {
            withTimeoutOrNull(5_000) { WatchRepository.get(context).refresh() }
        } catch (_: IOException) {
            // Keep rendering from the cached watch plan.
        }
        runCatching { triggerUpdateAll(context) }
    }
}

private data class WidgetUiModel(
    val phase: SkyPhase,
    val palette: SkyPalette,
    val accent: Color,
    val progress: Float,
    val showProgress: Boolean,
    val headline: String,
    val caption: String?,
    val bedtimeClock: String?,
    val isRtl: Boolean
)

@RemoteComposable
@Composable
private fun SleepinoWidgetContent(
    model: WidgetUiModel,
    isSmall: Boolean,
    params: WearWidgetParams
) {
    val openApp = rememberPendingIntentAction { ctx ->
        PendingIntent.getActivity(
            ctx,
            101,
            Intent(ctx, WatchActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
    if (isSmall) {
        HalfTileContent(model = model, params = params, onClick = openApp)
    } else {
        FullTileContent(model = model, params = params, onClick = openApp)
    }
}

@RemoteComposable
@Composable
private fun HalfTileContent(
    model: WidgetUiModel,
    params: WearWidgetParams,
    onClick: androidx.compose.remote.creation.compose.action.RemoteAction
) {
    val hPad = params.horizontalPaddingDp.coerceAtLeast(10f).dp.rdp
    val vPad = params.verticalPaddingDp.coerceAtLeast(6f).dp.rdp
    val headlineSize = when {
        model.headline.length <= 8 -> 20.sp
        model.headline.length <= 13 -> 16.sp
        else -> 14.sp
    }.asRemoteTextUnit()

    RemoteBox(
        modifier = RemoteModifier
            .fillMaxSize()
            .clickable(onClick)
            .padding(horizontal = hPad, vertical = vPad),
        contentAlignment = RemoteAlignment.Center
    ) {
        RemoteRow(
            modifier = RemoteModifier.fillMaxSize(),
            horizontalArrangement = RemoteArrangement.spacedBy(10.dp.rdp, RemoteAlignment.CenterHorizontally),
            verticalAlignment = RemoteAlignment.CenterVertically
        ) {
            // Compact circular progress ring gauge + celestial icon
            RemoteCanvas(
                modifier = RemoteModifier.size(48.dp.rdp)
            ) {
                drawHalfTileGauge(
                    phase = model.phase,
                    progress = if (model.showProgress) model.progress else 0.25f,
                    accent = model.accent.rc,
                    track = model.palette.ink.copy(alpha = 0.16f).rc,
                    ink = model.palette.ink.rc
                )
            }

            // Right/End column: phone-style duration + concise status + clock-only pill
            RemoteColumn(
                horizontalAlignment = if (model.isRtl) RemoteAlignment.End else RemoteAlignment.Start,
                verticalArrangement = RemoteArrangement.spacedBy(2.dp.rdp, RemoteAlignment.CenterVertically)
            ) {
                RemoteText(
                    text = model.headline.rs,
                    color = model.palette.ink.rc,
                    fontSize = headlineSize,
                    fontWeight = RemoteFontWeight.Bold,
                    textAlign = if (model.isRtl) RemoteTextAlign.Right else RemoteTextAlign.Left,
                    maxLines = 2
                )
                val captionLine = buildString {
                    if (model.caption != null) append(model.caption)
                    if (model.bedtimeClock != null) {
                        if (isNotEmpty()) append(" · ")
                        append(model.bedtimeClock)
                    }
                }
                if (captionLine.isNotEmpty()) {
                    RemoteText(
                        text = captionLine.rs,
                        color = model.palette.muted.rc,
                        fontSize = 11.sp.asRemoteTextUnit(),
                        fontWeight = RemoteFontWeight.Medium,
                        textAlign = if (model.isRtl) RemoteTextAlign.Right else RemoteTextAlign.Left,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@RemoteComposable
@Composable
private fun FullTileContent(
    model: WidgetUiModel,
    params: WearWidgetParams,
    onClick: androidx.compose.remote.creation.compose.action.RemoteAction
) {
    val headlineSize = when {
        model.headline.length <= 8 -> 28.sp
        model.headline.length <= 13 -> 23.sp
        else -> 18.sp
    }.asRemoteTextUnit()

    RemoteBox(
        modifier = RemoteModifier
            .fillMaxSize()
            .clickable(onClick),
        contentAlignment = RemoteAlignment.Center
    ) {
        // Full-bleed outer radial gauge + celestial illustration
        RemoteCanvas(modifier = RemoteModifier.fillMaxSize()) {
            drawFullTileGaugeAndSky(
                phase = model.phase,
                progress = model.progress,
                showProgress = model.showProgress,
                accent = model.accent.rc,
                track = model.palette.ink.copy(alpha = 0.14f).rc,
                ink = model.palette.ink.rc
            )
        }

        RemoteColumn(
            modifier = RemoteModifier
                .fillMaxSize()
                .padding(
                    horizontal = params.horizontalPaddingDp.coerceAtLeast(18f).dp.rdp,
                    vertical = params.verticalPaddingDp.coerceAtLeast(16f).dp.rdp
                ),
            horizontalAlignment = RemoteAlignment.CenterHorizontally,
            verticalArrangement = RemoteArrangement.spacedBy(4.dp.rdp, RemoteAlignment.CenterVertically)
        ) {
            RemoteBox(modifier = RemoteModifier.size(1.dp.rdp, 26.dp.rdp))

            RemoteText(
                text = model.headline.rs,
                color = model.palette.ink.rc,
                fontSize = headlineSize,
                fontWeight = RemoteFontWeight.Bold,
                textAlign = RemoteTextAlign.Center,
                maxLines = 2
            )

            if (model.caption != null) {
                RemoteText(
                    text = model.caption.rs,
                    color = model.palette.muted.rc,
                    fontSize = 12.sp.asRemoteTextUnit(),
                    fontWeight = RemoteFontWeight.Medium,
                    textAlign = RemoteTextAlign.Center,
                    maxLines = 1
                )
            }

            if (model.bedtimeClock != null) {
                RemoteBox(
                    modifier = RemoteModifier
                        .padding(top = 6.dp.rdp)
                        .clip(RemoteRoundedCornerShape(12.dp.rdp))
                        .background(model.palette.ink.copy(alpha = 0.15f).rc)
                        .padding(horizontal = 10.dp.rdp, vertical = 3.dp.rdp),
                    contentAlignment = RemoteAlignment.Center
                ) {
                    RemoteText(
                        text = model.bedtimeClock.rs,
                        color = model.palette.ink.rc,
                        fontSize = 12.sp.asRemoteTextUnit(),
                        fontWeight = RemoteFontWeight.SemiBold,
                        textAlign = RemoteTextAlign.Center,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

private fun RemoteDrawScope.drawHalfTileGauge(
    phase: SkyPhase,
    progress: Float,
    accent: RemoteColor,
    track: RemoteColor,
    ink: RemoteColor
) {
    val strokeW = width * 0.11f.rf
    val inset = strokeW * 0.7f.rf
    val arcSpan = width - inset * 2f.rf
    val topLeft = RemoteOffset(inset, inset)
    val arcSize = RemoteSize(arcSpan, arcSpan)

    val trackPaint = RemotePaint {
        color = track
        style = RemotePaintingStyle.Stroke
        strokeWidth = strokeW
        strokeCap = RemoteStrokeCap.Round
    }
    drawArc(
        paint = trackPaint,
        startAngle = (-90f).rf,
        sweepAngle = 360f.rf,
        useCenter = false,
        topLeft = topLeft,
        size = arcSize
    )

    val progressPaint = RemotePaint {
        color = accent
        style = RemotePaintingStyle.Stroke
        strokeWidth = strokeW
        strokeCap = RemoteStrokeCap.Round
    }
    drawArc(
        paint = progressPaint,
        startAngle = (-90f).rf,
        sweepAngle = (360f * progress.coerceIn(0.06f, 1f)).rf,
        useCenter = false,
        topLeft = topLeft,
        size = arcSize
    )

    drawCelestialGlyph(
        phase = phase,
        centerX = width * 0.5f.rf,
        centerY = height * 0.5f.rf,
        radius = width * 0.21f.rf,
        accent = accent,
        ink = ink
    )
}

private fun RemoteDrawScope.drawFullTileGaugeAndSky(
    phase: SkyPhase,
    progress: Float,
    showProgress: Boolean,
    accent: RemoteColor,
    track: RemoteColor,
    ink: RemoteColor
) {
    if (showProgress) {
        val strokeW = width * 0.026f.rf
        val inset = width * 0.035f.rf
        val arcW = width - inset * 2f.rf
        val arcH = height - inset * 2f.rf
        val topLeft = RemoteOffset(inset, inset)
        val arcSize = RemoteSize(arcW, arcH)

        val trackPaint = RemotePaint {
            color = track
            style = RemotePaintingStyle.Stroke
            strokeWidth = strokeW
            strokeCap = RemoteStrokeCap.Round
        }
        drawArc(
            paint = trackPaint,
            startAngle = 140f.rf,
            sweepAngle = 260f.rf,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize
        )

        val progressPaint = RemotePaint {
            color = accent
            style = RemotePaintingStyle.Stroke
            strokeWidth = strokeW
            strokeCap = RemoteStrokeCap.Round
        }
        drawArc(
            paint = progressPaint,
            startAngle = 140f.rf,
            sweepAngle = (260f * progress.coerceIn(0.05f, 1f)).rf,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize
        )
    }

    drawCelestialGlyph(
        phase = phase,
        centerX = width * 0.5f.rf,
        centerY = height * 0.22f.rf,
        radius = width * 0.065f.rf,
        accent = accent,
        ink = ink
    )
}

private fun RemoteDrawScope.drawCelestialGlyph(
    phase: SkyPhase,
    centerX: RemoteFloat,
    centerY: RemoteFloat,
    radius: RemoteFloat,
    accent: RemoteColor,
    ink: RemoteColor
) {
    val isSun = phase in setOf(
        SkyPhase.DAWN,
        SkyPhase.MORNING,
        SkyPhase.DAY,
        SkyPhase.GOLDEN_HOUR,
        SkyPhase.TWILIGHT
    )
    if (isSun) {
        val glowPaint = RemotePaint {
            color = Color(0x55FFD88F).rc
            style = RemotePaintingStyle.Fill
        }
        drawCircle(paint = glowPaint, radius = radius * 1.45f.rf, center = RemoteOffset(centerX, centerY))
        val sunPaint = RemotePaint {
            color = Color(0xFFFFD875).rc
            style = RemotePaintingStyle.Fill
        }
        drawCircle(paint = sunPaint, radius = radius, center = RemoteOffset(centerX, centerY))
    } else {
        val haloPaint = RemotePaint {
            color = Color(0x38C5B8FF).rc
            style = RemotePaintingStyle.Fill
        }
        drawCircle(paint = haloPaint, radius = radius * 1.45f.rf, center = RemoteOffset(centerX, centerY))
        val moonPaint = RemotePaint {
            color = accent
            style = RemotePaintingStyle.Fill
        }
        drawCircle(paint = moonPaint, radius = radius, center = RemoteOffset(centerX, centerY))
        // Subtle cutout orb to form a crisp crescent moon
        val cutoutColor = when (phase) {
            SkyPhase.OVERDUE -> Color(0xFF0A0E1E)
            SkyPhase.WIND_DOWN -> Color(0xFF21214F)
            SkyPhase.RESTING -> Color(0xFF0B142B)
            else -> Color(0xFF101E3F)
        }
        val cutPaint = RemotePaint {
            color = cutoutColor.rc
            style = RemotePaintingStyle.Fill
        }
        drawCircle(
            paint = cutPaint,
            radius = radius * 0.82f.rf,
            center = RemoteOffset(centerX + radius * 0.42f.rf, centerY - radius * 0.28f.rf)
        )
        // Companion star dot
        val starPaint = RemotePaint {
            color = ink
            style = RemotePaintingStyle.Fill
        }
        drawCircle(
            paint = starPaint,
            radius = radius * 0.16f.rf,
            center = RemoteOffset(centerX + radius * 1.05f.rf, centerY - radius * 0.65f.rf)
        )
    }
}

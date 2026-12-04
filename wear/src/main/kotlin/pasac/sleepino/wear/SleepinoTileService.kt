package pasac.sleepino.wear

import android.animation.ValueAnimator
import android.content.res.Resources
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.concurrent.futures.CallbackToFutureAdapter
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.LinearGradient
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DeviceParametersBuilders.DeviceParameters
import androidx.wear.protolayout.DimensionBuilders.degrees
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.DimensionBuilders.wrap
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.LayoutElementBuilders.Layout
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.TriggerBuilders
import androidx.wear.protolayout.TypeBuilders
import androidx.wear.protolayout.expression.ProtoLayoutExperimental
import androidx.wear.tiles.EventBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import java.io.IOException
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import pasac.sleepino.core.BedtimeDisplay
import pasac.sleepino.core.BedtimeStage
import pasac.sleepino.core.SkyPhase
import pasac.sleepino.core.WatchPlan
import pasac.sleepino.core.watchTileTimeline
import pasac.sleepino.sky.skyPalette

class SleepinoTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val repository by lazy { WatchRepository.get(this) }
    private val clock = Clock.systemUTC()

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> = future {
        val now = clock.instant()
        val plan = repository.plan.first()
        val resources = watchResources(this, plan)
        val device = requestParams.deviceConfiguration
        val supportsMotion = device.supports(200) && plan?.config?.prefs?.reduceMotion != true && ValueAnimator.areAnimatorsEnabled()
        val slices = buildTileFrames(plan, now, ZoneId.systemDefault())
        val timeline = TimelineBuilders.Timeline.Builder()
        val fallback = layout(slices.first().display, resources, plan, device, supportsMotion)
        timeline.addTimelineEntry(TimelineBuilders.TimelineEntry.Builder().setLayout(fallback).build())
        for (frame in slices) {
            timeline.addTimelineEntry(
                TimelineBuilders.TimelineEntry.Builder()
                    .setValidity(
                        TimelineBuilders.TimeInterval.Builder()
                            .setStartMillis(frame.start.toEpochMilli())
                            .setEndMillis(frame.end.toEpochMilli())
                            .build()
                    )
                    .setLayout(layout(frame.display, resources, plan, device, supportsMotion))
                    .build()
            )
        }
        TileBuilders.Tile.Builder()
            .setResourcesVersion(resourcesVersion)
            .setFreshnessIntervalMillis(30 * 60_000L)
            .setTileTimeline(timeline.build())
            .build()
    }

    @androidx.annotation.OptIn(markerClass = [ProtoLayoutExperimental::class])
    override fun onTileResourcesRequest(requestParams: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> = future {
        val bundle = ResourceBuilders.Resources.Builder().setVersion(requestParams.version)
        for (phase in SkyPhase.entries) {
            val scene = phase.scene()
            val fallback = ResourceBuilders.AndroidImageResourceByResId.Builder().setResourceId(scene.image).build()
            bundle.addIdToImageMapping(
                phase.name,
                ResourceBuilders.ImageResource.Builder().setAndroidResourceByResId(fallback).build()
            )
            val animated = ResourceBuilders.AndroidAnimatedImageResourceByResId.Builder()
                .setResourceId(scene.motion)
                .setAnimatedImageFormat(ResourceBuilders.ANIMATED_IMAGE_FORMAT_AVD)
                .setStartTrigger(TriggerBuilders.createOnVisibleTrigger())
                .build()
            bundle.addIdToImageMapping(
                "${phase.name}_motion",
                ResourceBuilders.ImageResource.Builder().setAndroidAnimatedResourceByResId(animated).build()
            )
        }
        bundle.addIdToImageMapping(
            ICON_BEDTIME,
            ResourceBuilders.ImageResource.Builder()
                .setAndroidResourceByResId(
                    ResourceBuilders.AndroidImageResourceByResId.Builder().setResourceId(R.drawable.ic_bedtime).build()
                ).build()
        )
        bundle.build()
    }

    @Deprecated("Wear OS sends interaction batches on newer devices")
    override fun onTileEnterEvent(requestParams: EventBuilders.TileEnterEvent) {
        scope.launch { refreshPlan() }
    }

    override fun onRecentInteractionEventsAsync(events: List<EventBuilders.TileInteractionEvent>): ListenableFuture<Void> {
        val entered = events.any { it.eventType == EventBuilders.TileInteractionEvent.ENTER }
        return future {
            if (entered) refreshPlan()
            null
        }
    }

    private suspend fun refreshPlan() {
        try {
            withTimeoutOrNull(8_000) { repository.refresh() }
        } catch (_: IOException) {
            // Stored tile data remains available.
        }
    }

    private fun layout(
        display: BedtimeDisplay,
        resources: Resources,
        plan: WatchPlan?,
        device: DeviceParameters,
        motion: Boolean
    ): Layout {
        val phase = display.phase
        val palette = skyPalette(phase)
        val width = device.screenWidthDp.takeIf { it > 0 } ?: 192
        val height = device.screenHeightDp.takeIf { it > 0 } ?: 192
        val fontScale = device.fontScale.coerceAtLeast(1f)
        val largeType = height >= 192 && fontScale <= 1.15f
        val compact = fontScale > 1.2f || height < 185
        val ink = palette.ink.toArgb()
        val muted = palette.muted.toArgb()
        val accent = phaseAccent(phase, palette.actionColor).toArgb()
        val track = palette.ink.copy(alpha = 0.14f).toArgb()
        val pillBg = palette.ink.copy(alpha = 0.14f).toArgb()
        val progress = bedtimeProgress(display, plan)
        val bedtimeClock = display.bedtimeClock(resources, plan)

        val content = LayoutElementBuilders.Column.Builder()
            .setWidth(dp(width * 0.78f))
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)

        content.addContent(
            LayoutElementBuilders.Image.Builder()
                .setWidth(dp(if (compact) 62f else 82f))
                .setHeight(dp(if (compact) 32f else 42f))
                .setResourceId(if (motion) "${phase.name}_motion" else phase.name)
                .build()
        )
        content.addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(4f)).build())

        when {
            plan == null -> {
                content.addContent(tileText(resources.getString(R.string.connect_phone), ink, 16f, bold = true, maxLines = 2))
            }
            display.stage == BedtimeStage.UNCONFIGURED -> {
                content.addContent(tileText(resources.getString(R.string.no_plan), ink, 15f, bold = true, maxLines = 2))
            }
            display.stage == BedtimeStage.RESTING -> {
                content.addContent(tileText(resources.getString(R.string.resting), ink, if (largeType) 24f else 20f, bold = true))
                content.addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(2f)).build())
                content.addContent(tileText(display.caption(resources, plan), muted, 12f, maxLines = 2))
            }
            else -> {
                val duration = formatDuration(display.minutes, resources, plan)
                val size = when {
                    duration.length <= 8 && largeType -> 29f
                    duration.length <= 12 && largeType -> 24f
                    duration.length <= 12 -> 21f
                    else -> 18f
                }
                content.addContent(tileText(duration, ink, size, bold = true, maxLines = 2))
                content.addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(2f)).build())
                content.addContent(tileText(display.caption(resources, plan), muted, 12f, maxLines = 2))
            }
        }

        if (plan != null && bedtimeClock != null) {
            content.addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(8f)).build())
            val pillRow = LayoutElementBuilders.Row.Builder()
                .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
                .addContent(
                    LayoutElementBuilders.Image.Builder()
                        .setWidth(dp(12f))
                        .setHeight(dp(12f))
                        .setResourceId(ICON_BEDTIME)
                        .setColorFilter(
                            LayoutElementBuilders.ColorFilter.Builder().setTint(argb(muted)).build()
                        )
                        .build()
                )
                .addContent(LayoutElementBuilders.Spacer.Builder().setWidth(dp(4f)).build())
                .addContent(tileText(bedtimeClock, ink, 12f, bold = true, maxLines = 1))
                .build()
            val pill = LayoutElementBuilders.Box.Builder()
                .setWidth(wrap())
                .setHeight(wrap())
                .setModifiers(
                    ModifiersBuilders.Modifiers.Builder()
                        .setPadding(
                            ModifiersBuilders.Padding.Builder()
                                .setStart(dp(10f)).setEnd(dp(10f))
                                .setTop(dp(3f)).setBottom(dp(3f))
                                .build()
                        )
                        .setBackground(
                            ModifiersBuilders.Background.Builder()
                                .setColor(argb(pillBg))
                                .setCorner(ModifiersBuilders.Corner.Builder().setRadius(dp(12f)).build())
                                .build()
                        )
                        .build()
                )
                .addContent(pillRow)
                .build()
            content.addContent(pill)
        }

        val background = ModifiersBuilders.Background.Builder().setColor(argb(palette.mid.toArgb()))
        if (device.supports(500)) {
            background.setBrush(
                LinearGradient.Builder(
                    argb(palette.top.toArgb()),
                    argb(palette.mid.toArgb()),
                    argb(palette.bottom.toArgb())
                ).setEndX(dp(0f)).setEndY(dp(height.toFloat())).build()
            )
        }
        val activity = ActionBuilders.AndroidActivity.Builder()
            .setPackageName(packageName)
            .setClassName(WatchActivity::class.java.name)
            .build()
        val click = ModifiersBuilders.Clickable.Builder()
            .setId("open_sleepino")
            .setOnClick(ActionBuilders.LaunchAction.Builder().setAndroidActivity(activity).build())
            .build()

        val rootBuilder = LayoutElementBuilders.Box.Builder()
            .setWidth(expand())
            .setHeight(expand())
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setBackground(background.build())
                    .setClickable(click)
                    .build()
            )

        if (plan != null && display.stage != BedtimeStage.UNCONFIGURED) {
            val gaugePadding = ModifiersBuilders.Modifiers.Builder()
                .setPadding(ModifiersBuilders.Padding.Builder().setAll(dp(5f)).build())
                .build()
            val totalSweep = 260f
            val anchorStart = -130f
            rootBuilder.addContent(
                LayoutElementBuilders.Arc.Builder()
                    .setAnchorAngle(degrees(anchorStart))
                    .setAnchorType(LayoutElementBuilders.ARC_ANCHOR_START)
                    .setModifiers(gaugePadding)
                    .addContent(
                        LayoutElementBuilders.ArcLine.Builder()
                            .setLength(degrees(totalSweep))
                            .setThickness(dp(5f))
                            .setColor(argb(track))
                            .setStrokeCap(LayoutElementBuilders.StrokeCapProp.Builder().setValue(LayoutElementBuilders.STROKE_CAP_ROUND).build())
                            .build()
                    )
                    .build()
            )
            rootBuilder.addContent(
                LayoutElementBuilders.Arc.Builder()
                    .setAnchorAngle(degrees(anchorStart))
                    .setAnchorType(LayoutElementBuilders.ARC_ANCHOR_START)
                    .setModifiers(gaugePadding)
                    .addContent(
                        LayoutElementBuilders.ArcLine.Builder()
                            .setLength(degrees((totalSweep * progress).coerceIn(8f, totalSweep)))
                            .setThickness(dp(5f))
                            .setColor(argb(accent))
                            .setStrokeCap(LayoutElementBuilders.StrokeCapProp.Builder().setValue(LayoutElementBuilders.STROKE_CAP_ROUND).build())
                            .build()
                    )
                    .build()
            )
        }

        rootBuilder.addContent(content.build())
        return Layout.Builder().setRoot(rootBuilder.build()).build()
    }

    private fun <T> future(block: suspend () -> T?): ListenableFuture<T> = CallbackToFutureAdapter.getFuture { completer ->
        val job = scope.launch {
            try {
                completer.set(block())
            } catch (cancelled: CancellationException) {
                completer.setCancelled()
                throw cancelled
            } catch (failure: Exception) {
                completer.setException(failure)
            }
        }
        completer.addCancellationListener({ job.cancel() }, Runnable::run)
        "Sleepino Tile"
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val resourcesVersion = "sky-v2"
        const val ICON_BEDTIME = "ic_bedtime"
    }
}

private data class TileFrame(val start: Instant, val end: Instant, val display: BedtimeDisplay)

private fun buildTileFrames(plan: WatchPlan?, now: Instant, zone: ZoneId): List<TileFrame> {
    val base = watchTileTimeline(plan, now, zone)
    if (plan == null) return base.map { TileFrame(it.start, it.end, it.display) }
    val holidays = plan.holidayProvider()
    val minuteWindowEnd = now.plus(Duration.ofMinutes(45))
    val coarseWindowEnd = now.plus(Duration.ofHours(4))
    val points = sortedSetOf<Instant>()
    base.forEach { points.add(it.start); points.add(it.end) }
    val alignedMinute = Instant.ofEpochSecond(((now.epochSecond / 60L) + 1L) * 60L)
    var cursor = alignedMinute
    while (cursor < minuteWindowEnd) {
        points.add(cursor)
        cursor = cursor.plusSeconds(60)
    }
    var coarse = minuteWindowEnd
    while (coarse < coarseWindowEnd) {
        points.add(coarse)
        coarse = coarse.plusSeconds(5 * 60L)
    }
    val ordered = points.toList()
    val frames = ArrayList<TileFrame>(ordered.size)
    for (i in 0 until ordered.lastIndex) {
        val start = ordered[i]
        val end = ordered[i + 1]
        if (!end.isAfter(start)) continue
        frames.add(TileFrame(start, end, plan.display(start, holidays)))
    }
    return frames
}

internal fun phaseAccent(phase: SkyPhase, fallback: Color): Color = when (phase) {
    SkyPhase.OVERDUE -> Color(0xFFF0C27B)
    SkyPhase.WIND_DOWN -> Color(0xFFC5B8FF)
    SkyPhase.RESTING -> Color(0xFF8BBCEB)
    SkyPhase.DAWN, SkyPhase.TWILIGHT -> Color(0xFFFFC5A1)
    else -> fallback
}

private fun DeviceParameters.supports(minor: Int): Boolean =
    rendererSchemaVersion.major > 1 || (rendererSchemaVersion.major == 1 && rendererSchemaVersion.minor >= minor)

private fun tileText(
    value: String,
    color: Int,
    size: Float,
    bold: Boolean = false,
    maxLines: Int = 1
): LayoutElementBuilders.Text {
    val text = TypeBuilders.StringProp.Builder(value)
    return LayoutElementBuilders.Text.Builder()
        .setMaxLines(maxLines)
        .setMultilineAlignment(LayoutElementBuilders.TEXT_ALIGN_CENTER)
        .setOverflow(LayoutElementBuilders.TEXT_OVERFLOW_ELLIPSIZE)
        .setFontStyle(
            LayoutElementBuilders.FontStyle.Builder()
                .setSize(sp(size))
                .setColor(argb(color))
                .setWeight(if (bold) LayoutElementBuilders.FONT_WEIGHT_BOLD else LayoutElementBuilders.FONT_WEIGHT_NORMAL)
                .build()
        )
        .setText(text.build())
        .build()
}

private data class Scene(val image: Int, val motion: Int)

private fun SkyPhase.scene(): Scene = when (this) {
    SkyPhase.DAWN -> Scene(R.drawable.scene_dawn, R.drawable.motion_dawn)
    SkyPhase.MORNING -> Scene(R.drawable.scene_morning, R.drawable.motion_morning)
    SkyPhase.DAY -> Scene(R.drawable.scene_day, R.drawable.motion_day)
    SkyPhase.GOLDEN_HOUR -> Scene(R.drawable.scene_golden_hour, R.drawable.motion_golden_hour)
    SkyPhase.TWILIGHT -> Scene(R.drawable.scene_twilight, R.drawable.motion_twilight)
    SkyPhase.NIGHT -> Scene(R.drawable.scene_night, R.drawable.motion_night)
    SkyPhase.WIND_DOWN -> Scene(R.drawable.scene_wind_down, R.drawable.motion_wind_down)
    SkyPhase.OVERDUE -> Scene(R.drawable.scene_overdue, R.drawable.motion_overdue)
    SkyPhase.RESTING -> Scene(R.drawable.scene_resting, R.drawable.motion_resting)
}

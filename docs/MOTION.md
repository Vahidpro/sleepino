# Motion and Transitions Guide

Sleepino treats motion as quiet structural feedback: every navigation change, phase progression, theme or accent switch, inline expansion, list filter, chart update, and button tap animates cleanly in both Classic and Liquid Glass modes while snapping immediately when **Reduce motion** is enabled.

---

## Design Principles

1. **Calm & Purposeful**: Transitions glide with asymmetric decelerate-on-enter / accelerate-on-exit curves rather than noisy bounces (only Liquid Glass release springs slightly on thumb/segment physics).
2. **Spatial & Directional Continuity**: Navigation transitions (`NavHost`), week range pagination (`ReportWeekControls`), inline day banners, and the Jalali month calendar (`JalaliDatePickerDialog`) move along the reading axis and automatically mirror in Persian RTL via `slideDirectionSign(forward, isRtl)`.
3. **Steady Ambient Loops**: In `SkyIllustration`, continuous atmospheric animations (`floatY`, `pulse`, `starPhase`, `rayRotation`, `meteorPhase`, `cloudDrift1`, `cloudDrift2`, `sleepCycle`, `breath`) are hoisted outside `Crossfade(phase)` so phase changes dissolve smoothly without restarting ongoing motion.
4. **Outgoing Semantics & Input Safety**: Every `AnimatedContent` and `Crossfade` clears accessibility semantics on the departing branch with `Modifier.hideOutgoingContent(...)` (or `Modifier.clearAndSetSemantics {}` on Wear OS) and sets `enabled = isActive` on outgoing hero buttons so overlapping transitions never accept stale clicks or confuse TalkBack/UI tests.
5. **Exit Content Retention**: Nullable conditional sections (inspected adherence day, selected budget day, Iran holiday coverage, manual-entry conflict notice, watch pairing code/status) cache their last non-null value so `AnimatedVisibility` exits smoothly with intact content instead of collapsing an empty box.
6. **Compose Preview Frame-0 Safety**: One-shot entrance animations (`AnimatedDialogEntry`, `dialogEntryMotion`, `LiquidGlassSnackbarHost`, `Onboarding`, Settings live Liquid Glass toggle) check `LocalReducedMotion.current || LocalInspectionMode.current` so frame 0 renders at full opacity and scale in Android Studio / sidecar `@Preview` renders.
7. **Uniform Swatch Geometry**: In Settings `ThemePresets`, both selected and unselected color swatches stay at a uniform `32.dp` circle (`GlassMetrics.SwatchSize`); selection animates border width/tint and the inner checkmark fade+scale, while press feedback only compresses momentarily.
8. **Zero Overhead Under Reduce Motion**: When `prefs.reduceMotion` is enabled or system animations are disabled (`!ValueAnimator.areAnimatorsEnabled()`), `LocalReducedMotion` becomes `true`, causing motion specs to return `snap()`, enter/exit helpers to return `EnterTransition.None` / `ExitTransition.None`, and pager/theme/sky transitions to settle instantaneously.

---

## Duration & Easing Tokens (`ui/Motion.kt`)

Defined in `pasac.sleepino.ui.MotionTokens`:

| Token | Value | Purpose |
| :--- | :--- | :--- |
| `PressDownMs` | `85 ms` | Tactile press compression (`pressScale`, `glassPressScale`, `tactilePress`) |
| `PressReleaseMs` | `155 ms` | Press release recovery (`pressScale`, `tactilePress`) |
| `FastMs` | `150 ms` | Small indicator toggles, disabled alpha, chip tint/border, checkmark reveals |
| `StandardMs` | `220 ms` | Default enters, panel expansion (`Panel`), dialog entry, value swaps, segment/switch travel |
| `HeroSwapMs` | `240 ms` | Dashboard hero mode switch (`UNCONFIGURED` / `COUNTDOWN` / `CONFIRMED`); stays well under the `640 ms` UI test window |
| `ExitMs` | `170 ms` | Accelerating exits for collapsing panels, departing routes, and swapped content |
| `NavMs` | `280 ms` | Screen-level `NavHost` forward/back shared-axis-X transitions |
| `ThemeMs` | `340 ms` | Material `ColorScheme`, `Scaffold` background, `AmbientGlassBackdrop`, and frosted glass veil morphs |
| `ChartMs` | `320 ms` | Weekly stacked budget bar weights and daily vertical free-time bars |
| `SkyMs` | `560 ms` | Celestial `SkyIllustration` phase crossfade and `skyPalette` color transitions |
| `EmphasisEasing` | `CubicBezierEasing(0.2f, 0f, 0f, 1f)` | Fast-out decelerating curve for incoming surfaces and text |
| `ExitEasing` | `CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)` | Crisp accelerating curve for exiting surfaces |
| `StandardEasing` | `FastOutSlowInEasing` | Balanced curve for color specs, press release, and existing `motionSpec` callers |

---

## Motion Primitives (`ui/Motion.kt` & `ui/Design.kt`)

### Specs & Helpers

| Symbol | Location | Behavior |
| :--- | :--- | :--- |
| `enterSpec(reduced, durationMillis)` | `ui/Motion.kt` | `snap()` if reduced; `tween(durationMillis, easing = MotionTokens.EmphasisEasing)` otherwise |
| `exitSpec(reduced, durationMillis)` | `ui/Motion.kt` | `snap()` if reduced; `tween(durationMillis, easing = MotionTokens.ExitEasing)` otherwise |
| `softSpring(reduced, visibilityThreshold)` | `ui/Motion.kt` | `snap()` if reduced; `spring(dampingRatio = 0.82f, stiffness = 460f)` for Liquid Glass switch thumb & segmented thumb |
| `motionSpec(reduced, durationMillis)` | `ui/Design.kt` | `snap()` if reduced; `tween(durationMillis, easing = MotionTokens.StandardEasing)` otherwise |
| `slideDirectionSign(forward, isRtl)` | `ui/Motion.kt` | Mirrors horizontal slide direction automatically (`+1` / `-1`) for LTR vs RTL |
| `animateColorSchemeAsState(target, reduced)` | `ui/Motion.kt` | Smoothly interpolates Material 3 color scheme tokens across dark/light/AMOLED/dynamic/accent changes in `SleepTheme` |

### Enter, Exit & Content Transforms

| Primitive | Effect | Typical Use |
| :--- | :--- | :--- |
| `sectionEnter` / `sectionExit` | `expandVertically` + `fadeIn` / `shrinkVertically` + `fadeOut` | Conditional banners, warnings, custom reminder builder, expanded schedule editors, Dashboard wind-down row & badge bar |
| `pillEnter` / `pillExit` | `fadeIn` + `scaleIn(0.88f)` + `expandHorizontally` (and inverse) | Conditional Wake `TimeButton`, `upcoming_week` pill, preset label pill, sound reset button |
| `chipIconEnter` / `chipIconExit` | `fadeIn` + `scaleIn(0.55f)` + `expandHorizontally` (and inverse) | Checkmarks in `AppFilterChip`, `AppSegmentedRow`, and `TimezonePickerSheet` |
| `badgeEnter` / `badgeExit` | `fadeIn` + `scaleIn(0.90f)` (and inverse) | Individual Dashboard bottom pills, search field clear buttons |
| `swapTransform` | Fade + subtle scale (`0.96f`) with `SizeTransform(clip = false)` | Hero modes, dial ↔ keyboard picker, empty ↔ populated log, app picker loading/empty/list, Wear stages |
| `subtleFadeTransform` | Fade in/out with `SizeTransform(clip = false)` | Header date string updates |
| `directionalSlideTransform` | RTL-aware horizontal slide + fade | Weekly date range (`ReportWeekControls`), inspected day banners, Jalali calendar month header & grid |
| `verticalTickerTransform` | Sign-aware vertical drift (`±slideFraction`) + fade | Bedtime countdown minutes, adherence `%`, weekly free time hero, duration steppers |
| `navEnter` / `navExit` | Shared-axis-X fade + slide (plus subtle `0.985f -> 1f` scale on pop-enter) | `NavHost` transitions between `welcome`, `dashboard`, and `settings` |

### Composables & Modifiers

- **`AnimatedValueText`**: Wraps `AnimatedContent` with a `4.dp` upward settle + fade and automatically applies `hideOutgoingContent(...)` so changed labels/values cross-settle without duplicate accessibility nodes.
- **`AnimatedDialogEntry` / `Modifier.dialogEntryMotion()`**: One-shot `alpha`, `scale (0.92f -> 1f)`, and `12.dp -> 0.dp` vertical lift on `AppDialogSurface` and Classic `AlertDialog`.
- **`Modifier.pressScale`**, **`Modifier.glassPressScale`**, **`Modifier.tactilePress`**: Consistent press compression across Classic Material buttons, Liquid Glass pills/buttons, and clickable list/card rows.
- **`Modifier.hideOutgoingContent(outgoing)`** (`ui/Dashboard.kt`): Marks outgoing `AnimatedContent`/`Crossfade` children invisible to accessibility & Compose UI tests via `clearAndSetSemantics { hideFromAccessibility() }`.

---

## Screen & Component Transition Inventory

### App Shell & Theme ([`MainActivity.kt`](../app/src/main/kotlin/pasac/sleepino/MainActivity.kt), [`Design.kt`](../app/src/main/kotlin/pasac/sleepino/ui/Design.kt))

- **Theme & accent live morphing**: `SleepTheme` wraps dynamic/preset/dark/light/AMOLED `ColorScheme` changes in `animateColorSchemeAsState`.
- **Adaptive Panel sizing**: `Panel` applies `animateContentSize` on its inner column in both Classic and Liquid Glass modes.
- **Bootstrap transition**: `MainActivity` crossfades smoothly from the initial loading spinner (`s == null`) into `NavHost` while keeping `NavHost` unmounted until state is ready.
- **`NavHost` shared-axis-X navigation**: Forward pushes and back pops slide symmetrically along the layout direction (`isRtl`).
- **`HomePages` pager**: Horizontal swaps use `spring(dampingRatio = 0.86f, stiffness = 380f)` and apply a subtle `1.0f -> 0.97f` depth scale + `1.0f -> 0.86f` alpha fade on partially dragged pages (disabled under Reduce Motion).
- **`Scaffold` background**: Animates smoothly when toggling between solid theme background and transparent Liquid Glass backdrop.

### Liquid Glass Controls & Backdrop ([`LiquidGlass.kt`](../app/src/main/kotlin/pasac/sleepino/ui/LiquidGlass.kt))

- **`AmbientGlassBackdrop`**: Smoothly animates vertical aurora base colors and all four radial blooms across Light / Dark / AMOLED and accent swatch picks.
- **`Modifier.liquidGlass`**: Smoothly interpolates frosted glass veils, accent highlights, and specular rim colors on theme transitions.
- **Tinted buttons (`LiquidGlassButton`, `LiquidGlassTonalButton`, `LiquidGlassOutlinedButton`, `LiquidGlassIconButton`)**: Smoothly animate tint/ink colors and enabled/disabled alpha transitions.
- **`LiquidGlassFloatingHeader`**: Animates header title updates with `AnimatedValueText` (and animates live header entry when flipping `LiquidGlass` on inside Settings).
- **`LiquidGlassSnackbarHost`**: Glides notifications upward (`14.dp -> 0.dp` + fade) per `SnackbarData`.
- **`AppSwitch` & `AppSegmentedRow`**: Thumb offsets/widths run on `softSpring`, plus `chipIconEnter`/`chipIconExit` checkmarks in segmented rows.
- **`AppFilterChip`**: Animates tint, border highlight, ink color, container width (`animateContentSize`), and check icon reveal in Glass mode, and adds `pressScale` in Classic mode.
- **`AppDialogSurface` & `AppAlertDialog`**: Enter smoothly with `AnimatedDialogEntry` / `Modifier.dialogEntryMotion()`.

### Celestial Sky Canvas ([`SkyIllustration.kt`](../sky/src/main/kotlin/pasac/sleepino/sky/SkyIllustration.kt))

- `Crossfade(targetState = phase, tween(560))` blends all nine phases (`DAWN`, `MORNING`, `DAY`, `GOLDEN_HOUR`, `TWILIGHT`, `NIGHT`, `WIND_DOWN`, `OVERDUE`, `RESTING`) while ambient celestial loops stay hoisted outside the `Crossfade`.

### Dashboard ([`Dashboard.kt`](../app/src/main/kotlin/pasac/sleepino/ui/Dashboard.kt))

- **Sky & button palettes**: `skyTop`, `skyMid`, `skyBottom`, `ink`, `muted`, `actionColor`, and `actionInk` animate over `560 ms` across phases.
- **Date pill / header (`HeroDateText`)**: Keyed on plain date strings (`dateKey`) rather than `AnnotatedString` colors so phase color fades don't re-trigger text swaps; toggling `showYear` smoothly resizes the glass date pill.
- **Hero mode (`HeroMode`)**: `UNCONFIGURED`, `CONFIRMED`, and `COUNTDOWN` crossfade/scale (`HeroSwapMs = 240 ms`) with `animateContentSize` on the card/column and disabled outgoing buttons.
- **Countdown & actions**: Minutes tick vertically (`verticalTickerTransform`), caption switches smoothly (`AnimatedValueText`), wind-down action row expands/scales (`AnimatedVisibility`), and `Snooze` ↔ `Cancel snooze` label animates cleanly.
- **Bottom badges**: Outer container and individual Work/Rest (`swapTransform` on icon+label) and Bedtime pills (`AnimatedVisibility(badgeEnter, badgeExit)`) animate cleanly on preference changes or midnight rollover.

### Reports & Statistics ([`Statistics.kt`](../app/src/main/kotlin/pasac/sleepino/ui/Statistics.kt))

- **Zero-spinner week switching**: `StatisticsScreen` retains the previous `WeekReport` while computing the newly selected week off the main thread (`Dispatchers.Default`), allowing all metrics and charts to morph in place instead of flashing a loading spinner.
- **`ReportWeekControls`**: Week date range slides horizontally toward past/future weeks (`directionalSlideTransform`); `Upcoming` label expands/collapses (`pillEnter` / `pillExit`).
- **`AdherenceCard`**: Rate percentage drifts vertically (`verticalTickerTransform`), day tiles are keyed by weekday slot index (`key(index)`) so changing weeks morphs cell backgrounds, alpha, day numbers (`Crossfade`), and status indicators (`AnimatedContent`) seamlessly, and the inline day detail banner retains content on exit and slides directionally when moving between days.
- **`WeeklyCard`**: Weekly free-time headline uses `verticalTickerTransform`, stacked bar weights and daily vertical bar heights animate over `ChartMs = 320 ms` across slot-indexed bars (`key(index)`), and selected-day breakdown banners + footnotes retain exit state cleanly.
- **`BedtimeLogCard`**: Smoothly swaps empty vs populated state (`swapTransform`), animates row insertion/removal via `animateContentSize`, and crossfades in-place when logging or deleting a night (`AnimatedContent` keyed by `record != null`).
- **`JalaliDatePickerDialog`**: Selected header updates with `AnimatedValueText`; prev/next month navigation slides both month title and calendar grid together (`directionalSlideTransform`); day cells animate selection background and ink colors.

### Schedule Editors, Settings, Onboarding & Wear ([`Editors.kt`](../app/src/main/kotlin/pasac/sleepino/ui/Editors.kt), [`Settings.kt`](../app/src/main/kotlin/pasac/sleepino/ui/Settings.kt), [`ManualBedtimeSheet.kt`](../app/src/main/kotlin/pasac/sleepino/ui/ManualBedtimeSheet.kt), [`Onboarding.kt`](../app/src/main/kotlin/pasac/sleepino/ui/Onboarding.kt), [`WatchConnectionDialog.kt`](../app/src/main/kotlin/pasac/sleepino/wear/WatchConnectionDialog.kt), [`WatchActivity.kt`](../wear/src/main/kotlin/pasac/sleepino/wear/WatchActivity.kt))

- **`Settings.kt`**: Animated subtitle colors, chevron rotation & value crossfades (`SettingValue`), uniform `32.dp` `ThemePresets` swatches with animated border/checkmark reveal, animated custom-reminder builder & steppers in `RemindersSheet`, animated `AppListState` (`LOADING`/`EMPTY`/`READY`) + `LazyColumn.animateItem()` in `AppPickerSheet` and `TimezonePickerSheet`, and smooth sheet dismissal upon timezone selection.
- **`Editors.kt`**: Dial ↔ Keyboard `TimePicker` morph (`swapTransform`), animated `DurationStepper`, smooth wake `TimeButton` / stepper swaps across target-duration vs wake-time modes, expandable weekday rows, animated validation errors, and animated saved-overrides panels.
- **`ManualBedtimeSheet.kt`**: Animated date button & submit button label swaps (`Record` / `Replace` / `Save`), collapsing validation/unscheduled notices, and smooth sheet hide after saving/deleting.
- **`Onboarding.kt`**: Calm single-pass staggered entrance (`alpha` + `10.dp` slide) guarded by `rememberSaveable` + `LocalInspectionMode` + `LocalReducedMotion`.
- **`WatchConnectionDialog.kt`**: Animated pairing code visibility, error/status text & color transitions, and Pause ↔ Resume toggle.
- **`WatchActivity.kt` (Wear OS)**: `AnimatedContent` between pairing and clock screens, animated outer progress arc & accent tint, hero stage transitions (`UNCONFIGURED` / `RESTING` / countdown), clock pill & status `AnimatedVisibility`, expanding/collapsing bottom icon controls, press scaling on `WatchIconButton`, and `PairingUiState` transitions.

---

## Testing & Contributor Checklist

Run automated verification before shipping UI or motion changes:

```bash
./gradlew :core:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:compileDebugAndroidTestKotlin :wear:lintDebug :wear:assembleDebug
```

When adding or modifying UI transitions:
1. Reuse tokens and helpers from `ui/Motion.kt` and `ui/Design.kt` rather than hardcoding inline `tween` durations.
2. Wrap any `AnimatedContent` / `Crossfade` outgoing branch with `Modifier.hideOutgoingContent(...)` and gate outgoing click handlers with `enabled = isActive`.
3. Cache nullable display data before `AnimatedVisibility` exits so closing banners don't go blank mid-shrink.
4. Keep Compose Preview frame-0 rendering visible by guarding one-shot `LaunchedEffect` entrances with `LocalInspectionMode.current`.
5. Add or update JVM tests (`MotionTest.kt`) and Compose UI tests (`SettingsMotionTest.kt`, `PresentationTest.kt`) covering both default motion and `reduceMotion = true`.

---

## Living Sky & Expanded Motion Primitives

- **`SkyIllustration` upgrades (`sky/SkyIllustration.kt`)**: Added optional default-valued parameters (`parallaxOffset`, `lunarPhase`, `breathingScale`, `interactive`) keeping `:wear` 100% compatible. Supports layered depth parallax (horizontal pager drag + lifecycle-aware low-pass tilt sensor via `rememberSkyTiltOffset`), gentle nocturnal aurora borealis ribbons, real astronomical synodic lunar phase, breathing-mode moon/ring synchronization, and frame-loop-on-demand tap-to-wish shooting stars.
- **`OdometerText` (`ui/Motion.kt`)**: Per-digit rolling ticker supporting both Latin and Persian (`۰–۹`) digits with merged semantics on the outer container and instant rendering under `Reduce motion` / Compose Preview.
- **`AnimatedProgressRing` (`ui/Motion.kt`)**: Smooth rounded-cap progress ring with glowing arc tip used in Adherence, Bedtime Routine sheet, and Dashboard contextual routine pill.
- **`SleepCelebrationRipple` (`ui/Motion.kt`)**: One-shot calm radial bloom & rising stardust wave triggered on sleep confirmation (`900 ms`, skipped when reduced or in Preview).
- **`Modifier.staggeredReveal(index, key)` (`ui/Motion.kt`)**: Preview-safe single-pass staggered card reveal capped at `5 × 45 ms`.
- **`LocalGlassShimmerShift` (`ui/LiquidGlass.kt`)**: Subtle scroll-reactive specular rim highlight shift across Liquid Glass surfaces (disabled under `Reduce motion`).
- **Feature-specific motion**: Spring checkmarks in `RoutineSheet.kt`, synchronized sky breathing curves in `BreathingOverlay.kt`, animated path-drawn 14-day bedtime trend chart in `Statistics.kt`, spring energy selection in `MorningCheckInSheet.kt`, and 60s OLED burn-in drift in `NightstandOverlay.kt`.

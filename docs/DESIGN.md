# Visual system

The home page is a single, non-scrolling bedtime card. Quiet, always-visible corner icons open Reports and Settings on opposite sides of the date header, keeping the sky canvas and bottom area uncluttered. It shows the date, a bold hour-and-minute countdown, and optional work/rest and bedtime badges. The animated sky adapts across solar and sleep lifecycle phases—dawn, morning, day, golden hour, twilight, starry night, wind-down, overdue, and confirmed rest—smoothly cross-fading while respecting Reduce motion. Sleep and snooze sit side by side from 30 minutes before bedtime. After reporting bedtime, undo appears as an icon with an accessible label.

Swipe horizontally (or tap the Reports / Back icons) for sleep consistency, weekly time balance, and the bedtime log. The report week switcher accepts a date with a Jalali-aware picker and shows its week range. Settings uses scannable grouped panels with live value summaries and focused bottom sheets for reminders, bedtime Do Not Disturb, late-night app reminders, timezone search, and schedule editors. The sleep and activity editors apply bedtime, wake time, or duration presets to several weekdays inline before saving.

Persian uses bundled Estedad with automatic Persian digits. English uses the Android system sans serif. Layout direction follows app language. Calendar, timezone, and holiday region remain independent preferences. Controls wrap or stack at narrow widths and larger font sizes.

Compose previews are in `ui/Previews.kt`. Sample preview plans are isolated there. The application never installs preview data into user storage.

## Performance

Keep startup and touch response fast. Leave schedule and historical report calculations off the UI thread. Reuse the schedule and hour/minute clock cadence when adding time-driven UI. Cache decorative paths and brushes and keep them independent of clock ticks. Check release builds with R8 enabled when measuring startup or scroll performance.

## Motion and action feedback

Every user action, state change, and theme transition uses coordinated motion from [motion and transitions](MOTION.md) (`ui/Motion.kt` and `ui/Design.kt`). Transitions run smoothly in both Classic and Liquid Glass modes while snapping immediately when `prefs.reduceMotion` is active or Android animator duration scale is off (`LocalReducedMotion`).

- **Layering & tokens**: `MotionTokens` defines press feedback (`85–155 ms`), small indicator swaps (`150 ms`), standard transitions & sheets (`220 ms`), hero mode swaps (`240 ms`), screen navigation (`280 ms`), chart morphs (`320 ms`), theme/glass palette transitions (`340 ms`), and celestial sky crossfades (`560 ms`).
- **Direction & accessibility**: Screen navigation, week switchers, day detail banners, and the Jalali calendar mirror horizontally in RTL (`slideDirectionSign`). All `AnimatedContent` and `Crossfade` sites hide outgoing semantics with `Modifier.hideOutgoingContent` and disable outgoing click handlers so stale taps cannot fire.
- **Preview & state continuity**: Conditional banners retain their last non-null value while exiting, one-shot entrance animations check `LocalInspectionMode` so frame-0 previews stay visible, `SkyIllustration` keeps ambient loops outside `Crossfade(phase)`, and `StatisticsScreen` retains the previous `WeekReport` while loading adjacent weeks.
- **Verification**: Exercise transitions in both directions, under rapid repeated actions, with **Reduce motion** toggled on, and in `@Preview` renders. Automated checks live in `MotionTest.kt`, `SettingsMotionTest.kt`, `SettingsPresetsTest.kt`, and `PresentationTest.kt`.

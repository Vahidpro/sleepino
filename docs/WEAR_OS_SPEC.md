# Sleepino for Wear OS

Galaxy Watch7 is the reference device. The app targets Wear OS 3 and newer (Android API 30+) and uses the same package across supported watch brands. It installs separately from the phone app.

## Watch and Tile

- The watch dashboard shows time until bedtime, the planned clock time, and the current sleep state. It follows the phone's schedule, time zone, language, time format, and work-time exclusion setting.
- The native Sleepino Tile can be added from the system Tile picker. It opens the watch dashboard when tapped. The Tile shows a large timer, a compact caption, and a scene that changes with the same time-of-day boundaries as the phone.
- The watch dashboard uses the phone's original celestial illustration and Estedad for Persian text. The Tile uses native Wear OS typography and short animated vector scenes. Reduce motion and older Tile renderers use the corresponding still scene.
- The watch exposes sleep confirmation, snooze, cancel snooze, and undo. It displays the phone's response before treating a command as applied.

| Phase | Tile movement |
| --- | --- |
| Dawn | Sun rises above the horizon |
| Morning | Birds glide across the morning sky |
| Day | Sun rays rotate |
| Golden hour / Twilight | Sun descends into a warmer or darker horizon |
| Night | Stars pulse next to the crescent |
| Wind-down / Snoozed | Lunar halo expands gently |
| Overdue | An amber light moves around the eclipse |
| Resting | A moon drifts above a quiet horizon |

The watch and Tile derive elapsed and remaining time from the watch clock. Their timeline also covers sleep confirmation, snooze expiration, work-time exclusions, overnight schedules, and local time transitions. Native live digits use the Tile renderer's number locale. On renderers where the synced numeral system and renderer digits differ, the Tile displays a localized value with its calculation time and requests a fresh value on entry.

## Setup and sync

1. Install the updated phone app and the Wear OS APK on a watch paired with that phone.
2. On the phone, open **Sleepino → Settings → Wear OS → Watch connection** and tap **Get pairing code**. Grant nearby devices access when prompted.
3. Open Sleepino on the watch, select the phone if several Bluetooth devices are listed, and enter the code.
4. Swipe to the system Tile picker and add **Sleepino**.

The phone supplies the schedule. The watch stores a copy and continues counting when Bluetooth is out of range or sync is paused. Sync refreshes when opening the watch app, viewing the Tile, or choosing **Sync now**. Keep the phone's Bluetooth sync service enabled to allow reads and actions while Sleepino is in the background. Use **Resume sync** on the phone if the service is paused or the phone has restarted. The watch applies sleep actions once the phone accepts the command for that specific bedtime.

The connection uses encrypted Bluetooth between paired devices and the app pairing code. The payload contains schedule, display, applicable holiday dates, and current bedtime state. The watch caches the phone's holiday dates for the next 45 days and refreshes that window on sync. [Privacy](../PRIVACY.md)

## Build and checks

- `:core` owns bedtime and sky phase policy, watch snapshots, and timeline calculation.
- `:sky` owns the phone and watch sky artwork and the shared font.
- `:wear` contains the Wear Compose Material 3 dashboard, native ProtoLayout Tile, and the Bluetooth client.

Run `./gradlew :core:test :app:testDebugUnitTest :app:lintDebug :wear:lintDebug :wear:assembleDebug`. Use `gradlew.bat` on Windows. The debug watch APK is produced at `wear/build/outputs/apk/debug/wear-debug.apk`.

On Galaxy Watch7 and a smaller round watch or emulator, check all phase transitions, Persian and English text, enlarged fonts, TalkBack, Reduce motion, and adding or removing the Tile. With a paired phone, verify the first sync, plan edits, work exclusion, overnight bedtimes, expired snooze, phone disconnect and reconnect, process restart, and duplicate or stale watch actions.

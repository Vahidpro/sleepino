# Privacy

sleepino has no account system, analytics SDK, ads, trackers, backend, or Internet permission. The phone keeps schedules, routine completions, reported bedtimes, preferences, and reminder state in app-private storage. Android automatic cloud backup is disabled. Explicit JSON export writes to the user-selected document destination, which may be a cloud provider chosen by the user.

Optional watch sync sends the bedtime plan, display preferences, and current sleep session directly to a paired watch over Bluetooth. A short-lived code authorizes the app connection. The watch stores a local copy for the countdown when disconnected. Sleep actions from the watch update the phone's existing bedtime record. Pause sync from the phone's Watch connection setting or clear the watch app's data to remove its local copy.

Device usage access is optional. The application scans recent Android usage events at scheduled reminder time to find the latest interaction/foreground package. It does not retain event histories or upload activity. Inactivity is not treated as verified sleep. App selection only enumerates launchable applications and does not request broad `QUERY_ALL_PACKAGES` access.

Notification, exact-alarm, DND, usage, and custom audio document access are requested only through user-facing controls. Each capability degrades without permission. Imported settings cannot grant system access.

Backups contain personal schedules and reported history in unencrypted JSON; choose their destination accordingly. A full reset removes local schedules and history. Uninstalling removes app-private data; exported files remain under the user’s control.

The application is a planning assistant and records reported bedtime. It does not measure medical sleep data, actual sleep duration, or sleep quality.

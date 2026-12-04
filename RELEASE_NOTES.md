# Sleepino 1.1.0 Release Notes

**Sleepino 1.1.0** refines the bedtime experience with a new dark-mode past-bedtime sky animation, a full-bleed celestial canvas, expanded documentation screenshots, and automated per-architecture APK builds with SHA-256 verification.

---

## ✨ What's New in Version 1.1.0

### Sleep Log and Manual Entries
- The weekly Sleep Log shows planned and reported bedtimes, highlights missed nights, and summarizes typical bedtime when enough records are available.
- Add a bedtime for a past night or edit and delete an existing entry. The log marks manual entries and nights with sleep scheduling turned off.
- Existing bedtime history migrates automatically when you update.

### 🌑 Dark Eclipse Overdue Experience
- **Night-Friendly Obsidian Palette**: Replaced the bright red overdue state with a soothing deep obsidian-midnight sky and warm candlelight-amber highlights that stay gentle on tired eyes at night.
- **Purposeful Bedtime Animations**: Added a breathing lunar eclipse, an orbiting celestial clock trail, falling sandman stardust motes, and rising `Z` sleep cues to clearly communicate that bedtime has passed.
- **Edge-to-Edge Sky Canvas**: Removed horizontal container bounds around the sky illustration so animations flow seamlessly from edge to edge.

### 📦 Automated Multi-Architecture & Verified Releases
- **Per-Architecture & Universal APKs**: Releases now include `universal`, `arm64-v8a`, `armeabi-v7a`, `x86_64`, and `x86` APKs.
- **SHA-256 Checksums**: Every release includes individual `.sha256` files, a combined `SHA256SUMS.txt`, and the APK signing certificate SHA-256 fingerprint.

---

## 🌙 Core Features
- **Dynamic Sky Countdown**: Nine celestial and sleep-lifecycle phases (`Dawn`, `Morning`, `Day`, `Golden Hour`, `Twilight`, `Night`, `Wind-Down`, `Overdue`, and `Resting`) with reduced-motion support.
- **Flexible Weekly & One-Day Schedules**: Independent sleep, work, and exercise schedules with overnight shifts, breaks, duration targets, and single-date overrides.
- **Smart Reminders & Focus**: Bounded overdue reminders, cancellable snooze, exact-alarm scheduling, app-owned Do Not Disturb (Android 10+), and optional Digital Wellbeing / distraction alerts.
- **Bilingual & Offline-First**: English and Persian (RTL, Estedad typography, Persian digits, Jalali calendar), 8 accent presets, Light/Dark/AMOLED/Dynamic themes, Room + DataStore local storage, JSON backup/restore, home widgets, and Quick Settings tile.

---

### 📲 Installation
Choose the APK matching your device architecture (or `universal` if unsure), verify its SHA-256 checksum below, and install on **Android 8.0 (API 26) or newer**.

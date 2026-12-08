# ToDo

**One calm task list for work, study and long-term goals. Private, offline, and it shows at a glance whether you are on track.**

![Platform](https://img.shields.io/badge/platform-Android-3DDC84) ![Min Android](https://img.shields.io/badge/Android-8.0%2B-blue) ![Version](https://img.shields.io/badge/version-1.5-informational) ![Privacy](https://img.shields.io/badge/accounts-none-brightgreen)

## Overview

ToDo is a native Android task manager for people who juggle more than one thing: a job, classes, side projects and a longer-term plan that is easy to lose sight of. You open it, see what today looks like, tick things off and close it.

It needs no account and no cloud. Tasks live on your phone, grouped by category and by due date, with swipe gestures, bulk actions, drag-to-reorder, reminders, a home-screen widget and eight colour themes. A built-in study-plan view turns a dated plan into tasks and tracks hours, phases and milestones, and a "Behind? Shift the plan" button moves unfinished work later instead of leaving a wall of red.

## Key features

**A clear daily view**
- Banner with tasks today, finished today and your all-time finished count, plus a progress bar.
- Tasks grouped as Overdue, Today, Upcoming, Later and a collapsible Completed list, with deadlines in plain words ("Tomorrow", "3 days overdue").
- Filter the list by category with one tap. Categories are created as you type them and each keeps its own colour.

**Fast to use**
- Swipe a task left to complete it (or reopen it) and right to delete it. A snackbar offers Undo.
- Press and hold to select several tasks, then complete, move (to a date or category) or delete them together. Every bulk action can be undone.
- Drag tasks to reorder them within the same day, and drag categories to reorder the filter chips. Up/down arrows and screen-reader actions are available as an alternative.
- Quick date chips (Today, Tomorrow, Next week), a date picker, and a New task app shortcut and widget button.

**Themes**
- Mode: System, Light or Dark.
- Eight colour themes (Classic, Ocean, Lagoon, Plum, Sunset, Rose, Graphite, Midnight), a custom accent, and wallpaper colours on Android 12 and later. Text contrast is kept readable in every theme.
- A home-screen widget with today's tasks that follows the chosen theme.

**Automatic updates**
- ToDo checks the latest GitHub release about once a day (switch it off in Settings, Updates), shows the release notes, and installs the new version over the app after checking it is signed with the same key. "Check now" is there too, and you can skip a version. BaseCamp on your laptop remains an optional second update source.

**Reminders**
- An optional morning notification listing what is due and overdue, and an optional evening summary of what is still open. Hours are configurable; both are worked out on the device.

**Study plan**
- Load a dated plan as tasks, one per activity, with phase categories and milestones.
- The Plan screen shows days to the final milestone, whether you are on track, this week's hours, progress per phase and milestone status.
- Open a plan task to see its reading or watching material and links.
- Import your own plan from a PDF on the device (see Getting started). A small sample plan is bundled so you can see how it works.
- "Behind? Shift the plan" moves every unfinished plan task later by 1 to 4 weeks, never into the past, with Undo.

## Screenshots

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/tasks.png" alt="Today at a glance" width="200"><br><sub>Today at a glance</sub></td>
    <td align="center"><img src="docs/screenshots/study-plan.png" alt="Week-by-week study plan" width="200"><br><sub>Week-by-week study plan</sub></td>
    <td align="center"><img src="docs/screenshots/settings.png" alt="Themes and settings" width="200"><br><sub>Themes and settings</sub></td>
    <td align="center"><img src="docs/screenshots/dark-theme.png" alt="Dark mode, Lagoon theme" width="200"><br><sub>Dark mode, Lagoon theme</sub></td>
  </tr>
</table>

Shown with the built-in sample data.

## Download and install

Get the latest APK from the [Releases page](../../releases/latest).

1. Download the APK on your phone.
2. Open it and allow "Install from this source" when Android asks.
3. Launch ToDo.

Requires Android 8.0 (API 26) or newer. Installing a newer build over an older one keeps your tasks.

## Getting started

1. Open the app and tap **New task**. Type a title, pick a due date and a category (type a new name to create one).
2. Swipe left to complete a task, swipe right to delete, or press and hold to select several.
3. Open **Settings** (gear icon) to choose a theme and turn on the morning and evening reminders.
4. Want to look around first? On an empty list tap **Try with sample data** (or Settings, Tasks and study plan, **Load sample data**). It adds invented tasks, four categories and the example plan; **Clear sample data** in the same place removes exactly those again.
5. Optional: tap **Load example** on the main screen to try the bundled sample plan, or choose **Import my plan (PDF)** in the Plan screen.

**Importing a plan PDF.** Choose a PDF, review the preview (title, dates, number of activities, total hours, milestones and any problems noticed), then tap Import. Unfinished tasks of the previous plan are removed, finished ones stay as completed tasks, and your own tasks are never touched. The importer expects a text-based PDF with a "Week N" heading per week, the week's date range (for example "Sat 31 Oct - Fri 6 Nov 2026"), then a row per day with activities such as `STUDY 1h`, `LAB 2h`, `PROJECT`, `PRACTICE`, `REVIEW`, `LIGHT` or `EXAM`. Phase descriptions, a milestone table (M1, M2 ... GATE, EXAM) and a references table (R01, R02 ...) are used when present. Scanned or password-protected PDFs cannot be read, and the app says so.

## Privacy and permissions

- No account, no analytics, no ads. Tasks, categories, settings and progress are stored on your phone.
- Android backup is switched off, so nothing is copied to cloud backups.
- Network traffic: the optional sync with the BaseCamp companion on your own Wi-Fi (see below), and update checks, which contact api.github.com (and GitHub's download servers when you install) with no personal data sent. Turn the checks off in Settings, Updates. Links you tap in a plan task open in your browser.

| Permission | Why it is needed |
|---|---|
| `POST_NOTIFICATIONS` | Morning and evening reminders, and update notices. |
| `INTERNET`, `ACCESS_NETWORK_STATE` | Check GitHub for updates, talk to the optional BaseCamp companion on your local network and check the connection type. |
| `ACCESS_WIFI_STATE`, `CHANGE_WIFI_MULTICAST_STATE` | Find BaseCamp on the current Wi-Fi network (mDNS discovery). |
| `REQUEST_INSTALL_PACKAGES` | Install an app update (from GitHub Releases, or offered by BaseCamp). Android asks you to allow it once. |
| `app.todo.permission.ASSISTANT` (signature level) | Lets only apps signed with the same key use the optional assistant API. Other apps cannot access it. |

## Works great with

- **BaseCamp** (Windows companion): optional. The phone sends a snapshot of your tasks and plan progress to BaseCamp over your home Wi-Fi, paired with a code, and BaseCamp can offer new ToDo builds that install over the app. Set it up in Settings, Laptop sync and updates, Connection. Everything in ToDo works without it.
- **Jarvis** (assistant app, `app.jarvis`): optional. When both apps are installed with the same signing key, Jarvis can read and add tasks through ToDo's assistant API (authority `app.todo.assistant`).
- **BudgetSync**: shares the same BaseCamp pairing code and look and feel.

## Roadmap ideas

- Recurring tasks.
- Per-task notes and checklists.
- Export and import of tasks.
- Importing plans from spreadsheets and calendars.
- A weekly review summary.
- Two-way sync and restore through BaseCamp.

## Build from source

Prerequisites: JDK 17 and the Android SDK (platform 35). Create `local.properties` with `sdk.dir=<path to your SDK>`, then:

```
./gradlew assembleDebug
./gradlew test
./gradlew assembleRelease
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`, the release APK to `app/build/outputs/apk/release/app-release.apk`.

To sign the release build with your own key, set all four of these as environment variables or Gradle properties; without them the release build is signed with the debug key so anyone can still build it:

```
RELEASE_STORE_FILE
RELEASE_STORE_PASSWORD
RELEASE_KEY_ALIAS
RELEASE_KEY_PASSWORD
Forks can point the updater at their own releases with `./gradlew assembleRelease -PupdateRepo=owner/name` (default `theofficialbido/ToDo`). Releases use the tag `v<versionName>` and one `.apk` asset.

```

Optional BaseCamp integration: `./gradlew publishUpdate` builds the release APK and copies it with a `version.json` to `%LOCALAPPDATA%\BaseCamp\update\todo` on Windows. The snapshot format BaseCamp reads is defined in `app/src/main/java/app/todo/sync/SyncModels.kt` and `app/src/main/java/app/todo/data/PlanModels.kt`.

## Tech stack

Kotlin, Jetpack Compose (Material 3), single-activity MVVM, Room, WorkManager. Unit tests cover counters, grouping, ordering, bulk actions, the shift rule, plan progress, plan parsing, sync serialisation, the assistant API JSON and theme contrast.

## Support

Found a bug or have an idea? Open a GitHub issue.

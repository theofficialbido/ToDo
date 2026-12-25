# ToDo

Offline Android task list (Kotlin, Jetpack Compose, Room, WorkManager): tasks, study-plan import from a PDF, home-screen
widget, reminders, a task API for the assistant app, optional Wi-Fi sync to the BaseCamp desktop app, in-app updater.

## Commands

```
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug
./gradlew :app:assembleRelease
```

JDK 17, Android SDK platform 35. `.github/workflows/checks.yml` runs all three.

## Rules

- **Never trust the other side.** Extras sent to `AssistantProvider` go through `AssistantArgs` (type, length, date
  range). The provider stays behind the signature permission and checks it again in `call()`.
- **Laptop sync** requests are signed with `RequestSigner` (same code as in BaseCamp and Budget Tracker: change all or
  none). Act on a reply only after `fromLaptop()`. The pairing code is never sent, logged, or saved unencrypted
  (`SecretBox`).
- **Updates** are installed only after `ApkVerifier` accepts the package name and signing key. No debug or fake paths
  in release builds.
- **Safe to run twice.** Workers, receivers, plan import and provider calls can be delivered again. Claims are one
  conditional statement (see `SET_DONE_IF_CHANGED`); changes that belong together go in one `db.withTransaction`; files
  are written to a temporary file and then moved into place.
- **Database:** change it only with a new `Migration` and version number. Never edit a shipped one, never add a
  destructive fallback, commit the new file in `app/schemas`, and extend `MigrationTest`.
- **Privacy:** no task titles, codes or other personal content in logs, errors, URLs, fixtures or commits. The
  repository is public.
- **UI:** label icon buttons and checkboxes, keep touch targets at 48 dp, check a narrow screen and large text.
- **Libraries:** read the documentation of the version in `gradle/libs.versions.toml` before using an API. Kotlin, AGP
  and Gradle major upgrades are their own change.

## Working style

- Branch, then pull request; one purpose per change. Only the repository owner merges to `main`; never force-push it.
- Behaviour changes come with tests, including the failure cases.
- Say which checks were run. If somebody has to act (a manual step, a release, a check on a phone), start the pull
  request with a "Needs attention" section.

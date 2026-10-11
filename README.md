# ToDo

Simple native Android to-do app (Kotlin, Jetpack Compose, Room). A banner shows tasks due today, finished today and an all-time finished counter. Tasks have a deadline and an optional job/subject category; new categories are saved for reuse. Data stays on the device.

## Study plan

The app bundles the *Hands-on Cyber Study Plan v2* (`app/src/main/assets/study_plan.json`). On the main screen, "Load study plan" turns it into dated tasks (one per activity, plus milestones, categorised by phase). The school-cap icon in the banner opens the Plan screen: phase and milestone progress, hours done vs planned this week, a "Behind? Shift the plan" button, and a daily reminder notification.

To rebuild the JSON from a new version of the PDF:

```
powershell -File tools\extract_plan.ps1 -Pdf path\to\plan.pdf
```

The script validates the result (day rows, per-week hour sums, references) and exits non-zero if something does not add up.

## Build

`./gradlew assembleDebug` (JDK 17 + Android SDK 35; set `sdk.dir` in `local.properties`). Tests: `./gradlew test`.

# ToDo

**One list for your uni deadlines, your job, and the big goals you're working towards. Private, offline, and it tells you at a glance whether you're on track.**

ToDo is a native Android app for people who juggle more than one thing: classes, a job, side projects, and a longer-term plan that is easy to lose sight of. It stays out of your way. You open it, see what today looks like, tick things off, and close it.

---

## The problems it's built to fix

**"I never know how much I actually have to do today."**
The banner at the top answers that before you read anything else: *tasks today*, *finished today*, and your *all-time finished* count, with a progress bar that fills as you work.

**"My uni work and my job live in different places."**
Every task can be tied to a job or a subject. Type a new name once ("Physics 101", "Client work") and it's saved as a category from then on. Filter the whole list by category with a single tap.

**"I made a plan, then it fell apart the first time I had a bad week."**
Plans break on contact with real life. ToDo has a **Behind? Shift the plan** button that moves everything unfinished later by whole weeks instead of leaving you with a wall of red, overdue items and the urge to give up.

**"A long plan is just a PDF I stopped opening."**
The app can load a full study plan as dated tasks, one per activity, and show phase-by-phase progress, milestones, and hours done against hours planned. The plan lives where you already look every day.

**"I don't want another account, another subscription, or my data on someone's server."**
There is no sign-up, no cloud and no tracking. Your tasks are stored on your phone and nowhere else.

---

## What you get

### A calm, quick daily view
- A large banner with today's counters, a time-of-day greeting, and a progress bar.
- Tasks grouped as **Overdue**, **Today**, **Upcoming**, **Later**, and a collapsible **Completed** list.
- Deadlines in plain words: "Today", "Tomorrow", "Friday", "3 days overdue".
- Light and dark themes that follow your phone.

### Fast to use
- **New task** opens a sheet with the keyboard ready. Quick date chips (Today, Tomorrow, Next week) or a full date picker.
- Tick a task to finish it, with a small vibration as feedback.
- Tap a task to edit it. Swipe it away to delete, with **Undo** if you slipped.
- Filter by category with the chips under the banner.

### Categories that grow with you
Pick an existing job or subject, or type a new one while adding the task. It is remembered for next time, matching is not case-sensitive, and each category keeps its own colour.

### A study plan that keeps you honest

> **The plan that ships with the app is an example.** It's there so you can see how everything works. To use your own, choose your plan as a PDF (**Import my PDF** on the main screen, or **Import my plan (PDF)** on the Plan screen) and the app builds your dated tasks, milestones and progress from it. No typing, no conversion.

The bundled example is the *Hands-on Cyber Study Plan v2* (12 Oct 2026 to 2 Sep 2027, aiming at CompTIA Security+ and a public portfolio). One tap on **Load example** turns it into:

- **363 dated activities**: study, lab, project, practice and review tasks, each with its planned time and the reference code it relies on.
- **10 milestones** (M1 to M8, the readiness gate, and the exam) as their own tasks.
- **Phase categories**, so "P3 Python security tools" is a filter chip like any other category.

The **Plan screen** (school-cap icon in the banner) shows:

- Days to the exam, tasks done, hours done against planned.
- Whether you're **on track** or how many tasks are behind.
- This week's hours (weeks run Saturday to Friday, as in the plan).
- A progress bar and dates for each of the 8 phases.
- Every milestone with its status.

Open a plan task and you get the **material** for it: what to read or watch, how long it should take, and a link that opens in your browser.

### Behind? Shift, don't squeeze
Missed a week of classes or had a heavy stretch at work? Choose 1 to 4 weeks and every unfinished plan task moves later by that amount. Finished tasks stay put, nothing is left in the past, your own tasks are untouched, and you see the new exam date before you confirm. **Undo** is one tap away.

### Gentle reminders
Switch on the daily reminder and pick an hour. You get a morning notification listing what's due, and on Thursdays a nudge to review the week. Everything runs on the device.

---

## Private by design

- No account, no network access, no analytics.
- Tasks, categories and progress are stored locally on your phone.
- The study plan is bundled inside the app. Loading it doesn't touch the internet. (Only the material links you tap open in your browser.)

---

## Install

Requires Android 8.0 or newer.

1. Build the APK (see below), or copy `ToDo.apk` to your phone.
2. Open it and allow "install from this source" when Android asks.
3. Launch **ToDo**. Add a task, or tap **Load study plan** to bring in the plan.

Installing a newer build over an older one keeps your tasks.

---

## Using your own plan

Importing is done on the phone, with a normal file picker:

1. Open the Plan screen (school-cap icon) and tap **Import my plan (PDF)**, or use **Import my PDF** on the main screen.
2. Choose your PDF. The app reads it on the device. Nothing is uploaded.
3. Check the preview: title, dates, number of activities, total hours, milestones. Any problems it noticed are listed, for example a week whose hours don't add up.
4. Tap **Import**. Your plan's tasks are created and the example is replaced. Unfinished tasks of the old plan are removed, finished ones stay in your list as completed tasks, and your own tasks are never touched.

**What the PDF should look like.** The importer understands plans laid out like the example: a heading per week ("Week 3"), the week's date range ("Sat 31 Oct - Fri 6 Nov 2026"), then a row per day ("Mon 2 Nov") with activities such as `STUDY 1h`, `LAB 2h`, `PROJECT`, `PRACTICE`, `REVIEW`, `LIGHT` or `EXAM` and a description. Optional parts are picked up when present: phase descriptions, a milestone table (M1, M2 ... GATE, EXAM), and a references table (R01, R02 ...). Text-based PDFs only: scanned or image-only PDFs and password-protected ones can't be read, and the app says so instead of guessing.

The same rules are available as a script for rebuilding the bundled example:

```
powershell -File tools\extract_plan.ps1 -Pdf path\to\plan.pdf
```

It checks its own work: the number of day rows, that each week's hours add up to the totals printed in the PDF, and that every reference code resolves. If something doesn't add up, it stops and tells you.

---

## Under the hood

- Kotlin and Jetpack Compose (Material 3), single-activity MVVM.
- Room (SQLite) for storage, with a versioned migration so updates keep your data.
- WorkManager for the daily reminder.
- Unit tests cover the banner counters, grouping, the shift rule, plan progress, and a check that the bundled plan matches the PDF (363 activities, 567 hours, 10 milestones, 33 references).

### Build

Needs JDK 17 and the Android SDK (platform 35). Set `sdk.dir` in `local.properties`, then:

```
./gradlew assembleDebug
./gradlew test
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

---

## Roadmap ideas

- Recurring tasks and per-task notes.
- A weekly summary view that mirrors the plan's Thursday review.
- Export and import of tasks.
- Importing plans from other layouts (spreadsheets, calendars, free-form PDFs).

---

## ToDoDesk: the Windows companion

A separate Windows app (`desktop/`) that receives your progress from the phone over your home Wi-Fi and answers one question: *am I on track?*

```
Phone (ToDo)  --Wi-Fi, one way-->  ToDoDesk (Windows)  -->  Claude memory folder
```

- **Progress dashboard:** status (on track / slightly behind / behind), hours done against planned, days to the exam, this week, every phase, every milestone, overdue and next-up work. When you're behind it tells you how many weeks to shift on the phone and what the exam date becomes.
- **Weekly review:** a Thursday form (hours actually done, energy, what went well, what got in the way, what you learned, links, next focus), saved with the week.
- **Portfolio tracker:** write-ups, projects, labs and certificates with status and links. Seeded from the plan's "proof of work" when the first sync arrives.
- **Charts and history:** planned against done hours per week, the running total, and overdue work over time.
- **Claude memory folder:** after every sync, review and portfolio change the app rewrites a folder of Markdown, JSON and CSV (`CLAUDE.md`, `progress.md`, `plan.md`, `reviews.md`, `portfolio.md`, `history.csv`) that Claude can read in any future project. Nothing is uploaded; you decide when Claude sees it. **Settings** has a button that copies a ready-made starter prompt.

### Pair the phone

1. Start ToDoDesk, open **Settings**. It shows this PC's address, a port and an 8-character pairing code.
2. On the phone: Plan screen, **Laptop sync**, enter the address, port and code, switch it on.
3. The phone then sends a snapshot a few seconds after anything changes, every 30 minutes in the background, and when you tap **Save and sync now**.

The server only answers private-network addresses, needs the pairing code on every request, and accepts snapshots only (the laptop never changes the phone). Windows may ask to allow the app on private networks the first time; allow private only. The connection is plain HTTP on your own network, like the budget helper; the phone app therefore allows cleartext traffic.

### Run and build

```
./gradlew :desktop:run                    # run from source
./gradlew :desktop:createDistributable    # app folder with ToDoDesk.exe, no installer needed
```

The packaged app is written to `desktop/build/compose/binaries/main/app/ToDoDesk/`. Data is kept in `%LOCALAPPDATA%\ToDoDesk`.

### Layout of the repository

| Folder | What it is |
|---|---|
| `app/` | Android app |
| `desktop/` | ToDoDesk, Kotlin and Compose for Desktop |
| `shared/` | The study-plan model and the phone-to-laptop snapshot format used by both |
| `tools/` | `extract_plan.ps1`, rebuilds the bundled example plan from a PDF |

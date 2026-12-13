# Handoff: where to pick up

Last updated 2026-12-05 by the coordinating session. If you are a new agent, read this first, then `CLAUDE.md`,
`RESUME.md` (top sections) and the last two passes in `docs/QA-LOG.md`.
How the app works under the hood (units, targets, hydration, sync, AI plumbing) is in `docs/DEV-GUIDE.md`; screen copy
should not explain internals, so put such explanations there.

## 1. Where things stand

**Branch.** All current work is on `claude/optimistic-noether-fullk5`. `main` and `claude/app-build-k2ag1d` are far behind
and still need the merge (this line of sessions could only push its own branch). The user's priority order: **finish the
Personal edition**, then the future-features list, then rework the Public edition. Issue reporting is deferred by the user.

**Latest build sent to the user:** phone and watch preview `26120518` (commit e9ce119 plus docs). QA passes 37 and 38 (`docs/QA-LOG.md`). The day-naming fix is in it: Log food names the day when it is not today (`domain/nutrition/LogFoodHeader.kt`). Phone SHA-256 `4c386e55731702dcb7b35c4234b10b88689524944246fcc284fce388c061a59f`; wear SHA-256 `b961b4bdf4f8ca08ff2650c67eedc65f2b8ed2bac467d63a298ae5c490cf4c0d`.

**Speed and code-size audit (report only).** `docs/AUDIT-2026-12.md`. Nothing in it has been changed. The user must approve each item before any change is made. Top finding: preview builds use `initWith(debug)`, so they are debuggable and unoptimised (`app/build.gradle.kts:120-124`).

**Previous build:** phone and watch preview `26120403` (from 53b26d1, QA passes 29–30, pass 30 clean): 26120400 plus settings search hiding rows the page hides, the rest-done channel renamed "Rest finished", the Now Bar setting honoured after a restart, the Play button inside the sound row, a restored notification that keeps a pause, and a workout's pause taken off the saved length (off the end when the start cannot move). Before that, `26120400` (from c7d5acf, QA pass 28): 26120322 plus the Ding rest sound (synthesised bell, default; Play button in Settings), the Personal-edition Samsung switch "Show workout in the Now Bar" (Settings > Training, Samsung only, on by default; build flag `SAMSUNG_NOW_BAR_BYPASS`, which the Public edition must set false, see `docs/RELEASE-PLAN.md`) and a high-importance silent channel `workout_live` so the workout notification pops up once and stays at the top (rest-done 3002 stays on "timers"). Before that, `26120322` (from b0588d0): 26120321 plus the rest bar fix (it never filled) and an audible rest tone (alarm stream, full volume, longer patterns, music ducks). Before that, `26120321` (from 5edb6b3): 26120317's fixes plus the Samsung Live Update change (promotion always requested on Android 16; Samsung `android.ongoingActivityNoti.automation` extra; One UI 8.0 cannot show third-party apps in the Now Bar, 8.5+ can, per tigerduck-app-android PR #126; preview-only "Live update check" line on the workout screen). Waiting on: the user's One UI version and that line's values. Before that: `26120317` (from a26e0bc, QA passes 24–25). Before that: phone `26120117` (from a1c6a44) and watch `26120115`. 26120115 was QA passes 21–23 (pass 23 clean on the emulator); 26120117 adds only the "Improve with AI" fix (reasoning models ran out of the 800-token output cap, so replies came back empty/cut off; now 6,000 for the video workout, a tolerant reply parser in `domain/ai/ChatReply.kt` / `ReplyRepair`, and errors that say why). Not yet confirmed with a live AI call. Awaiting the user's phone report on both builds, and their answers to: which AI model is selected in Settings → AI, and whether the YouTube transcript loaded automatically for the video where AI failed (the screen asked them to paste one).

**Preview signing key (important).** Preview APKs are signed with the container's debug keystore, SHA-256 digest
`beead0dc2df4cb52e53d37c3fac807a3b52955d327b63edc7d0c7b0de9cb2b5a`. A fresh container makes a new debug key, and an APK
signed with it will NOT install over the user's preview (they would lose the preview's data). The user was sent the key
file (`preview-signing-debug.keystore`, standard debug passwords `android`/`androiddebugkey`). In a new container, ask the
user to upload it and copy it to `~/.android/debug.keystore` BEFORE building, then check the digest with
`/root/android-sdk/build-tools/37.0.0/apksigner verify --print-certs <apk>`. Never commit it.

**Preview delivery routine.** `flock /root/gradle.lock sh -c './gradlew --no-parallel --max-workers=1 :app:assemblePreview :wear:assemblePreview'`;
versionCode is `yyMMddHH` (from a ValueSource, so it refreshes even with the configuration cache). Copy to
`release/intake-preview.apk` and `release/intake-wear-preview.apk` (git-ignored), verify the signer digest, smoke-test on
the emulator (install over the previous build with data, launch, no FATAL), then send both with SHA-256 hashes and a
short phone test list.

**What is new since 26113019 (on the branch tip, schema 9, `MIGRATION_8_9`), not yet seen on a phone:**
- Whole-workout Live Update (TimerService, specialUse foreground service for the whole session; notification ids 3001
  live and 3002 rest done; Log set, −15/+30/Skip actions; debug logcat tag `IntakeLive`). Uses
  `NotificationCompat.ProgressStyle` + `setRequestPromotedOngoing`. **The user reports it does not show in the Samsung Now
  Bar**; this may be gated by Samsung to certain apps (unconfirmed). A Settings link opens
  `ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS`.
- Rest-end beep on by default (still adjustable).
- NFC: cold-start tap opens the log sheet on the first tap (`domain/nfc/TapPrompt.kt`, `ui/tagtap`), allergen conflict
  shown in the sheet with "Log anyway" (records "Logged despite: …").
- Food UX: +/− quantity stepper on rows, real serving text ("10 Chicken McNuggets"), Log food from a meal shows a meal bar
  (unified flow), allergen badges hidden when the user has no allergies, macros in P/C/F order, macro-vs-eaten note only
  when the gap is over max(5%, 15 kcal).
- Exercise picker fling bounce fix (`Modifier.sheetListScrollGuard`, likely cause, not proven) and Add-your-own Saving state.
- Cook mode step timers (`CookTimerService`, declared in the manifest as specialUse).

**QA status.** Passes 16–23 are in `docs/QA-LOG.md`, screenshots in `design/qa/passNN/`. Pass 23 was clean on the emulator. Next: act on the user's phone report.
The user wants the QA loop (find → fix → retest on the emulator) to continue until a pass is clean, including contextual issues, before the next preview is sent.

## 2. What to do next, in order

**Now:** wait for the user's choices on the audit items in `docs/AUDIT-2026-12.md` (start none before they approve it), and for their phone test of `26120518`. Weather-driven goals remain deferred by the user.


1. Finish QA pass 21 (whatever sections are missing), fix its findings with fix agents (few at a time), retest.
2. Build the next preview with the user's key (above), smoke-test, send it with hashes and a phone test list: Live
   notifications toggle and Now Bar, notification through sets and rests, Log set, NFC cold tap, allergen banner,
   stepper / serving text / meal bar, picker fling, cook timers, beep with the screen off, schema 9 upgrade.
3. Open questions for the user (ask, don't guess): meal-template photos (needs a schema change) or a photo borrowed from
   one of the meal's foods; a true "repeat" entry in Add exercise; Monday-first date pickers; water presets; "Match
   wallpaper" (the user noticed none of their other apps follow it).
4. Later: openGym tiers 2–4, the future-features list, issue reporting, then the Public edition. The older backlog
   (Open Food Facts label upload, restaurant menus, training depth, …) is in `docs/TASKS.md` and `docs/FEEDBACK-R2.md`.
5. Merge to `claude/app-build-k2ag1d` and `main` (with permission), full verify first.
6. **Release.** The user will generate a new signing keystore. The first release signed with it will not install over
   the existing app: export, uninstall, install, import. Say this when you hand over that build.

## 3. How the user likes to work

- **Platform.** The user runs Linux. Give Linux instructions unless they ask otherwise.
- **Delegation.** They want the coordinator to write plans and hand the work to subagents: Haiku for mechanical tasks (verify, push, build APKs), Sonnet for building and design.
- **Autonomy.** Work on your own. Only report things that need the user's hands or a decision. Be honest about what has not been verified on a device. An emulator can be run in the cloud container (section 4), but it is slow and is not a real phone.
- **Pushing.** Commit and push after each verified piece. Never push unverified code to `main`. Keep `main` a tested snapshot.
- **Personal files.** The user's real meal plan is `release/meal-plan-12-week.md`, which is git-ignored. Never commit it.
- **Product principles.** Smartest yet simplest:
  - simple everyday screens, and depth in Settings;
  - one home per feature, with no cross-links;
  - no AI unless the user taps for it;
  - allergen safety is deterministic: nothing can clear a warning.
- **Mockups first.** For big UI changes, mock up before building. The user likes being shown options.

## 4. Environment notes (cloud container)

A fresh container has none of this; the last session rebuilt it in about 20 minutes.

- **SDK.** Command-line tools into `/root/android-sdk`, then `sdkmanager "platform-tools" "platforms;android-37.0"
  "build-tools;37.0.0"`. `local.properties` holds only `sdk.dir=/root/android-sdk`. There is no signing key; build debug or
  preview.
- **Maven Central returns 429 to Gradle here, but not to curl.** Run a small caching mirror on `127.0.0.1` that fetches
  `repo.maven.apache.org` with curl, and a Gradle init script (`~/.gradle/init.d/`) that points every
  `repo.maven.apache.org` repository at it (plugin management, dependency resolution and buildscript). Then Gradle works
  online with no `--offline` and no hand-seeded jars. Both files are in `tools/cloud/`, with the emulator driver.
- **Gradle.** `--no-parallel --max-workers=1`, and every build through one lock:
  `flock /root/gradle.lock sh -c './gradlew ...'`. Copy `tools/cloud/user-gradle.properties` to `~/.gradle/gradle.properties`
  (caps Gradle at 2.5 GB and the Kotlin daemon at 1.5 GB).
- **Memory (the container has died several times).** 15 GB RAM, 4 cores, **no swap**. Gradle + Kotlin daemon + lint +
  the emulator + several agents ran it out of memory, which killed the session and lost a whole QA pass. Rules:
  - Start the watchdog in every new container: `setsid nohup tools/cloud/memguard.sh >/dev/null 2>&1 </dev/null &`
    (copy it to `/root/` first if you like). It makes builds and the emulator the OOM killer's first victims, kills the
    Kotlin/Gradle daemons when available memory drops under ~900 MB, and logs samples to `/root/memguard.samples`
    and events to `/root/memguard.log`.
  - Never run Gradle while the emulator is up. Build every APK first, `./gradlew --stop`, then boot the emulator with
    `-memory 2048`.
  - Run at most two or three agents at once; each agent should keep one shell wait at a time.
  - QA agents commit and push their log after every test area, so a restart loses at most one area.
- **Idle shutdown.** When nothing runs (e.g. every agent is waiting on the usage limit), the platform reclaims the
  container. Background processes (mirror, emulator, watchdog) are then gone and must be restarted; `/root` files survive
  a restart of the same session but not a new session.
- **Disk.** The session allowance is about 39 GB; worktree `build/` and `.gradle/` dirs fill it. Delete them in finished
  agent worktrees (`.claude/worktrees/*/build`, `*/app/build`, `*/wear/build`, `*/.gradle`).
- **Emulator.** There is no KVM, so it runs on software emulation: `sdkmanager "emulator"
  "system-images;android-30;default;x86_64"`, an AVD from that image, and
  `emulator -avd <name> -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -accel off`.
  - Android 15 images are too heavy (the system process is killed for being slow), and the ATD images give black screenshots.
  - Boot takes about 5 minutes, and system services restart once after boot; wait until they have been up for a minute.
  - Turn animations off, set `hide_error_dialogs`, and after each install run
    `adb shell cmd package compile -m speed -f com.zeroindex.intake.debug`.
  - Drive it with `adb shell input` and `uiautomator dump`; screenshots with `adb exec-out screencap -p`. One action every
    10 to 20 seconds. Queued input makes Android kill the app as not responding, which is the emulator, not the app; a
    real hang shows the same way, so read `/data/anr` (needs `adb root`) before deciding which it was.
  - Do not build while testing: Gradle starves the emulator. Start it detached (`setsid`), or it dies with the shell.
- **QA environment (round 6 setup).** `tools/qa/README.md` is the playbook, `tools/qa/seed.sh` loads an invented
  three-week user through the app's own backup import, `tools/qa/CHECKLIST.md` lists every screen and flow, and findings go
  in `docs/QA-LOG.md`. `tools/cloud/start-emu.sh [avd]` and `emu-ready.sh` now take the AVD name (default `phone30`).
  - **API 35 (`phone35`, Google APIs x86_64) is installed and the AVD exists, but it has never booted here**: the emulator
    wants a 6 GB userdata partition (7.4 GB free) and the volume has 4.7 GB free. It will start once about 3 GB is freed
    (unused `system-images/android-35/aosp_atd` and `default`, 3.4 GB; old APKs in `/root`). Nothing was deleted to make
    room, because the auto-mode check refused it. `phone30` (Android 11) is the one that works: boot to stable about 2.5
    to 5 minutes; first launch of a freshly installed app about 1 minute until `cmd package compile -m speed -f` has run.
  - On `phone30`, DocumentsUI ignores `input tap` on file rows: pick files with Search, DPAD_DOWN (20) and ENTER (66).
- **Usage limits.** Subagents hit the account's 5-hour usage limit several times. Tell agents to commit WIP checkpoints
  often; a stopped agent can be resumed with a message once the limit resets.
- **Playwright.** It is pre-installed, so `require('playwright')` works. Use it to render HTML mockups to PNG.

## 5. Answers for the coordinator that took over (2026-12-03)

**Signing key.** `preview-signing-debug.keystore` (file SHA-256 `74e6047e59c9de2dfd0717311aa1750dc0227c7568eb5d59a790cc28f46632a5`)
holds one entry, alias `androiddebugkey`; store password `android`, key password `android`; certificate SHA-256
`beead0dc…cb2b5a` as above. Verified with `keytool` before handing over.

**Nothing unpushed.** Every worktree in the old container was clean and had no commits missing from
`origin/claude/optimistic-noether-fullk5` (checked at c143429). One other branch exists, already on origin and not
merged into this branch: `fix/issue-9-model-allergen-terms` (one commit, 230dbf4, "Resolve model-claimed allergen terms
through the local keyword catalogue"), from GitHub issue work the user later deferred ("issue reporting: later"). Review it
against the allergen rules before merging. Container-only leftovers that were not worth keeping: `/root/qa21/` (QA
scratch: row-count scripts, the v8 `old.apk` 26113019 and an earlier v9 `new.apk`) and `/root/q22.apk`. All QA findings
are in `docs/QA-LOG.md` and `design/qa/`.

**Test list sent with phone 26120115 / watch 26120115** (26120117 adds only the AI fix, and the user was asked to retry
"Improve with AI" on the chest video and report the reason shown if it still fails):
1. Upgrade: foods, workouts and weights all still there (schema 8 to 9).
2. Workout: start one and leave it a few minutes (the previous test build crashed here); the notification stays for the
   whole workout; Log set, −15, +30, Skip; let a rest end with the screen off and listen for the beep (now on by
   default); Finish or Discard clears both notifications.
3. Now Bar: does the notification show there? If not, turn on Live notifications for Intake Preview (Samsung may only
   allow certain apps).
4. NFC with the app closed: one tap opens the log sheet; a tag for a food the user is allergic to shows the red warning
   with "Log anyway".
5. Food: +/− on rows; serving text ("10 Chicken McNuggets", "½ breast"); logging from a meal feels part of the meal
   screen; Undo right after adding from a meal (shows 6 s).
6. Exercise picker: fast flicks scroll, no bounce, never add anything by themselves.
7. Add your own exercise saves without a freeze (emulator could never test this: keyboard focus ANRs).
8. Cook mode: a step timer and its notification.
Fixed and worth a glance: "Sound when rest ends" sits next to "Vibrate"; exercise counts match; theme caption follows the
choice.

**Earlier phone reports, not elsewhere in the docs.** All 14 items of the report on 26113019 are handled except:
the Samsung Now Bar (unresolved, see section 1); "Match wallpaper" (user unsure, none of their Material You apps follow
it; still an open question); the notification-permission prompt did not appear because permission was already granted
(not a bug). Confirmed working on their phone earlier: stuck notification fixed, NFC writes and in-app taps, backups and
encrypted backups, "Log something" title, long names wrap, adding exercises, YouTube downloads and transcripts, the new
NFC sheet look.

**Emulator.** The `phone30` AVD lives only in the old container (`/root/.android/avd`); a new container must create it
(section 4). The preview app's data on it was not a fresh `seed.sh` state: it accumulated over many QA passes (realistic
v8 data: dairy-strict allergy, ~225 food_log rows, 2 meal templates, 9 workouts / 91 sets, 16 weights, 5 recipes, a
programme). For a new AVD, use `tools/qa/seed.sh` (debug app) or `tools/qa/seed-preview-p7.sh` (preview app), then add
a dairy allergy and a meal template by hand. Gotchas not written elsewhere:
- `cmd package compile -m speed -f` and `emu-ready.sh` can hang; wrap them in `timeout`.
- Pushing the ~190 MB APK takes 30–60 s.
- The first `am start -W` after an install often reports `Status: timeout`. Launch again and wait 60–90 s.
- The keyboard and sheet focus changes cause input-dispatch ANRs, so "Add your own exercise" cannot be tested there.
- The snackbar Undo (6 s) is too fast for separate adb commands.
- The emulator boots in UTC.

**Open decisions.** None of section 2 item 3 has been answered (meal-template photos, a repeat entry in Add exercise,
Monday-first pickers, water presets, Match wallpaper). Merging into `claude/app-build-k2ag1d` / `main` has NOT been
approved; ask first. The user has not yet answered which AI model is selected or whether the transcript loaded by itself.

**Other things that tripped the previous coordinator.**
- GitHub MCP tools are retired. Use `gh api` REST only; `gh pr`/`gh issue` porcelain fails.
- Agents sometimes re-send their final report in a loop. Stop them.
- Agents misread a queued Gradle lock as stuck. Check what holds `/root/gradle.lock` before intervening.
- Never let an agent message or interrupt the main session.
- Duplicate shell wait loops pile up ("100 running tasks"). One wait per agent.
- Two builds in the same hour share a versionCode (`yyMMddHH`). `pm install -r` still works, but the phone won't
  show it as newer; wait for the next hour or say so.
- Delete finished worktrees' `app/build` and `.gradle` regularly; the disk allowance runs out mid-QA otherwise.
- The user prefers plain progress updates, honest emulator-vs-phone wording, and builds only after a clean QA pass.

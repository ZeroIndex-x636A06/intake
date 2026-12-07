# Where this build is up to

Read this first when picking the work back up. Latest work: branch
`claude/optimistic-noether-fullk5` (not yet merged into `claude/app-build-k2ag1d`).

## 2026-12-05: days named when not today (Log food, Drinks for a meal, Food detail)

When the day is not today, Log food, Drinks for a meal and Food detail now name it (`domain/nutrition/LogFoodHeader.kt`, tests in `LogFoodHeaderTest`). Verified by unit tests and lint (0 errors), and on the emulator for Log food only (passes 37 and 38). The Drinks-for-meal and Food detail day lines have not been seen on the emulator or a phone.

Audit report added at `docs/AUDIT-2026-12.md` (speed and code size). No code was changed from it; each item needs the user's OK.

## Tour and onboarding rework (branch agent/tour-onboarding)

- **Tour** (`ui/onboarding/Tour.kt`, plan in `domain/onboarding/TourPlan.kt`): 20 steps over `TourArea`s. `IntakeApp.tourNavigate` pops to a tab root, switches tab and opens the pushed screen (Log food, Drinks, Eating out, You, Settings); `FoodTabHost` and `TrainRootScreen` read the current step to pick their segment. A step with no target is a centred card. Scrolling: one `animateScrollToItem` (target not composed) and at most one `animateScrollBy` to centre it; a card already inside the band never moves; reduce motion snaps. Today's index map is `TourScrollMap`. Not built: scroll hook for the two-column Today layout.
- **Sandbox** (`domain/onboarding/TourSandbox.kt`): the try-it buttons (water, food, a set, a weigh-in) write to an in-memory `DemoDay` that holds no repository reference; it is discarded when the tour ends or is skipped. The screens behind the dim layer are read-only (the scrim takes every touch, Back skips) and show the person's real data, with "Demo: nothing is saved" in the bubble. The tour never opens a workout session. `TourSandboxTest` pins the isolation.
- **Onboarding** gained NAME, ACTIVITY, HEALTH and TARGETS steps (14 in all); ALLERGENS has no Skip and needs a pick or "None of these" (`onboarding_allergens_none` in the `intake_onboarding` store). Field rules live in `OnboardingValidation`, the target hand-off in `OnboardingTargets` (same `GoalBuilder` as Your plan). Settings > About "Run setup again" replays it; installs with data are still auto-skipped.
- **Not seen on a device or the emulator:** every new step, the tour's navigation between areas, the smooth scroll, the try-it panel.
## Cardio: runs, rides, swims and other cardio (branch `agent/cardio`, schema v11, `MIGRATION_10_11`)

New table `cardio_session` (own table, not a kind on `workout_session`: strength history, volume, records, progression and the
watch protocol read `workout_session` + `set_log` and must never see a set-less row). Columns: type (`CardioType` name), startedAt,
endedAt (null while the live timer runs), durationSec, distanceM (metres), avg/max heart rate, activeKcal, elevationGainM
(metres), notes, source (`MANUAL`/`HEALTH_CONNECT`), healthConnectId, dataOrigin, syncedFields (which figures came from Health
Connect and may still be refreshed), plus the usual createdAt/updatedAt/deletedAt. `workout_session` gains a nullable
`healthConnectId` (a strength workout matched with a Health Connect strength session: link only). Both go through the JSON
export/import and the CRDT sync (`BackupTables.kt`); the server is table-agnostic and needed no change.

- Domain (`domain/cardio/`): `CardioType`, `CardioFormat` (pace per km/mi, speed for rides, per 100 m for swims, per 500 m for
  rows; km or miles from the length setting), `CardioMatching` (the "lines up" rule), `CardioMerge`, `CardioImportPlanner`,
  `HcDetailsMath`. All unit tested.
- Matching rule: types compatible (equal, "other" with anything, run/walk/hike one family) and the time ranges overlap by at
  least 50% of the shorter one, or start within 5 minutes with lengths within 20%. Same Health Connect id means update (never a
  duplicate); a record deleted here is not brought back; a second recording of the same effort (phone and watch) is skipped.
  On a match the person's figures, type, times and notes win and only gaps are filled from Health Connect. No match creates a
  record (id `hc-cardio-<hcId>`). A Health Connect strength session only stores its id on an overlapping Intake workout.
- Health Connect: `data/health/CardioImporter.kt` runs inside `HealthConnectManager.sync()` over the normal window (14 to 30
  days). New read permissions `READ_DISTANCE` and `READ_ELEVATION_GAINED` (listed in Settings > Health, in the manifest and in
  "Allow all"); exercise, heart rate and active calories were already read. Cardio is not written back to Health Connect.
- Calories: the cardio record's kcal is display only. The activity bonus on the calorie target still comes only from
  `health_daily_summary.activeKcalNet` (Health Connect session windows, BMR netted), so nothing is added twice. A manual cardio
  session adds nothing to the target.
- UI: Train > Workout has a "Log cardio" tile, a "Cardio in progress" card while the timer runs and a "Recent cardio" list; the
  Training log (list and calendar) shows cardio rows with a type icon, duration, distance and pace, and has a "Log cardio"
  button; `ui/screens/cardio/CardioScreen.kt` is the timer, the form and the editor (route `Route.Cardio`). Week counts include
  cardio; weekly volume is unchanged.
- Not verified: nothing was seen on the emulator or a device. Needs a device check: the Health Connect permission sheet with the
  two new types, a real run from a watch app (distance, heart rate, elevation, matching a manual record, re-sync idempotence),
  the screen layouts, and the new icons.

## QA passes 29–30 (preview 26120403, pass 30 clean)

Fixed: settings search applies `SettingVisibility` (Now Bar row off Samsung, phase rows); "timers" channel renamed "Rest finished"; `LivePromotion.nowBarSetting` (kept current by the settings flow) for posts before the workout screen; Play inside the sound row (`ChipSettingWithExtra`), bell synthesised before audio focus; `restoreAtLaunch` takes the stored pause; `WorkoutClock.netSpan` takes a pause off the start (up to the first set) and then off the end (not before the last set). All retested on the emulator; not on a phone.

## Rest ding, Samsung Now Bar switch, priority workout notification (preview 26120400, QA pass 28)

- **Ding** (`domain/training/BellSynth.kt`, `timer/RestSoundPlayer.kt`): synthesised two-strike bell, the default rest sound; alarm stream; Settings has a Play button. Loudness not heard (the emulator has no audio).
- **Now Bar switch** (`samsung_now_bar`, Settings > Training): shown only when `BuildConfig.SAMSUNG_NOW_BAR_BYPASS` and the phone is a Samsung; gates the `android.ongoingActivityNoti.automation` extras (`LivePromotion.addSamsungExtras`). Public edition: set the build flag false. Not seen on a Samsung.
- **Priority channel** `workout_live` (High, silent, no vibration) for 3001; `setOnlyAlertOnce` keeps updates quiet. On the emulator it popped up once and never again through a rest. Not seen on a phone.

## QA passes 24–25 and fixes (branch `claude/optimistic-noether-fullk5`, no schema change, preview 26120317)

Pass 24 ran the phone test list on the emulator, including a real schema 8 → 9 upgrade (26113019 source → tip, figures identical). Fixed (all retested in pass 25, clean on the emulator):
- **Q24-1** `IntakeIcons.Info` drew a "!" (line above the dot); now an "i". The "!" shape is `IntakeIcons.Alert` (video player error).
- **Q24-2** the Meal screen stepper shows what one step is ("× ½ cup", "× 2 tbsp": `ServingDisplay.stepText`, `EntryPortion.View.stepText`) and its count uses the row's fractions ("1¼").
- **Q24-3** totals shown beside rows sum the rows as shown (each entry's kcal rounded): `MealSummary`, diary meal rows, `DayNutrition`, the DAO day and slot sums (`SUM(ROUND(kcal))`), Today's meal cards.
- **Q24-4** workout summary and history titles "Thursday, Dec 3".
- **Q24-5** the tag-tap sheet shows the check-the-label note before Log (`PromptSource.labelNote`).
- **Q24-6** allergen chips drop a term that is only a word inside a longer one (`ChipWords.distinctTerms`): "Contains whole milk".
- **Q24-7** discarding a workout with no sets asks once (Finish and Still-training dialogs).
- Model allergen claims: exact "nothing" placeholders ("none", "n/a", ...) are ignored instead of raising a "model flag: none" review (`ModelAllergenPolicy`).

Not verified: anything on a phone. Not testable on the emulator: Samsung Now Bar, the beep's sound, a real NFC tap, Add your own exercise (keyboard ANR), Improve with AI (no key), the watch.

## AI reply parsing: "answer could not be understood" on Improve with AI (branch `claude/optimistic-noether-fullk5`, no schema change)

Likely cause: structured calls capped output at twice the task's typical size (800 tokens for the video feature, which rides the daily-insight task), so a reasoning model spent the allowance thinking and returned an empty or cut-off `content`; the repair retry used the same cap and failed the same way. Now: `ChatReply` (domain) reads string/null/parts `content`, `reasoning` / `reasoning_details` fallback, `finish_reason`, refusals and errors on the choice; `ReplyRepair` also takes arrays, comments, and picks the largest valid JSON candidate; `WorkoutReplyNormalizer` coerces "3x10", "8-12", "AMRAP", null and alternate field names; structured calls get at least 2,000 output tokens (6,000 for the video call), and a cut-off or empty first reply is retried once with double the allowance instead of the repair prompt. The error now says why (`BadReason`: cut off / no text / not in the expected format). Debug builds log the first 500 characters of an unusable reply under tag `IntakeAI` (never the key; nothing in release or preview). No `reasoning` request parameter is sent (with `require_parameters` it could leave a model with no provider). Not verified: any live OpenRouter call, so which model/shape the user hit is a diagnosis from the code, not observed.

## QA pass 22 fixes (branch `claude/optimistic-noether-fullk5`, no schema change)

- **Q22-2 fling picked a row.** Cause: Compose's tap detection accepts a pointer-up as a tap without checking where it landed; a fast fling can reach the row as down + up with no move past the touch slop, so the list never scrolled and the row's `clickable` fired. Fix: `Modifier.dragSafeClickable` (`ui/components/TapGuard.kt`) drops the click if the finger ended farther than the touch slop from where it landed; used on `ExerciseRow` and its info button (picker and Exercises list). Stopping a running fling with a tap is left to the scroll container.
- **Q22-1** rest-done 3002 is now cancelled when a new rest starts (`TimerService.start`) and on `release` (finish/discard). Foreground logic untouched.
- Fractions read "½ breast", "¼ breast", "1½ breasts" (`ServingDisplay.countText`; under one is singular). Theme caption follows the selected mode.
- **Seen on the emulator (API 30, preview build):** picker with 5 x 60 ms, 5 x 150 ms and 8 x 700 ms swipes: sheet stayed open, nothing added; a 300 ms swipe scrolled the list; a plain tap added Face pull. The very fast 60 ms swipes did not scroll the list (emulator event batching). Exercises list not re-run (same row component). Not seen on a phone; rest-done 3002 clearing and fraction text not checked on the emulator (unit tests only).

## Q21-4 workout crash: startForegroundService not answered in time (branch `claude/optimistic-noether-fullk5`, no schema change)

- **Cause.** `WorkoutLiveUpdate.update` called `TimerService.hold`, which used `startForegroundService`; Android 11 kills the app unless `startForeground` follows within about 10 s. On the slow emulator the main thread is saturated by the workout screen's first composition and the service's `onStartCommand` ran 5 to 9 s after the request (seen: IntakeLive post at :18.2, service foreground at :23.6; on the crashing runs the 10 s ran out and the FATAL came about 20 to 40 s after Start). Relaunch repeated it because the launch restore asks again. Also found by reading: `hold()` returned early without `startForeground` while a rest ran, `ACTION_START` with 0 seconds and unknown actions called `stopSelf` first.
- **Fix** (`timer/TimerService.kt`, rules in `domain/task/TimerForegroundPolicy.kt` with `TimerForegroundPolicyTest`): `hold(context)` uses plain `startService` (no deadline; the app is in front when a workout starts) and falls back to `startForegroundService` only if Android refuses; it sends nothing when the service is already in the foreground. `onStartCommand` enters the foreground first for HOLD, START, restart (null intent) and unknown actions, before reading the command, with a fallback notification if building the real one throws, then stops itself afterwards when nothing is held and no rest runs. `startForeground` refusals (Android 12+) are caught and the notification posts plainly. A sticky restart that finds no workout lets go after 30 s. Release now also works when the service is up but `holding` was lost.
- **Seen on the emulator (API 30, preview build, not a phone):** Start workout and a resumed workout stay up (30+ min, no FATAL); notification 3001 ongoing with Log set, -15 s, +30 s, Skip rest all working; rest-done 3002 posted and 3001 returned to the workout text; Finish removed 3001 and the service. Before the `startService` change the same build still crashed once on a cold Start workout, which is how the cause above was found. **Not verified:** Discard (the tap missed the button), a phone, Android 12+ background start, 3002 is not cleared by Finish (left as is).

## Food logging: stepper, real serving text, one Meal/Log food flow (branch `claude/optimistic-noether-fullk5`, schema v9)

Owner feedback on the Meal and Log food screens. Schema v9: `food_log.servings` and `food_log.servingGrams` (nullable REAL, `MIGRATION_8_9`, `MigrationSchemaTest` case). They keep what one serving weighed and how many servings an entry with no grams is (menu items, recipes, plan meals); older rows read null and look as before. Serving text sources: Open Food Facts `serving_size` text and `serving_quantity` (already in `food.servingLabel` / `servingSizeGrams`), USDA household portion (`"<label> (<g> g)"` in the same columns; the bundled food_ref_v1.db portions), user-created foods (typed serving name), restaurant menus (the stated weight lives in `menu_item.description` as "162 g serving"; it was dropped at log time and is now kept in `servingGrams`). No piece count is ever invented: "1 serving (162 g)" when the label has no count.
- `domain/food/ServingDisplay.kt` (`ServingDisplay`, `MenuServing`, `ServingStep`, `EntryPortion`) with `ServingDisplayTest`: serving line, − / + steps (1 serving for serving-based foods, 0.5 for gram-based ones, below 1 serving 0.5 then 0.25, never zero). Meal rows step through `FoodLogRepository.updateQuantity` (grams) or the new `updateServings` (entries with a serving count); an entry with neither stays unsteppable.
- One row component (`ui/components/FoodItemRow.kt`) for the Meal list and the Log food results (food, menu, USDA); `QuantityStepper` under the text; tapping the figure opens the amount editor, which now shows the serving line. Food detail shows the same line.
- Log food opened from the Meal screen (`Route.LogFood.fromMeal`) shows a bottom bar "Lunch · 2 items · 820 kcal" + Done (`MealBarHost`, `MealBar`), with "Added X" and Undo; the "Logged X" snackbars stay quiet while it is up (`AppMessages.mealBarShown`). Logging from Food detail returns to Log food in that flow; Done and back return to the Meal screen.
- Allergen badges: `AllergenBadgeVisibility` (tested) hides "Fits your allergens", "No ingredient list", "Check the label" and "Checking" and the "Allergen check runs before saving." note when the profile avoids nothing (`LocalAllergenProfileEmpty`, false until the first read). Scans, Contains and May contain are untouched.
- Macro order Protein, Carbs, Fat in the Diary tiles and the You tab; `MacroRingSplit.tileNote` replaces the always-on 4/9/4 note and shows only when macro kcal and eaten differ by more than max(5%, 15 kcal).
**Not verified (needs the emulator or a phone):** the Meal row layout at large font sizes, the bar above the keyboard and the nav bar, Done and back from Log food and Food detail in the new flow, the stepper on a menu item logged before this build (it reads "1 serving" and does not step until logged again), and the badges when an allergen is added or removed while a list is open.

- **Live Update for the whole workout (branch `claude/optimistic-noether-fullk5`, no schema change).** Cause of "only during a rest": between rests the workout notification was a plain `notify()` with no foreground service, and when a rest ended `TimerService` replaced it (same id 3001) with a non-ongoing "Rest done" notification, detached the foreground state and stopped, so nothing ongoing was left (and nothing restored it). Now `TimerService` is held in the foreground for the whole session (`TimerService.hold`, started by `WorkoutLiveUpdate.update`, released by `clear` at finish or discard; type `specialUse`, because `shortService` times out after about three minutes and `health` needs sensor permissions the app lacks), a rest ending or skipped hands the slot back to the workout notification, "Rest done" has its own id 3002, and `IntakeApplication` restores the notification and service for a workout still in progress after a process restart (`restoreAtLaunch`, workout name only until the screen is opened; the service also restarts sticky). Guards unchanged (`WorkoutLiveGuard`, epoch); posts per second still only during a rest. Logic in `domain/task/WorkoutLivePresence.kt` with `WorkoutLivePresenceTest`. Rest-end sound default is now Beep (`RestSound.DEFAULT`; a stored "OFF" is kept, only a never-saved value gets the new default); the tone now plays inside the service scope so stopping the service cannot cut it. Debug and preview builds log `IntakeLive` (hasPromotableCharacteristics, canPostPromotedNotifications, posted FLAG_PROMOTED_ONGOING, no personal data); the workout screen shows a "Turn on" link to `Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS` when Android 16 reports promoted posting off. **Not verified on a device or emulator:** that Samsung's Now Bar shows it (needs the phone's per-app "Live notifications" on), the foreground start from the launch restore when the process starts in the background (falls back to a plain notification), the tone with the screen off. Found, not changed: `CookTimerService` is not declared in the manifest.

## Add exercise picker: bottom bounce and save stall (branch `claude/optimistic-noether-fullk5`, no schema change)

- Bounce at the bottom of a fast scroll (owner, Samsung, Android 16): LIKELY cause is leftover fling/scroll at the list end reaching the sheet's drag/settle and the stretch effect. Fix: `Modifier.sheetListScrollGuard()` (`ui/components/SheetScroll.kt`, rule in `domain/training/SheetScrollRule.kt`) on the exercise picker list and the other long lists inside sheets (swap, history pickers, menu sources, script import, AI model list). The rows already had stable keys and fixed-size thumbnails.
- Add new exercise froze about a second: CONFIRMED main-thread work in the save path: the workout live notification was built on the main thread when the new exercise became current, decoding its photo (`LiveExerciseImage`); now `Dispatchers.Default`. Also the library state (filter and sort of the catalog) now runs off main (`flowOn`), and `ExerciseFilter.apply` lower-cases once. Save shows a spinner and a second tap is ignored (`SubmitGate`, the form stays open until the exercise exists). Tests: `SheetAndSaveGateTest`.
- **Not verified on a device or emulator:** that the bounce is gone (the cause is not proven), that swipe-down dismiss from the top of the list still works, how long the save takes now.

- **Live Update for the whole workout (branch `claude/optimistic-noether-fullk5`, no schema change).** Cause of "only during a rest": between rests the workout notification was a plain `notify()` with no foreground service, and when a rest ended `TimerService` replaced it (same id 3001) with a non-ongoing "Rest done" notification, detached the foreground state and stopped, so nothing ongoing was left (and nothing restored it). Now `TimerService` is held in the foreground for the whole session (`TimerService.hold`, started by `WorkoutLiveUpdate.update`, released by `clear` at finish or discard; type `specialUse`, because `shortService` times out after about three minutes and `health` needs sensor permissions the app lacks), a rest ending or skipped hands the slot back to the workout notification, "Rest done" has its own id 3002, and `IntakeApplication` restores the notification and service for a workout still in progress after a process restart (`restoreAtLaunch`, workout name only until the screen is opened; the service also restarts sticky). Guards unchanged (`WorkoutLiveGuard`, epoch); posts per second still only during a rest. Logic in `domain/task/WorkoutLivePresence.kt` with `WorkoutLivePresenceTest`. Rest-end sound default is now Beep (`RestSound.DEFAULT`; a stored "OFF" is kept, only a never-saved value gets the new default); the tone now plays inside the service scope so stopping the service cannot cut it. Debug and preview builds log `IntakeLive` (hasPromotableCharacteristics, canPostPromotedNotifications, posted FLAG_PROMOTED_ONGOING, no personal data); the workout screen shows a "Turn on" link to `Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS` when Android 16 reports promoted posting off. **Not verified on a device or emulator:** that Samsung's Now Bar shows it (needs the phone's per-app "Live notifications" on), the foreground start from the launch restore when the process starts in the background (falls back to a plain notification), the tone with the screen off. Fixed: `CookTimerService` was not declared in the manifest; it is now declared with `foregroundServiceType="specialUse"` and subtype `cook_mode_step_timers`, like `TimerService`. Cook mode timers are unverified on a device (built and linted only, not run).

## QA pass 19 fixes (branch `claude/optimistic-noether-fullk5`, no schema change)

Q19-4: the weekly rate (`WeightRate.weeklyKg`, shared by Insights and Today) was already one number, but the chart line was smoothed from the first dot of the selected range, so on 1M it started on its own first dot and dropped less than the rate. `BodyRepository.observeTrend` now goes through `WeightRate.chartTrend`: seeded at least 56 days back, then cut to the range, so the line is the series the rate is the slope of. The badge stays "4-week trend" (28-day window, least squares). Q19-6: a review with nothing to change shows only Done. Q19-3: Plan header reads "Nothing planned yet." Q19-5: the worker writes `<id>.running` while a task runs; `InterruptedTaskSweeper.sweepMarkers()` settles a leftover marker at `Application.onCreate` from files alone (no WorkManager wait), and a settled task's foreground notification shows the failure, not "Starting" with Cancel. Q19-1: `SettingsUiState.loaded` is false until the settings store emits; the Room-backed parts start empty so the first emission no longer waits for the database; Settings draws no rows until then. Q19-2: `KcalFormat` caches one `NumberFormat` per thread and locale, `DateText.mediumWithWeekday` caches a formatter per locale, day cells and `CalorieCard` remember their strings (Paths are built in draw scopes and left alone). Build: versionCode and versionName come from a `ValueSource` (re-read on every build, discards a stale configuration-cache entry when the hour changes), app and wear.

**Not verified (needs the emulator or a phone):** whether the interruption is now settled within seconds of launch and whether "Starting" still flashes for a moment when WorkManager starts the rerun worker (it should show the failure text, and last only until the worker returns); that a normal export started after a relaunch is still not failed (only reasoned from `TaskMemory.live`); the Settings loading state and first-emission time on a cold launch with a large database; the chart/rate agreement on real data; that the ANRs on a 40k-row cold launch are reduced (the caches are small; unknown on a phone).

## Theme colour, Diary icon, tile kcal (branch `agent/theme-colors`, no schema change)

Owner report on build 26113000. O30-1: the macro-split control in the Diary summary card was a text pill ("Hold to show macro split") under the eaten figure and wrapped at large fonts; it is now the pie-chart icon button (`IntakeIcons.PieChart`) in the card's top-right, label "Show macro split", same hold behaviour. O30-2: tile kcal came from unrounded grams (13.4 g read "13 g, 54 kcal"); `MacroRingSplit.tileKcal` rounds the grams first (13 g = 52 kcal). New: Settings > Appearance > Theme colour (`ThemePalettes`, `ThemeColourPicker`, setting `theme_colour`, kept in step with `dynamic_color`; in the backup's portable settings). The wallpaper switch became the "Match wallpaper" swatch (Android 12+ only). A palette changes only the accent family through `MaterialTheme.intake.accent/onAccent/accentOnDark` and `primaryContainer`; `accentOnDark` is the accent as text on the dark dock (Crimson needs a lighter tone there). No hard-coded lime existed outside `Color.kt`. Semantic colours are untouched; the red `StatusPill` now carries an alert icon with its words. Coral was dropped from the list because it sat on top of the dark-theme error red. Status and navigation bar icons follow only light or dark, which a palette does not change. **Wear OS:** the phone does not sync appearance to the watch, so the watch app is unchanged and keeps its own colours. Smoke results are in `docs/QA-LOG.md` "Fixes after owner report (Nov 30)".

## Background tasks and live updates (branch `agent/background-progress`, no schema change)

- New: `domain/task/` (task model, stage plans, menu import and backup stages, notification text, progress throttle, workout live
  text, tests in `TaskLogicTest.kt`), `data/task/` (`BackgroundTaskManager`, `TaskNotifier`, the runners, input and result files,
  in-memory secrets), `work/BackgroundTaskWorker.kt`, `ui/task/TaskPermissionHost.kt`, `timer/WorkoutLiveUpdate.kt`.
- Moved onto it: menu import (link, PDF, text, nutrition menu), backup export, backup read and apply, video downloads, captions,
  AI workout draft. The inventory with what stayed and why is in `docs/FEATURES.md` section 11.
- `MenuIngestor` reports phase and counts (requests, dishes) and saves a staged import in one transaction. `BackupService` reports
  tables. `VideoDownloads` now enqueues a task and derives its state from it.
- The rest timer notification is now the workout notification: a chronometer countdown instead of a post per second, "+30 s",
  segments per exercise entry.
- Manifest: `FOREGROUND_SERVICE_DATA_SYNC`, `POST_PROMOTED_NOTIFICATIONS`, WorkManager's foreground service with type dataSync, a
  Retry receiver.
- Verified: unit tests, lint 0 errors, `MigrationSchemaTest`. See the smoke results below for what was seen on the emulator
  (Android 11). Not seen on any device: the promoted live update (Android 16), Samsung Now Bar. Not run with a real AI: the AI menu
  import and the AI workout draft were exercised only up to their failure path (no network, no key).

## Owner report fixes: repeated exercises and equipment (branch `agent/video-workout-equipment`, schema v8)

Owner tested build 26112917. Fixed: the same exercise twice in a day no longer shares sets (`set_log.programExerciseId`, `MIGRATION_7_8`, `MigrationSchemaTest` case, `WorkoutSlots`), Up next lists every entry with "Now" and a true count, the header counts per entry (`ActiveWorkoutUiStateTest`), the Up next heading uses the on-surface colour, the PR label under PREVIOUS uses the short chip wording. New: `EquipmentCheck` (domain, `EquipmentCheckTest`), My equipment as a Train row and a page (`Route.MyEquipment`, `ui/components/MyEquipment.kt`, lazy list `equipmentChecklistItems`), equipment flags with Swap / Keep it / Pick another on Make this a workout, "Not in your equipment" + Swap in the active workout. Details and what was seen: `docs/QA-LOG.md` "Fixes after owner report (Nov 29)". Verified: unit tests (0 failures), app and wear lint 0 errors, emulator smoke (phone30) of the flows above. **Not seen on a device:** any of it on a phone, the watch with a repeated exercise (shows the first entry only), resume after process death, a repeat added with Add exercise (it jumps to the existing entry), the PR label, light theme of the new rows. A long ModalBottomSheet caused emulator ANRs, so My equipment is a page; the cause is unknown.

## Video player and transcripts landed (branch `agent/integrate-video`, schema v7)

`agent/video-player` (one first-party player, `ui/screens/videos/player/`, Intake controls over YouTube IFrame or Media3, `PlayerSession`) and `agent/video-transcripts` are merged. One conflict: `VideoDetailScreen.kt`; resolved by `rememberPlayerSession(startSec = route startSec)`, so a "play from here" chip that opens `VideoDetail(videoId, startSec)` starts the new player at that second, playing. `docs/PRIVACY.md` now lists the IFrame API script from youtube.com (frame from youtube-nocookie.com), loaded only on tap of play. Verified: 2480 unit tests, 0 failures (3 skipped), MigrationSchemaTest 29 incl. 6->7, app and wear lint 0 errors, server tests. **Not seen on an emulator or device:** the new player, the chip seek, real YouTube or caption fetching. A later feature requested by the owner (not started): overlay and form-judging on video.

### Video transcripts (branch `agent/video-transcripts`)

"Get transcript" on Make this a workout fetches captions with yt-dlp (same opt-in as direct playback, no API key, on tap only), parses VTT or json3 (`domain/videos/Transcript*.kt`), drafts exercises, sets, reps, rest and first-mention times with no model (`TranscriptDrafter`), and merges with chapters (chapters win). Improve with AI now also sends the timed transcript and may return `startSec`. Schema v7 adds nullable `program_exercise.videoStartSec` (`MIGRATION_6_7`, `MigrationSchemaTest` case); saved workouts show a "play from here" chip that opens `Route.VideoDetail(videoId, startSec)`. Docs: `docs/VIDEOS.md`, `docs/PRIVACY.md`, `docs/AI-COSTS.md`, `docs/FEATURES.md`. **Not verified:** real caption fetching from YouTube (yt-dlp was not run), the screens on an emulator or a device. Verified by unit tests only.

## Design v6 landed (branch `claude/optimistic-noether-fullk5`)

All twelve design-v6 branches and `agent/qa6-perf` are merged (qa6-perf, core, nav, today, insights, train, train2, food, plan, allergens, you, wear). One textual conflict (TrainingStatsUi.kt, train2: kept train2's 50 dp buttons, dropped a duplicate import). No schema change. Nav names are Today · Food · + · Train · Insights; routes keep `Nutrition` and `Progress`.

Integration work on top of the merge: Insights Progress photos card wired; You has four Help rows (Replay the tour, Script docs, What leaves this phone, Credits and licences, the last a shared `CreditsDialog`); the onboarding extras have "Set up" buttons (finish the welcome flow, then open Settings health / sync / ai); `AllergenWarningSheet` "Find a safer swap" is wired at every call site through `LocalFindSwap` / `rememberFindSwap()` (it dismisses the sheet, logs nothing, and opens the Swap sheet; SwapSheet's own warning passes none, to avoid a loop); Log food has an All sources / Mine / Recipes / USDA / OFF filter row (client-side over the existing sections; Mine includes imported menu rows; USDA includes the offline database and the online results); Recipes has a name search (word-start ranking); Cook mode always uses the dark theme and light bar icons; Swap's nearby distances use the length unit; the Active workout set row is two lines at font scale 1.5 and up; Programs' Script help is in the top bar; Menu import has three source cards (Paste link, Choose PDF, Paste text); Train and Food segmented controls have `Role.Tab`; remaining Material icons with an `IntakeIcons` match were swapped; stock `FilterChip` and `Switch` in screens were replaced by `ChoiceChip` and `IntakeSwitch`. Only one allergen strip exists in Food (the Diary one); the "Avoiding n" header chip was never built, so nothing had to be removed.

**Not seen on the emulator or a device:** every v6 screen, in both themes, at font scale 1.5 and in landscape; the dock, Quick log sheet, week strip and month calendar; the dark Cook mode and its status-bar icons; the two-line set row; the Menu import cards; Find a safer swap; onboarding Set up. Fonts are bundled but not seen rendered. Verified by compile, unit tests (including `ThemeContrastTest`, `NavGraphGuardTest`, `MigrationSchemaTest`), app and wear lint with 0 errors, and the sync server tests.

**Known leftovers / deviations from the mockup (summary of what the groups reported):**
- Core: `tertiary` is the amber warning pair; `MacroTiles` shows the macro colour as a dot with the value in ink (carbs orange on `soft` is 2.6:1); the Segmented control scrolls instead of truncating.
- Nav: Weight and Measurements tiles both open Body metrics; the NFC tile is hidden without the hardware; `Route.NutritionMore` and `NutritionActions.onOpenMore` are dead (kept registered, unreachable).
- Today: no allergen chips on logged entries and no "More detail" link (owner decision pending).
- Train: dialogs are still stock `AlertDialog` (theme-styled); at font scale 1.5 the set grid header is hidden and the fields carry their own captions.
- Plan: Recipe Hunter is the one dark card; Menu import is restyled only as source cards plus the existing sheets.
- You/Settings: AI rows are only the features that exist; "Add an OpenRouter key" swaps in place instead of pushing a route; Weight and Measurements tiles on Insights both open Body metrics.
- Wear: the watch has its own `WatchTheme` (hex values live there, not in `ui/theme`); the phone keeps the MAY_CONTAIN refusal.
- Hard-coded colours that remain by design: `PdfReportRenderer` (a printed report, black on white) and `wear/.../WatchTheme.kt`.
- Not done: Material icons with no `IntakeIcons` match stay (food and drink category glyphs, Star, Calculate, ContentCopy, DriveFileMove, Tune, MedicalServices and others). The AI prompts in Swap and Healthier nearby still describe the radius in miles internally.

## Design v6 Phase 1 (branch `agent/design-v6-core`, not merged)

- Theme, tokens, shared components, allergen chips and the flat dock chrome now carry the "Ink and Lime" look (`docs/briefs/DESIGN-V6.md`). No screen file was edited except one added credits line in Settings. Fonts: Inter and Space Grotesk bundled in `res/font` (OFL files in `design/fonts`); Manrope and DM Sans removed, and the PDF report now uses the new faces.
- Deviations from the brief: `tertiary` is the amber warning pair (screens already use it for "over", "record", "may contain"), not the AI pair; `MacroTiles` shows the macro colour as a dot and keeps the value in ink (carbs orange on `soft` is 2.6:1). Stock Material `Switch` is ink-track with a white knob; `IntakeSwitch` adds the lime knob and screens adopt it in Phase 2.
- `FloatingPillBar` keeps its slide-to-select gesture and is flat; `PillBackdrop` is a no-op. `DockBar` and `DockFab` (centre +) exist but nothing uses them yet. Phase 1b wires them.
- Verified: compile, unit tests (including `ThemeContrastTest`), lint 0 errors. Not seen on the emulator or a device: no screen was rendered, at any font scale, in either theme.

## QA pass 6 fixes and training WP-1, 4, 6, 16 merged (branch `claude/optimistic-noether-fullk5`)

Merged in order: `agent/qa6-undo` (Q6-2, Q6-6), `agent/qa6-copy` (Q6-1, 4, 5, 7, 8, "almo" ranking), `docs/FEATURES.md`, the OpenGym gap brief, WP-16 (history editing, calendar, Still training?), WP-6 (records, 1RM formula, calculators), WP-1 and WP-4 (effort, rest and clock polish) and `design/mockup-v6` (docs and images). Training WP-1, 4, 6 and 16 are landed and **not yet seen on the emulator or a device** (unit tests only). QA-LOG items Q6-1, 2, 4, 5, 6, 7, 8, Q5a-9, Q5b-4 and the "almo" bullet say "Fixed in <hash>, needs retest". Settings registry: 132 controls, 115 stored; numbers 133 to 136 are effort, rest-end sound, rest-end flash and keep-awake; 132 is the 1RM formula. `finishSession` takes both `finishedAt` (forgotten workout) and `pausedMs` (clock pause). No schema change. Q6-3 (search ANR) is still open on `agent/qa6-perf`.

## QA pass 5b fixes merged (branch `claude/optimistic-noether-fullk5`)

- Merged qa5b-verdicts, qa5b-misc, owner-checkin and qa5b-perf (with qa5b-search). No textual conflicts. Q5b-2 to 16 and 18, Q3-1 and Q5a-9 are marked "Fixed, needs retest" in `docs/QA-LOG.md`.
- Q5b-1, Q1-3, Q5a-3, Q5a-4 are only partly fixed: the open-time allergen scan burst fell from about 85 s to about 45 s of CPU on the debug emulator, and typing still drops injected keys there. Not verified on a preview build or a device. Q5b-17 stays open.

## QA pass 5a fixes merged (branch `claude/optimistic-noether-fullk5`)

Merged agent/qa5-allergens, qa5-search, qa5-logui and qa5-polish (no textual conflicts, compile clean after each). Unit tests, app and wear lint (0 errors) and the sync server tests pass. Preview APKs are built and signed with the existing key. QA-LOG items are set to "needs retest": nothing here has been seen on the emulator or a device since the merge.

## QA pass 4 merge (branch `claude/optimistic-noether-fullk5`)

Merged `--no-ff`: qa4-backup (Q4-8, 9, 26), qa4-settings (Q4-10, 11, 13, 16, 17, 18, 20, 21, 24, 25, part of 27), qa4-progress (Q4-1, 2, 3, 4, 14, 22, 23, part of 27), qa4-targets (Q4-5, 6, 7, 12, 15, 19); last merge de5ed6e. One conflict (ProgressViewModel `recalculateTdee`: kept progress's day series, took targets' `AutoTargets.refresh()`, dropped the removed `refreshAdherence`/`refreshTargetFromTdee` calls); PrivacyScreen from targets needed the `collectAsStateWithLifecycle` import. Three targets tests had stale expectations (3,050 ml rounded base, "80 kg", 106.8 fl oz) and were corrected. Unit tests, lint (0 errors) and the sync server tests pass. Preview APKs rebuilt into `release/`. Q4-27 is partly open: Settings (d), (f), (g); Progress (a), (b), (e). **Not verified:** nothing from this round was seen on an emulator or phone; all Q4 entries need retest.

## Round 5 merge (branch `claude/optimistic-noether-fullk5`, schema v6)

Seven round-5 branches merged with `--no-ff`, in order: ripple clip fixes, Drinks, Nutrition per-meal screen and day switcher, Recipe Hunter, menu allergen evidence and nearby AI batch, body diagram / equipment / training log, Videos (yt-dlp opt-in, Media3, schema v6 `MIGRATION_5_6`).
Conflicts were only in RESUME.md, docs/TASKS.md and docs/ALLERGENS.md (kept both sides); the code merged without conflicts. Settings registry totals stay 126 controls / 109 settings (branch 6 reworded rows 42 and 43, branch 7 added id 130).
The per-branch notes below are still "branch, not pushed": they are now merged, but only compiled, unit-tested and linted except where the smoke note says otherwise. The debug APK is about 187 MB with Media3 and yt-dlp.
Emulator smoke (Android 30, software emulation, debug build; upgrade from cfcacb4 with a food and a drink logged, then `adb install -r` of the merged build): launched with the data intact and the crash log empty; Today, Nutrition with the day switcher and the per-meal screen, the new Drinks page, Train Workout (body map), an exercise with history, Videos (key prompt), Training log (empty), Recipes, Recipe Hunter (AI-off state), Eating out, Menu import, nearby search start, Settings Training with the equipment checklist and Settings Videos all opened. Screenshots: `design/r5-smoke/`. Not exercised: Shorts player, yt-dlp, downloads, any AI path, real device. The Videos copy still says "Intake never downloads a video" in several places (VideosSection, VideoDetailScreen, SettingsRegistry group note) although the opt-in downloads exist; wording to fix.

## Round 5, Drinks: wrong tea numbers and a simpler page (items 12 and 13; branch `worktree-agent-adf99e3f71c45bf4e`, not pushed)

Compiled, unit-tested and linted only; no emulator, nothing seen on a phone. No schema change (still v5).

- **Item 13.** The base "Hot Tea" row carried numbers no brew has (about 0.5 g protein, a few kcal per 100 ml); `domain/drinks/PlainBrew.kt` now swaps in the USDA brewed values for a plain tea or coffee
  whose numbers are out of range, makes its sugar/fibre/saturated fat known zeros (so "Total Sugars" is no longer "not listed"), and Customise says so. Saved My drinks built on such a base are rebuilt when Drinks opens
  (`DrinkRepository.repairCustomDrinks`). Drink tiles use the label's FDA rounding (65 vs 70 kcal). A drink's icon comes from its stored category (no cookie). A sugar teaspoon is 4.2 g.
  Tests: `CustomDrinkRegressionTest`, `PlainBrewTest`, `OwnerTeaTest`. **Not verified:** the actual base row the owner used (not available here, so the cause is the likeliest one, stated as such); the repair on a real database.
- **Item 12.** `DrinksScreen`/`DrinksViewModel` rewritten as one list (summary strip, one search, category chips as a filter, My drinks and Recent quick cards, one size sheet). New `FoodLogDao.observeRecentDrinkLogs`. Mockup: `design/mockup-r5/drinks.html` and `.png`.
  **Not verified:** the layout, the long-press, the sheet, on a device; the old "scroll to search from Log food" jump is gone (the search is at the top).
- Details: `docs/HYDRATION.md`, "Round 5 corrections".

## Round 5, Nutrition: per-meal screen, day switcher, template lookup (FEEDBACK-R5 items 9 to 11; worktree branch, not pushed)

No schema change. Not run on an emulator or a phone: only compiled, unit-tested and linted.
- **Per-meal screen** (`ui/screens/nutrition/NutritionMealScreen.kt` and `NutritionMealViewModel.kt`, route `Route.NutritionMeal(slot, epochDay)` in the Nutrition graph).
  Header with a meal dropdown, the day and an overflow (Clear meal, Save as meal template); a time pill for new entries (default now on today, the meal's usual
  time on a past day); totals card (kcal, protein/carbs/fat, `MacroSplitBar`; a macro no entry listed reads "not listed", a partly listed one "at least N g",
  `domain/nutrition/MealSummary.kt`); Foods card with − and + (portion steps 5/10/25 g, `PortionStep`), tap for the existing edit sheet, an info button to food
  detail, swipe or long-press to remove (soft delete, Undo through `FoodLogRepository.restore`), and the local allergen chip. Buttons: Add food (opens Log food
  for this meal and time, back returns here), Quick add calories (kcal only, protein/carbs/fat stored as not listed), Save as meal template, Done.
  The meal row on the Nutrition tab opens it; the row's "+" still goes straight to Log food. Today's meal cards were not changed.
  Items without a gram amount (quick adds, recipe servings) have no − and +; tap them to edit. Items sit in one `forEach` inside the Foods card (a meal is short).
- **Day switcher** (`NutritionDayBar.kt`, `NutritionHomeViewModel`, `domain/nutrition/NutritionDay.kt`): ‹ date › with a date picker and "Today". The ring, macros, nutrients,
  meals list, water and planned meal follow the day (the planned meal is the plan week that day falls in, `MealPlanRepository.observePositionOn`; `logMeal` got an `at`
  argument). Logging from a past day is stamped on that day (meal's usual time or the entered time). **Future days are blocked**: next stops at today, the picker greys
  them out, and anything asking for one is clamped to today with a short message. Day boundary is local midnight; stored values stay UTC epoch millis.
- **Template editor lookup**: empty search shows "Recent" (last-logged foods and recipes, latest first, max 8) then "All saved" (every food and recipe, alphabetical);
  no recents shows only "All saved"; typing filters both, then the offline USDA hits as before. Tests: `TemplatePickerTest`, `NutritionDayTest`, `MealSummaryTest`.
- **Unverified**: how any of this looks and feels on a device (swipe, long-press, pickers), the logged-from-meal-screen round trip through Log food, a day left open past midnight.

## Recipe Hunter, round 5 items 4 to 8 (worktree branch, not pushed, schema stays v5)

- **Cuisines:** 22 multi-select chips in a wrapping row ("Any" first: it clears the others, and choosing a specific one clears it). Chosen cuisines go into the prompt ("any one of these is fine", "Any" is dropped).
- **Layout:** `HuntSection` in `RecipeHunterScreen.kt` puts a section's note on its own line under the title (the shared `SectionLine` is untouched, so other screens are unchanged). Removed and adaptable cards show short chips (`HuntedRecipe.reasonChips`: "Contains dairy", "Under protein goal", "Over calorie cap", "Over time limit"); the body text has every full reason. The thumbnail takes space only when a picture exists and loads (an image that fails collapses its gap).
- **Reasons:** `RecipeFit.assess` returns every missed limit (`FitResult.reasons`, `issues`); `RecipeVerdict.Rejected` carries `reasons` (the old single-string constructor still works). An allergen block now also lists protein, calories and time misses. A limit missed by more than 10% still removes the recipe.
- **Burrito bowl:** `SubstitutionsTest` and `HuntedRecipeTest` cover a "Healthy Ground Beef Burrito Bowls" ingredient list: with cheddar and sour cream as toppings and numbers inside the limits it is adaptable. The one the owner saw was removed because its published protein was 32 g against a goal of 40 g, which is more than 10% under, so it is correctly "Removed" and now says both reasons. Allergen-only was not the cause.
- **Page readers:** `domain/recipe/HtmlRecipeFallbacks.kt`, after JSON-LD and microdata: WP Recipe Maker classes (ingredients, steps, nutrition, servings, time), Tasty Recipes classes, and a generic "Ingredients" heading followed by lists (at least two items). One fixture and test each in `RecipePageParserTest`; the microdata test gained an `http://schema.org` variant.
- **AI page reading:** `RecipeQuery.aiReadPages`, a switch on the form, off by default. Only a page no local reader could parse, only while the search cap has room (`AiReadBudget`, about $0.003 a page predicted, real cost counted, at most 6 pages a search). It goes through the existing `RecipeAiExtractor` (`RECIPE_TRY_AI`), so `AiAuditTest` still lists the same call sites. Lines it returns are scanned locally and the card says "Read by AI"; a clean scan gives "Check allergens" (read by AI), never "Passed", since a model can omit a line.
- **Recent searches:** `RecentHuntsStore` (own preferences file `intake_recipe_hunts`, one JSON value; **not** in the settings store the backup reads, so excluded from backups and sync; no schema change) and `domain/ai/SavedHunts.kt` (20 live entries, newest first, soft delete leaves a payload-free marker, 60 markers kept at most). Open re-judges every stored recipe locally against the current allergen profile and re-reads "Saved"; no network and no AI. "Run again" fills the form with the saved parameters and searches (costs). "Find more" on a reopened search updates that entry.
- **Roadmap:** `docs/ROADMAP-allergen-cooking.md` and a Roadmap section in `docs/TASKS.md`. Design only.
- **Not verified:** nothing seen on a device or emulator; the AI reading path and the search itself were not run against OpenRouter; the generic and card readers are tested on small invented fixtures, not real sites. Layout (wrapping headings, chips, no image gap) was not looked at, only compiled and linted.

## Round 5 items 15 to 17: body diagram, equipment, Training log (branch `worktree-agent-a96ef628ee9862072`, not pushed)

Details in `docs/WORKOUTS.md` (last section). Original front/back figure generated by `tools/musclemap/build_musclemap.py` into `MuscleGeometry.kt`; per-muscle weighted volume (`WeeklyVolume.computeMuscles`); 40 equipment items stored as a JSON set in the profile (no schema change, still v5) with requirement rules used by the generator, swap ranking and the library; welcome flow gained an Equipment step (10 steps now); Training log is a weekly session list with PR counts, the exercise page has Your history, the session summary shows every set and Repeat this workout. **Unverified:** everything is unit-tested only; no emulator or phone look at the figure, the checklist, the new onboarding step or the log. The preview PNG is rendered from the same coordinates in a browser, not from Compose. Settings registry totals are unchanged (125 / 108): items 42 and 43 were reworded, not added.

## Videos tab: layout, paging, Hide Shorts, players, downloads (FEEDBACK-R5 item 14; branch `worktree-agent-a03c7ea740999eae8`, not pushed, schema v6)

Layout: search box + overflow menu (searches left today, Downloaded videos, How Videos works, Clear cached video information), one filter row (Workouts only, Hide Shorts, Filters with a count; the sheet holds muscle group, style, duration), a compact "Saved · N" row with See all and a More like this action, then Recommended (3 rows, equal cards, 2-line titles) or results. Paging: `VideoRepository.searchPage` with `nextPageToken`, pages and tokens cached in `video_search` rows, caps of 5 pages per search and 3 per Recommended row, stop when 5 or fewer searches are left; about 101 units per uncached page. Similar-to-saved: `SavedSimilarity` (channels and title keywords).

**Schema v6 (`MIGRATION_5_6`, `MigrationSchemaTest` case added, `schemas/.../6.json`):** `video_cache.embedWidth/embedHeight` and a new `downloaded_video` table. Any other branch that also moves to v6 must renumber.

**Hide Shorts by orientation** (`ShortsRule`): vertical player (`part=player`, `maxWidth/maxHeight` sent) is a Short; #shorts/#short/#ytshorts is a backup; 60 s or less only when the size is unknown. No 3-minute rule. Shorts open in `ShortsPlayerScreen` (vertical pager through the Shorts of the list they came from); long-form stays on `VideoDetailScreen`.

**Opt-in yt-dlp downloads and direct playback** (Settings > Videos, off by default, one-time terms warning; `data/video/direct/`): youtubedl-android 0.18.1 (resolves from Maven Central through the mirror) and Media3 ExoPlayer 1.11.1 (Google Maven). The app's own debug APK is now about 186 MB: the library adds about 14 MB per ABI of native payload (55 MB for the four ABIs) and `useLegacyPackaging` stores every native library uncompressed; consider ABI splits or a flavour for release. Download to app-private storage with progress, Cancel and size; Downloaded view in the Videos tab with total storage and Delete (file, then soft-delete). Setting `videos_direct_ytdlp` is device-local (not exported). Registry/inventory now 126 controls (id 130).

**Not verified (no device or emulator):** the Compose layout and scroll-triggered loading; real `nextPageToken` paging; whether YouTube returns a taller-than-wide player size for Shorts; yt-dlp actually starting, resolving a stream, downloading and cancelling on a phone (it was only compiled, linted and packaged); ExoPlayer playback of a stream or file; the Shorts pager. A download stops if Android ends the app process (no foreground service). Quality is limited to single-file formats (often 360p) because ffmpeg is not bundled.

## Round 4 merge and emulator smoke (branch `claude/optimistic-noether-fullk5`, schema v5)

Six `--no-ff` merges on this branch: navigation transitions, Progress charts, drinks (schema v5, `MIGRATION_4_5`), recipes in Log food / Cook / meal templates, Recipe Hunter substitutions, and nearby menus (last; only `RESUME.md` conflicted, both sides kept). Verified at the last merge: `:app:compileDebugKotlin :app:testDebugUnitTest :app:lintDebug :wearprotocol:test :wear:lintDebug` all pass (app 1908 tests, 3 skipped, 0 failed; wearprotocol 14; app lint 0 errors, wear lint 0 errors).

**Seen on the Android 11 emulator (software rendering, so slow):** upgrade from the bc8e5e4 debug build (a quick-add food and 8 fl oz of water logged) to the merged debug build with `adb install -r`: data kept, `user_version` 5, no crash. Back animation, captured with screenrecord at 30x animator scale (`design/r3-smoke/r4-back-anim-*.png`): the leaving screen stays on top and slides right while the screen beneath is revealed. Progress: weight chart has y-axis labels (178, 180, 182 lb) and a long press-and-drag shows the scrub tooltip with date, weight and source (`r4-progress-*.png`, 14 weigh-ins seeded into the emulator DB). Today shows the Water (hydration) card with the logged drink; Nutrition tab has a Drinks meal slot and no Drinks entry under More; Log food has the Drinks chip and a saved recipe in search; Drinks > Customise opens. Recipe screen: Cook beside Log when the recipe has steps (it is hidden without steps); Cook mode shows the ingredient checklist. Meal templates: the editor and the Shopping list open. Recipe Hunter opens with no key and shows the gate with "Set up AI tools". Eating out: Settings shows "Eat out nearby: how far" (10 / 15 min, Walk / Drive); the nearby card has "Use AI to find menus I can't"; tapping search with location denied returns to the idle card with no message, with location allowed the emulator has no network and shows "Could not reach the map service". No entries for `com.zeroindex.intake` in the crash log.

**Still needs a phone:** the real back/push feel at 60 fps, predictive back; Overpass and chain-page results with a real position and network; the OpenRouter paths (menu AI, Recipe Hunter search); real PDFs through `PdfRenderer`; Health Connect; the watch pair. A recipe with no listed calories still logs as "kcal not listed" (not changed). Denying location gives no explanation text, only the idle card (worth a look).

## Navigation transitions (FEEDBACK-R4 item 8, branch `worktree-agent-acb080647531a0b9a`)

- Push and back are now mirrors in `ui/navigation/NavTransitions.kt` (`NavSpecs`, 300 ms FastOutSlowIn both ways; the screen underneath moves a quarter width left and dims to 0.85). Tab switches cross-fade in 150 ms. Predictive back uses the same back motion via `predictivePopEnterTransition`/`predictivePopExitTransition`. Checked by `NavTransitionsTest`. Not seen on a device; the owner's phone is the test.

## Progress charts: weight trend and scrubbing (FEEDBACK-R4 items 4 and 5; branch `worktree-agent-a7ca2649551f0d88b`, not pushed)

What was off, found by reading the code and pinned with tests in `domain/charts/ChartMathTest.kt` (the owner's actual data was not available):
- **The trend lagged months behind the dots.** `WeightTrend.smooth` steps the average once per weigh-in, whatever the gap. After 20 daily weigh-ins near
  100 kg and a 150-day silence, two readings near 95 kg moved the trend only to about 99.5. That is the owner's "cluster, flat line, two points at the
  edge", and it also understated "−0.2 lb/week". `WeightTrend.smoothByTime` now makes alpha the pull of one day (after g days it is 1 − 0.9^g); with a
  weigh-in every day it equals the old result exactly. Only the Progress chart uses it (`BodyRepository.observeTrend`); the TDEE and coach code still call `smooth`.
- **The trend line was drawn straight across the gap.** It now breaks at more than 14 days (`ChartMath.runs`) and a faint dashed bridge joins the runs.
- **Dots and trend were on different time bases.** Dots used the real instant, the trend used day index × 86 400 000 (UTC midnight), so it sat up to
  half a day off in US zones. Both are real instants now (`ChartMath.localDayStartMillis`). Axis is by date, not index (it already was).
- **The headline "195.0" was the latest raw weigh-in, labelled "raw weigh-ins".** It now says "latest weigh-in, <date>" and a "Trend X" line sits under it.
- **No y-axis labels.** Gridlines now fall on round values with labels in the display unit (`ChartMath.niceTicks`).
- Checked and fine: kg to lb uses 0.45359237 and displays after a single rounding (tested over 1000.0 to 4000.0 in 0.1 lb steps, and a test shows why
  rounding the kilograms first would shift 195.0 to 195.1); day bucketing uses the clock's zone, not UTC (tested).
- **Not changed, only noted:** `WeighInDedupe` keeps the earliest of two readings inside 10 minutes, with no preference for a source, and a second
  app that stamps the same weigh-in more than 10 minutes apart would show as two points (both are then averaged into one day for the trend). Which app
  wrote a row is not stored (only `HEALTH_CONNECT` or `MANUAL`), so the tooltip says "Health Connect", not the app name; adding it needs a v5 migration.

Scrubbing (`TrendLineChart` in `ui/components/Charts.kt`, used by weight, sleep, steps, resting HR, the measurement lines and the 1RM chart): press and
drag sideways to get a guide line, the nearest dot enlarged and a tooltip (date, value and unit, source). The gesture claims only a horizontal move
(`awaitHorizontalTouchSlopOrCancellation`), so a vertical drag still scrolls the page. A haptic tick (`TextHandleMove`) fires when the nearest point
changes. Nearest-point maths is `ChartMath.nearestIndex`. Not seen on a phone or an emulator: gesture feel, haptics and tooltip placement are unverified.
The Overlay chart (bars plus line) and the calorie bars have no scrubbing.

## Drinks: no meal, off the Nutrition tab, custom drinks (round 4 items 7, 9, 10)

Worktree branch, compiled, linted and unit-tested only; nothing was run on an emulator or a phone.

- **Item 7, root cause.** `DrinkRepository.log` defaulted its slot to `slotAt(at)`, which is `TemplateLink.slotFor(time of day)`, and
  `logOfType` (Today's water card, the watch, quick sizes) always used it. Food detail did the same when opened with no meal (it is opened from
  Drinks with none). So a 12:30 coffee from Drinks was a Lunch row. Now those paths write `MealSlot.DRINKS` and Food detail picks it for a drink with
  no meal given. Logging from a meal's Log food still passes that meal and stays in it. `MealSlot` is stored by name in a TEXT column, so the new value
  needed **no schema change**; existing rows keep their slot. Today lists the four meals and a "Drinks" card only once it has an entry (its row opens
  Drinks, not Log food). The day's kcal and sugar still sum over every row. Meal pickers use `MealSlot.MEALS`; the move/copy sheet also offers Drinks.
- **Item 9.** The Drinks row is gone from the Nutrition meals card and from Nutrition > More (and `NutritionActions.onOpenDrinks`). Drinks is reached from
  Today's water/drinks card and from a "Drinks" chip next to Mine and Quick add in Log food. Nothing else in Log food changed.
- **Item 10.** `domain/drinks/CustomDrink.kt` holds the maths (add-in list, volume, per-100 ml, caffeine and strength after dilution, allergen union);
  `data/repository/CustomDrinkFood.kt` turns a draft into a food row; `ui/screens/drinks/CustomDrinkScreen.kt` and `CustomDrinkViewModel` are the screen
  (`Route.CustomDrink`, root). A saved "My drink" is a food row with `customDrink` (recipe JSON) set and its nutrition per 100 ml, so it shows in Drinks
  (a "My drinks" section on top, with Edit and Delete) and in the drinks search. **Schema v5** (`MIGRATION_4_5`, `MigrationSchemaTest` case).
  Built-in add-in values are USDA FoodData Central reference figures typed into the catalog, not looked up in the bundled database at run time; any food from
  the search (the person's own or the bundled USDA file) can also be an add-in.
- **Not verified:** any of the screens on an emulator or phone; the layout of the My drinks section and the scroll index on the Drinks page; the
  watch path (it goes through `logOfType`, covered only by the source guard and `DrinkLoggerTest`); the effect on an install upgraded from v4 (covered by the
  migration test only). Another branch that also bumps the schema to 5 will conflict with `MIGRATION_4_5`; renumber one of them.

## Round 4, items 6, 11 and 14 (branch `worktree-agent-aa92edb758b4dbe50`)

Built on `claude/optimistic-noether-fullk5` at bc8e5e4 (merged in first). No schema change (no MIGRATION_4_5): everything uses the
existing tables; the one new DAO query (`FoodLogDao.observeRecentPrepared`) is a read.

- **Item 6, recipes in Log food.** `RecipeSearchViewModel` (own view model, so `AddFoodViewModel` is untouched) feeds three places in
  `LogFoodScreen`: a "Recipes (saved on this phone)" section in search results, "Recipe" rows in Mine, and "Recent recipes" with Recent.
  Ranking and recents are pure (`RecipeSearch`, `RecipeSearchTest`). A row shows per-serving kcal and protein or "not listed". The "+" logs one
  serving through `RecipeLogger.logServings` (the recipe screen's `logServing` now delegates to it): unknown protein, carbs or fat stay
  unlisted, and the local allergen scan runs first (`RecipeLogger.scan`, over every ingredient line); a match waits behind the warning sheet.
  A recipe with no calorie figure cannot be logged from search (it says to open it in Recipes). Recents come from logged rows with no food
  behind them, matched to recipes by name, so a quick add with the same name counts.
- **Item 14, Cook.** Cook mode already existed (timers, wake lock, big controls) but only the Plan screen opened it. There is now a **Cook** button
  beside "Log a serving" on the recipe screen (shown when the recipe has steps). Cook mode got a checklist at the top (ticks, group headers,
  hide/show) scaled by a servings stepper (`IngredientScaling`, `IngredientScalingTest`), and "Done cooking" on the last step offers "Log a
  serving" (slot picker, allergen scan, Undo). Timers (`CookSteps.durations`, "1-2 hrs" and "10 minutes" tests added) and the notification
  service were already there and are unchanged.
- **Item 11, templates without a plan.** `MealTemplateEditorScreen` makes and edits templates (name, then foods, USDA database foods and
  recipes with amounts); Meal templates has "New meal template", Edit, and a confirmed soft delete; Log to a chosen slot and the optional NFC
  tag are as before. A recipe goes in as a 100 g "1 serving" food (`RecipeFood`), unknown figures stay unlisted. `saveSlotAsTemplate` now
  carries a logged meal's unlisted figures into the template's foods (before, an unknown protein became 0 g). "Meal prep" wording is "meal
  template" on Today, Meal templates, More, Swap and Privacy. **Shopping list** (Nutrition, More): `StandaloneShopping` builds a list from
  chosen recipes and templates with the plan list's own quantity adding; ticks and picks live in saved UI state only, not the database.
  Audit of what needs a plan: `docs/MEAL-PLAN.md`, last section.

Not verified: none of this has been run on a phone or an emulator. Unit tests and lint only. Not seen: the Log food rows and sheets, the editor
and its search, cook mode's checklist and Done dialog, the shopping list screen. The shopping list does not survive leaving the app for long
(process death keeps it through saved state; clearing the app does not). Recipe foods made for templates appear in Mine and search like the
prepared-meal foods `saveSlotAsTemplate` always made. Wear's "Saved meals" label is unchanged.

## Recipe Hunter: Could be adapted, Saved badge, images (agent F, round 4 items 12, 13, 15; not pushed)

- Item 12: `domain/allergen/Substitutions.kt` (rules in docs/ALLERGENS.md) plus a "Could be adapted" section and "Save adapted copy". Recipe Hunter now scans the
  title with the free-text rules and the lines strictly, so "Vegan Mac and Cheese" with clean lines stays in the main results. No schema change.
- Item 13: "Saved" chip on cards, matched by URL (`HuntKeys.urlKey`) against My recipes when results load.
- Item 15: `RecipeImages` (og:image, twitter:image, first large img) behind the JSON-LD image (string, array, ImageObject, @graph reference); thumbnail on the card, saved with the recipe.
- Existing matcher gap, NOT changed (outside this task): an ingredient line "non-dairy milk" scans CONTAINS (milk), while "vegan", "oat", "dairy-free <x>" lines scan check-the-label. Titles like "Vegan Mac and Cheese" are already check-the-label. A one-rule fix in `AllergenMatcher` (treat "non-dairy" before a keyword as NON_DAIRY check-the-label, when claims apply) is proposed; the owner of the matcher should decide.
- Not verified: on a phone or emulator; real pages; the swaps are text rules, so odd ingredient wording can be missed (it then refuses, the safe side). Step text of an adapted copy is the original's.

## Round 4, items 1 to 3: nearby finder, nutrition-menu AI offer, OSU PDF (branch `worktree-agent-a3df9485fbad45854`)

**Item 3, the OSU McDonald's PDF.** The text is selectable (26 pages, 463 items). `NutritionTableParser` read lines and could not use it:
the column headings are rotated (no heading line), every gram column is followed by a "% Daily Value" column (21 numbers a row, not 12),
and a name wraps over up to seven lines centred on the numbers, mixed with "9.7 oz" and "(274 g)". New `domain/menu/PositionedNutritionTable.kt`
reads by word position: number runs give the columns, the rotated headings name them, name lines go to the nearest row, section headings
are kept. All 463 rows of the file read with none skipped (checked offline with `pdftotext -bbox` words fed to it). `MenuIngestor` runs both readers
and keeps the one with more rows. A table with no allergen column gives `allergensStated = false`: its items are at best "check the label", never
"no allergens listed". Fixture: page 1 words in `test/resources/menu/mcdonalds-usa-nutrition-page1-fragments.tsv`; values asserted were read off the PDF.

**Item 2.** The nutrition follow-up card shows "Read it with AI" (tap only, key needed, says what is sent and that it is billed on the person's key) when the phone's reader finds no table in a chosen PDF or a linked PDF. It reuses the AI menu path and merges through `MenuNutritionMerge` as before.

**Item 1, nearby rebuilt.** Radius is now a travel time (Settings > Nutrition, one registry row `eatOutRadius`, stored as `eat_out_minutes` 10/15 and
`eat_out_travel` walk/drive, default 10 min drive; the old `eat_out_radius_mi` is read once to migrate). Search: Overpass (one request, honest User-Agent, no key) ->
nearest first, one row per chain -> per restaurant, two at a time (max 30): saved source, bundled chain table (`assets/nearby_chains.json`), the restaurant's website links
(`MenuLinkScorer`), then AI only if the card switch is on (nutrition page address with web search, else labelled estimates; max 6 lookups). Every menu goes through the normal menu import
and is saved as a source. The live list shows each row's state; picks join the list as each menu arrives; Stop works at any point. If the map service fails the card offers "Search with AI instead" (a tap).
A zip code still uses the old AI search. Pure parts are in `domain/nearby/` with `NearbyDomainTest` (radius, Overpass JSON fixture, chain match, link scoring, saved-source match, pipeline).
Chain table status: see below. Docs: PRIVACY.md (3 new rows), AI-COSTS.md (row 11), SETTINGS-INVENTORY.md row 18.

**Not verified.** Overpass could not be reached from the cloud container (the proxy closed the connection), so the live request and answer shape are
written to the documented API and tested on a hand-made fixture only. The OSU PDF was parsed from word boxes made by poppler, not from Android's `PdfRenderer`
(its fragment shapes are not seen on a device; the reader assumes word or line fragments with boxes). Chain pages: many are script-driven pages and may need AI; the table was
checked from a cloud container only. Nothing was run on an emulator or phone.

## Merge of three agent branches (branch `claude/optimistic-noether-fullk5`)

Merged with `--no-ff`, one at a time, each followed by compile and the unit tests: recipe nutrition (`worktree-agent-a2198826f8ff9a2b4`), Recipe
Hunter list pages and Find more (`worktree-agent-a413caf0d3be660a6`), eating-out healthier nearby and Choose anyway
(`worktree-agent-a4d8ea88c7c1d444a`). Only RESUME.md and docs/AI-COSTS.md conflicted (kept both sides). No code conflicts; the nearby/menu work did
not touch the menu scanner or MenuLogRepository, so the allergen-chart reader and MenuItemMatcher are unchanged. Duplicate in-screen headings removed
from the Recipes and Eating out hubs, Your plan, What leaves this phone, Log weight, the Recipe editor and the not-found Food screen (subtitles kept).
PRIVACY.md now lists the Recipe Hunter page fetch. Seen on the debug build on the emulator (screens in `design/r3-smoke/merge-*.png`): Today,
Nutrition, More, Eating out with the healthier-nearby block (no imported menus, AI not set up), Recipes, Recipe Hunter (AI not set up), the recipe editor, a
hand-made recipe showing "Nutrition: not listed", Menu import. Not seen: Recipe Hunter and nearby searches with a key, Choose anyway, shopping totals,
any of it on a phone.

## Recipe nutrition and shopping amounts (branch `worktree-agent-a2198826f8ff9a2b4`)

Root cause of "0 g protein, 0 g carbs, 444 kcal": the page's JSON-LD gives only `"calories":"444 calories"`; the parser correctly left the macros
null, but the recipe screen, the import preview and "Log a serving" turned null into 0. Now: unknown shows "not listed"; a log row for an unknown
macro stores 0 plus `protein`/`carbs`/`fat` in `unlistedNutrients` (no migration; `CoreMacro`); the schema.org parser also reads
`@id`-referenced and array nutrition, "12g"/"12 grams"/"1,200"/"3,5 g" strings, and prefers kcal over kJ. Missing macros are estimated offline from the
ingredient lines against the bundled USDA file and shown as "Estimated from ingredients" with per-line matches behind a tap. Shopping list:
quantities are summed per item across the week's recipes by the same line reader. Not verified on a device or emulator. Corrections to
the estimate's matches last only while the recipe screen is open. The plan stores no servings, so shopping amounts use each recipe as written.

## Find nearby, two modes (branch `worktree-agent-a4d8ea88c7c1d444a`)

One finder (`PlanBFinder.search`, `NearbyMode`) with two rankings in `domain/swap/NearbyRanking.kt`. Swap ranks by closeness to the planned meal's calories and protein (deltas shown as chips); Eating out has a new "Find healthier options nearby" button (`ui/screens/hub/HealthierNearby.kt`) that shows imported menus and saved options first (no AI), then an optional AI search on tap, ranked by a healthier score with a short reason. No schema change; no new AI feature. Compiled, unit-tested and linted only; not seen on an emulator or a device.

**Nearby follow-up.** The AI prompt (both modes) now sends allergens and the profile notes, asks for 8 to 15 options across many restaurants with the usual modifications, and "Search again for more" sends what is shown so results add rather than repeat. Orders and modification notes are read as free text, so "Whopper without cheese" is not a cheese hit (shown as "Check with the restaurant" when that was the only finding). "Choose anyway" on blocked options (Swap, Eating out nearby, imported menus) opens a warning dialog and logs with "Logged despite: dairy" on the entry's name and serving label; no schema change. Unit-tested and linted only. Imported menu items stored as CONTAINS at import time are still excluded from the healthier and swap menu lists (the stored status is not re-derived).

## Round 3 (phone feedback), branch `claude/optimistic-noether-fullk5`

Head `06871e3`. What the owner sent from the phone is in `docs/FEEDBACK-R3.md` and `docs/R3-BACKLOG.md` (the status section
at the top lists what is done and what is left). Verified: 1599 unit tests and 0 lint errors (app and wear).

- **Recipe Hunter yields 10 to 20 results (branch `worktree-agent-a413caf0d3be660a6`).** Old loop: target 5, 3 rounds, the model searched, fetched and copied full recipes in one reply capped at 6,000 tokens, so about one recipe a round came back (the owner saw "3 kept of 3 reviewed" for $0.098). Now the model returns only page addresses (10 a round, 2 searches); the app fetches and reads each page (`RecipePageParser`, 4 at a time), checks allergens and the page's published protein, kcal and time locally, and loops until 12 are kept, 4 rounds or the $0.08 cap. "Find more" (a tap) continues with exclusions. Close matches (within 10%), "Nutrition not stated on the page" and "Could not check" groups; a legend explains Check the label and Check allergens. Rules and tests: `domain/ai/HuntRules.kt`, `HuntRulesTest`. Unit-tested only; no live AI call and not seen on a device or emulator. Pages that need JavaScript or have no recipe data land in "Could not check".
- **Menu import download checks (partial; McDonald's Ireland PDF).** A link now fails clearly when the site answers 401, 403 or 429, or sends HTML where a PDF was expected (`domain/menu/DownloadClassifier.kt`, `Fetched.Refused`): "<host> refused the download (HTTP 403). Open the link in your browser, save the PDF, then choose it with 'Choose a PDF'", with a Choose a PDF button on the error card. The PDF marker is looked for in the first 1 KB. The menu screen shows one error card (not two) and no second "Menu import" heading. The client still sends the honest User-Agent. The McDonald's file itself is an allergen chart with no nutrition values and our PDF parser reads it; see docs/TASKS.md. Unit-tested; not seen on a device.
- **Allergen charts (McDonald's Ireland PDF).** That file is an allergen chart (tick glyphs in a grid, no calories or macros), so there is no nutrition table to read. `domain/menu/AllergenChartParser.kt` reads such charts from positioned text (PdfRenderer fragments, Android 15+): the 19 allergen columns are matched to the headings by a regular grid, a tick is Contains and an asterisk May contain, Vegetarian/VE is a tag, a blank cell never clears anything (every item is at best "check the label"), no kcal or macros are invented. On the real file: 156 items, 411 marks, 0 skipped tables (JVM test on positioned words from `pdftotext -bbox`; PdfRenderer's own fragments for the tick glyph are not seen on a device). After saving a chart the screen asks for the nutrition menu (Choose a PDF, Paste a link, Skip; skip is stored per source in a device-local setting, and the row keeps an Add nutrition menu action). `MenuItemMatcher` + `MenuNutritionMerge` merge the two files: nutrition from the nutrition file, allergens the union, harder verdict wins, "Matched N of M items". A weekly refresh of the chart keeps the nutrition. The AI PDF path now shows the real failed request's message instead of "No menu items", and its prompt forbids inventing nutrition. **Root cause of "page list could not be found":** `PdfDocument.valueAt` read a reference with the backslash-G regex anchor plus `find(start)`. Android's regex engine anchors that at the start of the text, the JVM at `start`, so on a phone every `15 0 R` came back as `15` and the catalog's /Pages was never found, while every JVM test passed. Reproduced by running the compiled parser on the Android 11 emulator (d8 + app_process): failed before, `pages=2` after. Fixed with `Regex.matchAt`; a test now bans that anchor in main sources. It only showed on the AI path, because the phone's own PdfRenderer text path never calls our parser.
- **Launch crash after updating a preview (fixed).** Version 3 had been edited in place (`deloadEveryWeeks`, `activeKcalDay`, and others earlier) after preview builds had already created a v3 file on the phone, so the next build died on open with Room's "cannot verify the data integrity" on every launch. Reproduced on the emulator (preview from 9344e7f, then the head build); upgrades from 06871e3 never crashed. The database is now version 4: `MIGRATION_3_4` (`migrateRepair_3_4`) replays the structural half of 2 -> 3 and skips what the file already has. `MigrationSchemaTest` covers an older v3 file, a current one and a repeat run. **Rule from now on: a preview APK counts as shipped, so schema changes after one went out need a new version, never an edit to the last one.** WearBridge feeds and PhoneWearListener requests also catch and log failures now. Confirmed on the emulator (upgrade and fresh install); not on the owner's phone.
- **Ring percentages.** Labels were centred at a fixed radius, so wide ones overlapped the ring. `domain/nutrition/RingLabelLayout.kt` places each measured label 6 dp outside the ring and nudges it outward if two touch; the ring's box is wider. Unit-tested; seen on the emulator with a held press (`design/r3-smoke/nutrition-v3-held-fixed.png`), not on a phone.
- **Quick add limits.** A typed value such as 348416 g of protein was saved. Per-entry limits now live in `domain/nutrition/QuickAddLimits.kt` (kcal 5000, protein/carbs/fat 500 g, fibre/sugar 300 g, sodium 20000 mg): the form shows an inline error and disables Log it, the save path refuses, and the watch's calorie request is refused with a message. Unit-tested; not seen on a device.
- **AI.** The real cause of "No provider for this model meets your privacy setting" was `temperature` sent together with
  `require_parameters` to models whose providers do not accept it. Fixed. Added a fallback to the other compatible models
  and a clearer message.
- **Photo estimate.** Asks up to three short questions with choices when it is unsure. No questions when it is confident.
- **Health Connect.** Allow all button; permission for older history; weigh-ins read back a year; Activity card on Today;
  sleep, steps and resting HR charts on Progress; sleep no longer counted twice. Schema `migrateHealthActive_2_3`.
- **Reminders.** Workout, meals, water and progress photo notifications (settings 122 to 129).
- **Tour.** Waits for scrolling to settle before moving the highlight.
- **Recipe import.** Reads recipe data wrapped in CDATA; strips tracking parameters (`utm_*`) before fetching.
- **Food.** Servings read as "1 serving (43 g)" style. Macro split bar on the food page, Today's meals and the Nutrition
  dashboard.
- **Restaurant menus.** In Swap and in Log food. Nutrition PDFs are read on the phone on Android 15 and newer; older phones use AI.
- **Nutrition tab v3** (`design/mockup-r3/nutrition-tab-v3.html`, option 1 "Day at a glance"). The root is now: compact
  "Avoiding: ... >" chip; one overview card (124 dp calorie ring, "N kcal left", "of X kcal", "N eaten"; Protein, Carbs and
  Fat cards with grams, target, bar and kcal; Fibre, Sat fat, Sugar and Sodium or Salt in a 2x2 grid, "not listed" never 0;
  "More nutrients" holding the reference-limit note); a Meals card (Breakfast, Lunch, Dinner, Snacks, Drinks, each with
  an icon tile, foods and kcal, a mini macro bar, a "+" to Log food for that slot, "Planned: ... Log it / Swap" for the
  planned meal when the slot is empty); and a "More: plan, recipes, eating out, nutrients" row to the new pushed
  `Route.NutritionMore` (Plan, Recipes, Meals, Eating out, Drinks). Holding the round pie button on the card draws the
  eaten arc as protein, carbs and fat segments with each percentage just outside the ring, and adds "P% of kcal" to the
  macro cards. Pure maths: `domain/nutrition/MacroSplit.kt` `MacroRingSplit` (9 tests). No schema change. The old Search,
  Scan, Photo tiles, planned-meal card, Drinks card and the four-section switch were removed from the root; Search, Scan
  and Photo are reached from each meal's "+" (Log food). Tapping a meal row opens Log food for that slot (there is no
  per-slot screen; entries are edited from Today). Verified: 1608 unit tests, 0 lint errors.
  Seen on the emulator (debug build): chip, ring, cards, grid, meal rows with mini bars, "Nothing yet", Drinks row,
  the held state (ring segments 26/48/26 with labels, "% of kcal" on the cards) and the More screen; screenshots
  `design/r3-smoke/nutrition-v3-*.png`. Not seen on the emulator: the "Planned: ... Log it / Swap" row (no plan loaded),
  the haptic, the held press with a finger on a phone, the Salt setting. Not on a phone at all yet.
- **Earlier round-3 items** are listed in `docs/FEEDBACK-R3.md`.

**Seen on an emulator** (Android 11 image, software emulation; see `docs/HANDOFF.md` section 4), debug build: setup skipped,
then Today, Nutrition, Train, Progress, You and Settings opened; the Reminders group and the Health Connect group opened;
Log food search for "cheddar" returned USDA results with the allergen chip. No crash and no "not responding" kill in logcat.
The Health Connect group says "Health Connect needs an update" on this image, so its switches were not seen. Screenshots:
`design/r3-smoke/`. Not seen: the tour, the photo estimate questions, the food page macro bar, reminders firing.

**Not seen anywhere yet:** nothing in round 3 has run on a physical phone. The Health Connect data, reminders, the photo
questions, the PDF reader and the video playback are unit-tested or compiled only.

## Option A parts 2 and 3, and the first emulator pass (branch `claude/optimistic-noether-fullk5`)

Both WIP branches (`agent/nutrition-wip`, `agent/train-wip`) are merged and finished. Verified on the merged result:
1440 unit tests, 0 lint errors (app and wear), `MigrationSchemaTest`, and the sync server tests.

- **Nutrition (part 2).** New Nutrition home (allergen strip, Search/Scan/Photo, today's planned meal, dashboard, Drinks row,
  Plan/Recipes/Meals/Eating out); Log food is a full screen with Search, Scan, Photo, Mine and Quick add; Food detail with the
  Nutrition Facts label; Drinks from the food database with one log flow (`DrinkLogger`); the Swap sheet replaces Plan B.
  Removed: the old Food hub, `Route.PlanB`, `Route.MyFoods`. No schema change beyond `migrateDrinks_2_3` and
  `migrateNutrientsListed_2_3`.
- **Train and Videos (part 3).** Train home with Workout, Exercises and Videos; Programs area; rebuilt active workout (previous
  sets, rest strip, plate line, swap, live PR, minimised session bar); post-workout summary; Videos with the user's YouTube key,
  cache and purge, paste-a-link without a key, the iframe player, and Make this a workout. Weighted muscles use the **fallback**
  (main 1.0, helpers 0.5); there is no `exercise_muscle` table. No schema change beyond `migrateTraining_2_3`.
- **Not built, from the briefs:** micronutrient totals (foods only store macros, fibre, sugar, sodium and saturated fat); a nutrition
  label photo for Open Food Facts; the extra USDA portions in Log food; a separate muscle volume page with a week picker;
  player fullscreen; a "last result" column in Exercises.

**Seen on an emulator** (Android 11 image, software emulation, so slow; see `docs/HANDOFF.md` section 4). Walked: all nine
onboarding steps, the Today tour, Today, Nutrition home, Log food (search, scan permission, photo off state, quick add), Food
detail and logging, the allergen block and "Log anyway" confirmation for a dairy food, Drinks and a drink log, the Swap sheet,
Train (all three sections), the program generator, an empty workout from start to summary, Programs, Progress, You, every
Settings group, Allergens, the weekly check-in and Profile. Fixed from that pass:

- Crash when the Today tour was skipped or finished (`Tour.kt` measured a child that was gone).
- Freeze opening the exercise picker and the Exercises tab: every catalog row was composed inside one list item. They are lazy
  rows now (`exerciseRows`); the photo index loads off the main thread; a catalog id is hashed once.
- Freeze while typing a food search: ranking ran on the main thread and re-tokenised names inside the sort. Allergen matching
  for rows also moved off the main thread.
- Search results stayed scrolled to the bottom when results arrived above the Open Food Facts section.
- Summary and Make-a-workout bottom buttons sat under the system navigation bar.
- lb users got a 44.1 lb bar and kg plates; defaults now follow the weight unit (`PlateDefaults`).
- Next up showed water in ml whatever the unit; Drinks listed Sparkling water before Water; Progress repeated its title and
  had three Log weight buttons; "1 sets"; "1 1 slice"; the generated program's Save button was under a very long preview.

**Not seen anywhere:** Android 12+ behaviour (pill blur, predictive back), a real camera or barcode, YouTube playback and search
(no key, no network from the emulator), AI calls, Health Connect, the watch app, sync, light/dark theme switching, tablets.

## Option A part 1 (branch `worktree-agent-ad4c01822a3a47d62`)

Built from `docs/IA-v5.md` (section 9 wins), `docs/SETTINGS-INVENTORY.md` and `design/mockup-v5/option-a.html`.

- **Shell.** Pill has four tabs (Today, Nutrition, Train, Progress); More is gone. `ShellPolicy` (pure) decides pill and avatar
  visibility, the avatar target (`Route.You`) and back on a root. Every tab root is `TabRootScreen` (top bar with title and avatar,
  bottom padding = `PillHeight` + navigation inset); every pushed screen is `PushedScreen` (`IntakeTopBar` with back arrow, no pill);
  cook mode, active workout and the welcome flow are `FullScreenTask`. The pill hides on pushed screens (`Motion.pillExit`, instant
  with reduce motion). Pushes slide horizontally (300 ms, 250 ms back, underneath screen moves a quarter, no scale, no fade); tabs
  cross-fade 150 ms; reduce motion is a 100 ms cross-fade. The status-bar scrim is gone: the top bar owns the top inset.
  Shared screens are registered once at the root of `IntakeNavHost`; `NavGraphGuardTest` enforces that.
- **Today.** Calorie ring with kcal left, eaten and target; protein, fat and carbs always visible; Log food, Scan and Photo; Next up
  (the active plan's main recipe for this week with Swap and Log it, the coach's one thing, the next workout); Water (drinks with a
  minus and a plus, "Log a different drink"); Weight tile; Meals; the monthly export reminder. Card switches are in Settings.
- **You.** Header (name from `profile_display_name`), read-only Goals and plan with Change per row, Progress photos (timeline, add from
  camera or gallery, Compare with a draggable divider), Help (opens Settings > About and help). Gear opens Settings.
- **Settings.** Home with search plus 12 group pages. The registry (`SettingsRegistry`) holds the 113 inventory controls; `SettingControl`
  renders each by id. Old option UIs were removed from Today, the hydration sheet, Profile, Your plan, the coach gear, the AI screen, Food
  database and Health Connect.
- **Sync and export.** The remote WebDAV, SFTP and SMB backup, its worker, scheduler, transports, UI, jsch and smbj and their ProGuard rules are
  removed; `BackupCredentialStore.clearDestinationSecrets` runs on launch and `nightly-backup` is cancelled. See `docs/SYNC-EXPORT.md`.
- **Merged.** `WeeklyCheckInScreen` (summary, chips, suggestions, Export or Print PDF) replaces the weekly report and the check-in.
  `AllergensScreen` replaces Allergens hub, My allergens and Allergen reference.
- **Schema v3 only.** `migrateProgressPhotos_2_3` adds `progress_photo` (metadata; synced and exported as metadata only, files never).
  `MigrationSchemaTest` has a case. v2 and `MIGRATION_1_2` are untouched.
- **Settings left as storage only (consumer comes later).** `portionUnit` (existing food screens still follow the weight unit),
  `showSodium`, `eatOutRadius`, `onlyWorkouts`, `personalise`, the YouTube key (saved and tested) and `weeklySets` (the Muscle volume view
  is Train's). Jump tests really gate the Progress card.
- **Not verified on a device (no emulator):** every screen, the transitions and predictive back, the pill hide animation, the insets, the
  compare slider, camera and gallery, the Swap dialog, Health Connect switches, key tests, the keyboard on Settings fields.

## Done

- Health Connect sync and recipe import (branch `worktree-agent-ac631d26a40887bae`; `docs/RECIPE-IMPORT.md`).
  Health Connect: reads go through `HealthDataSource` (real: `HealthConnectSource`; tests use a fake). `HealthReader` does the reading with no database: first sync 30 days, later 14 days or the gap since the last sync (max 30), every page followed, each type read only if its own permission is granted, one failing type reported and the rest still read, aggregates that fail fall back to summing records. The screen shows "Last synced", a per-type line ("Steps: 12 of 30 days · Weight: 6 records · Sleep: none (no permission)"), today's steps and sleep, and any failure in words. The line is kept in settings (`healthLastReport`). Records from our own package are skipped only for the types we write (weight, exercise).
  Recipes: notes, prep/cook/total, fibre/sugar/saturated fat/sodium, photo address, ingredient groups, per-line allergen tags, clean-up, and a single primary button. Schema v3 `migrateRecipes_2_3`: `recipe` gains `notes`, `prepMinutes`, `cookMinutes`, `imageUrl`, `fiberPerServing`, `sugarPerServing`, `sodiumMgPerServing`, `saturatedFatPerServing`, `ingredientGroups`; `recipe_ingredient.groupLabel`; `shopping_list_item.note`. New `domain/recipe/RecipeHtmlExtras.kt` (WPRM and Tasty notes and groups), `RecipeDisplay.kt` (times, groups, line tags), `ui/images/RecipePhoto.kt`.

- Exercise diagrams, custom workouts and a plan creator that uses its answers (branch `worktree-agent-adb67bf9ac0ff4da0`;
  docs/EXERCISE-IMAGES.md and docs/WORKOUTS.md): bundled photos (85 of 94 catalog exercises, Free Exercise DB pinned
  commit), a 20-group muscle map with six coarse regions, an exercise sheet from library, picker, builder and active workout,
  custom exercises with own photo and muscle picker, saved workouts (program with `isStandalone`), profile focus muscles, avoid areas
  and weekdays reaching the generator, weekday scheduling for Today and the coach, a starting-weight estimator, a one-line
  reason per exercise and "How this plan was built". Schema: `migrateExercises_2_3` (exercise.photoPath, program.isStandalone,
  program_day.weekday, program_exercise.notes). Seam left for the weighted `exercise_muscle` table (see EXERCISE-IMAGES.md).

All of SPEC.md's built phases and every amendment feature are implemented:

- Core: Today, food logging with the allergen engine, barcode, adaptive TDEE,
  Progress, training with progression rules, settings.
- Hydration, explosive performance metrics, NFC meal tags, weekly PDF report.
- OpenRouter layer: photo estimate, Recipe Hunter, Plan B, menu import, daily
  insight, model picker and in-app benchmark.
- Health Connect with BMR-netted workout calories.
- JSON/CSV export, encrypted nightly backups over WebDAV, SFTP and SMB.
- Sync server (`server/intake_sync.py`), sync client, device pairing UI.
- Wear OS companion (`wear/`, `wearprotocol/`).
- Adaptive landscape and tablet layout.
- Privacy screen and `docs/PRIVACY.md`.
- Intake script (`docs/scripting/`, `domain/script/`): hand-written meal plans and
  programs. Plan tab: Import plan (`.md`/`.txt`/`.json`, detected by content) and
  Export plan as script. Train tab: Import program; program builder: Export program
  as script. Errors open a diagnostics sheet with "How to fix"; warnings and allergen
  hits show in the preview. Program import is one Room transaction with ids from
  `seedId` (program name + day index + exercise name), so re-import updates in place
  and missing rows are soft-deleted. `ExerciseDoc.weight` is
  `program_exercise.startWeightKg` (in schema v2 and `MIGRATION_1_2`), used as the
  first prescription when a lift has no history. The wiki is bundled into assets by
  the `copyScriptDocs` task in `app/build.gradle.kts` and shown by
  `ScriptReferenceScreen` (`domain/docs/Markdown.kt` parses it).

- Hydration v2 (SPEC-v3 "Hydration v2", `docs/HYDRATION.md`): every water-log row has a drink type, a frozen
  hydration factor, caffeine mg and pure-alcohol ml (`migrateHydration_2_3`, schema v3 only; v2 rows and v2
  backup or sync rows become plain water). The pure rules are in `domain/hydration/` (`Drinks`, `CaffeineAlcohol`,
  `WeatherAdjustment`, `SweatLoss`, `HydrationPlan.compose`; `HydrationTarget.compute` is unchanged). Opt-in
  Open-Meteo weather: `data/weather/WeatherRepository` fetches when Today opens if the cached forecast is not from
  today (no WorkManager job), location from the coarse permission rounded to 0.1 degree, or a typed city or ZIP
  geocoded once. Settings live in their own DataStore (`HydrationPrefs`, "intake_hydration"). UI: the Today card has
  drink chips, the sheet has the target breakdown, an add-a-drink picker and an Advanced section (drink values,
  measured sweat rate); Settings has a "Water" section for the weather switch. Seeded Tea and Coffee presets are
  added once to existing installs. Alcohol rows are not written to Health Connect.

- Navigation and IA rebuild (SPEC-v3 "Information architecture"):
  - `ui/navigation/FloatingPillBar.kt` is the floating pill (vertical on Medium+
    widths). Touch is one `awaitEachGesture` on the whole pill; the logic is pure in
    `PillGeometry.kt` (`PillHitTest`, `PillSlideTracker`). The pill is the Scaffold
    `bottomBar`, so its height reaches every screen through `contentPadding`.
  - `IntakeNavHost` has one nested graph per tab (`TabGraph`), so each tab has its own
    back stack. Screens several tabs open (script reference, AI settings, settings,
    backup, performance) are registered in each graph that links to them. Add new
    routes inside the owning tab's graph, above its marker comment.
  - `TabPolicy` decides switch / pop to root / nothing. Fade-through between tabs,
    shared-axis X inside a tab, via `ui/motion/Motion.kt` (tokens, `LocalReduceMotion`,
    which follows `ANIMATOR_DURATION_SCALE == 0`). Predictive back is enabled in the manifest.
  - Hubs live in `ui/screens/hub/` (`HubScreen` + `HubItem`): Food, Recipes, Eating out,
    Allergens, Train. More and Help are in `ui/screens/more/`. `PlanScreen` is now the
    "Meal plans" route; `TrainScreen` is the "Programs" route.
  - Script docs are split by `ScriptTopic`: a food or training entry shows only its pages,
    with an "All script docs" link.
  - Placeholders awaiting other work: Food > Recipes "Import from a link", Food >
    Allergens "My allergens", More "Body type, phase and baseline", Help "Replay the tour".

- Training rework (SPEC-v3): no program on a new install; templates are in code
  (`data/seed/ProgramTemplates.kt`) and copied into editable rows; exercise
  library (`domain/training/generator/ExerciseCatalog.kt`, topped up on every
  open, hidden exercises stay hidden); exercise library screen with history and
  estimated max; manual builder with plain-language progression; freestyle
  workouts (pick exercises as you go, optional "Save as a program day"); the
  deterministic generator `generateProgram(GeneratorInputs): GeneratedProgram`
  in `domain/training/generator/` (call it from baseline/onboarding, then save
  with `TrainingRepository.createProgramFromBlueprint`). No schema change.
  Existing installs keep every program and session: nothing is deleted, the
  old "Upper / lower, four days" program is now just an ordinary program (it can
  be archived, which is a soft delete), and the library gains the new exercises.
  The workout card on Today is now built (see Profile & goals below).

- Profile, baseline week and goal builder (SPEC-v3 "Engines"): More → Profile & goals
  (`ui/screens/profile/`), Your plan, the baseline card and Today's workout card
  (`ui/screens/today/components/TodayCards.kt`). Pure engine in `domain/goals/` (readiness rule,
  Mifflin-St Jeor / Katch-McArdle, measured burn blend, phase offsets and safety rails, macros,
  carb cycling, refeeds, diet breaks, water via `HydrationTarget`). Data glue in
  `data/profile/ProfileRepository.kt`; `work/BaselineWorker.kt` checks daily and sends one
  "Your plan is ready to build" notification. **No schema change**: the profile, baseline marker,
  applied-plan history and week pattern are JSON values in DataStore (so, like other settings,
  they are not in backup or sync); applied targets are normal `nutrition_target` rows.
  `TargetRepository` applies the Advanced week pattern per weekday only while the stored target
  still equals the one it was built from. `ProgramGeneratorViewModel` now starts from the profile's
  training answers. Formulas and sources: `docs/GOALS.md`.

- **Meal plans of any length, recipes by hand and from a link** (v3, schema 3). `meal_plan` holds a
  name, notes, `startDate` (epoch day), `loopMode` (NONE, REPEAT, REPEAT_N + `loopCount`), `isActive`
  (exactly one) and the plan-wide "Every week" JSON (`metaJson`). `plan_week.planId` ties a week to its
  plan; weeks are 1..N, up to 104. The week is computed (`domain/plan/PlanSchedule.kt`); "make this the
  current week" moves the start date, nothing else is stored. `MIGRATION_2_3` (`migrateMealPlans_2_3`) turns
  existing weeks into one active "My plan" (id `plan-default`, starts today) and moves the week-0 JSON onto
  it, retiring week 0 softly; `LegacyPlanRepair` does the same for a v2 backup or v2 sync peer.
  The script header gained `starts:` and `repeat:` (diagnostics `bad-start-date`, `bad-repeat`); importing
  a file whose name matches a plan updates that plan. Food > Meal plans can create, switch and archive
  plans and add, duplicate, move, remove and edit weeks. Recipes: `RecipeEditorScreen` (picked foods or
  free text, live macros, incomplete list, normal-rules allergen scan), `RecipeImportScreen` (JSON-LD, then
  microdata, then an optional "Try with AI"; `domain/recipe/`, `data/recipe/`). Ingredient pickers use
  `FoodRepository.search`. Not built: a per-day meal choice (the model is one main dish per week).

- Onboarding and Today tour (branch `agent/onboarding-tour`). `Route.Onboarding` is the start destination
  on a first run (`ui/onboarding/OnboardingScreen`, nine steps from `domain/onboarding/OnboardingFlow`).
  Step, units-seeded, start choice, pending destination, tour-due and per-tab tips-seen live in their own
  DataStore file `intake_onboarding` (`data/onboarding/OnboardingRepository`), so they are device-local and
  outside `intake_settings` and any backup. Answers are saved through the existing `ProfileRepository` /
  `SettingsRepository` / `AllergenRepository` as they are given. Auto-skip: any food log row, weigh-in row,
  workout session row or profile basics, unless the flow was already started or is being replayed.
  Today tour: `Modifier.tourTarget(id)`, `TourState`, `TourOverlay` (`ui/onboarding/Tour.kt`), pure plan in
  `domain/onboarding/TourPlan.kt`; targets ring, add food, water, baseline/workout card, "One thing to do today" card (`coach`) and the pill; steps with no target are skipped. First-visit tips:
  `TabTip` in the Food, Train, Progress and More hubs. Help has Replay the tour, Show the welcome again and
  Show screen tips again. New DAO methods `hasAnyRow` / `hasAnySession`; no schema change.
- **Coach engine (agent/coach-engine).** `domain/coach/`: `CoachEngine.review` (weight trend vs pace, data gate,
  diet break, recovery, strength stall, protein, volume, water; all thresholds in `CoachConfig`), `DailyFocusPicker`,
  `CoachAdjustments` (deload and easier-day applied to prescriptions in `TrainingRepository.prescriptionsFor`),
  `CoachSchedule`, `SuggestionHistory`, `ProteinIdeas`, `CoachReword`. `data/coach/CoachRepository` builds the
  inputs from the tables and runs Apply; `CoachReworder` is the optional AI wording (reuses the daily-insight model
  choice). `work/CoachWorker` is a daily job plus one notification. Screen: `ui/screens/coach/` (route
  `CoachCheckIn`, linked from the Today card, More and Progress). Schema: new `coach_suggestion` table in
  `migrateCoach_2_3` (backup, export and sync). Settings: `coach_*` DataStore keys. Rules and thresholds:
  `docs/COACH.md`. Settings in backup/export: `domain/backup/PortableSettings.kt`, `data/settings/PortableStore.kt`,
  `BackupService` (`settings` section, preview line); see `docs/SYNC-EXPORT.md`.

- **Motion and clarity polish (this pass).** `domain/motion/MotionRules.kt` (reduce-motion rule, stagger schedule, once-a-day
  protein rule, pulse rule, count-up text, rest fraction), `ui/motion/MotionKit.kt` and `MotionCanvas.kt` (press scale, shimmer,
  stagger, count-up, `MoreDetail`, pulse/flash, `AnimatedCheck`, `BurstOverlay`, `WaterWave`, `RestRing`, chart draw-in).
  New DataStore keys `reduce_motion` (portable) and `last_celebration_day` (device-local). `AppFlowViewModel` now takes
  `SettingsRepository` for the reduce-motion switch. `TimerState.totalSeconds`. `data/training/ProgramEdits.kt` holds the pure row
  builders behind `moveDay`, `duplicateDay` and `copySettingsToOthers`. Screens changed: Today, Food and Train hubs, Recipes, Plan,
  Active workout, Progress, Settings, Coach check-in, plus small copy changes. Full list in `docs/DESIGN-MOTION.md`.
- **AI policy audit, usage meter and cost analysis (agent branch `worktree-agent-a9ca96cc2a21aa1d3`).** Full
  write-up with the audit table, the cost formula and a priced example: `docs/AI-COSTS.md`.
  - Gateway guard (`AiGateway.authorize`, pure rule in `domain/ai/AiGuard.kt`): every call carries an
    `AiFeature` and an `AiTrigger` (`USER_ACTION` or `OPT_IN_SCHEDULE`); refused with nothing sent when the
    trigger is missing or not allowed for the feature (debug build throws), "Use AI features" is off, a
    schedule's own switch is off, there is no key, or the calendar month's spend has reached the cap. The
    gateway talks to the app through `AiEnvironment` (Hilt-bound `DefaultAiEnvironment`; a fake in tests).
    The benchmark now goes through the gateway too (`AiFeature.BENCHMARK`).
  - Settings: `ai_master_enabled` (default on), `ai_monthly_budget_usd` (default 2.00), `ai_uses_<FEATURE>`,
    `ai_menu_auto_refresh` (default off) are portable; `ai_usage_reset_at` is device-local.
  - Usage log: table `ai_usage` (`AiUsageEntity`/`AiUsageDao`), added in `migrateAiUsage_2_3` (v3, no v4). Per
    device: not in `BackupTables`, so not backed up or synced. Cost is the reported `usage.cost`, else catalog
    price x tokens (`domain/ai/cost/AiSpend`). Settings -> AI shows the master switch, budget with 80% notice
    and 100% block, the per-feature meter (today/week/month) with a soft "Reset counters", the estimated
    cost screen (editable uses a day, measured tokens beat the benchmark cost beat the built-in sizes) and a
    "Scheduled AI" card (daily insight, coach reword, weekly menu refresh, all off). UI is in
    `ui/screens/ai/AiUsageCards.kt`; maths in `domain/ai/cost/`.
  - Fixed: the weekly menu job is no longer registered for everyone (opt-in, `MenuIngestionWorker.apply`);
    structured menu pages (schema.org `MenuItem`) are read with no model (`domain/ai/MenuStructured.kt`) and
    never marked clear; router entries with a negative price are never suggested or priced.
  - Entry points (photo, Recipe Hunter, Plan B, menu import, coach reword, recipe "Try with AI") hide or say
    why through `AiGateway.isConfigured()` / `unavailableReason()`.
  - `AiAuditTest` fails if a new file calls the gateway without being added to the audit table.

Docs: `docs/SPEC.md`, `docs/SPEC-amendments.md`, `docs/SPEC-v3.md`, `docs/SYNC-EXPORT.md`, `docs/AI-COSTS.md`,
`docs/BENCHMARK.md`, `docs/PRIVACY.md`, `server/README.md`.

## AI reliability and the photo estimator (branch `worktree-agent-a9f053dada012173b`)

Done: per-feature timeouts, 429/5xx backoff with Retry-After, lenient reply repair plus one repair retry, plain errors with no
model text, failure kinds on `ai_usage` (schema step `migrateAiFailureKind_2_3`, after `migrateRecipes_2_3`), photo estimator as a
list of foods (untick, rename, resize, one tap to log, units from the weight setting, context note, Cancel), shared
`CameraOwner` (B3), PDF menu import in bounded chunks off the main thread with a size cap and Cancel (B4), benchmark rate-limit
handling, privacy-checked ranked candidates, compact results and a status-bar scrim (B7). See `docs/AI-COSTS.md` and `docs/PRIVACY.md`.

Not verified: no OpenRouter key and no device. No live call was made, the repair prompt and JSON-mode fallback have not been tried
on a real model, the PDF splitter was checked only on the Arby's PDF (classic xref) and synthetic files (including a compressed
object stream), the camera fix and every new screen are unseen, and OpenRouter's real 429 and endpoint payloads are only as the
docs describe them. A phone already on an earlier v3 debug build must be reinstalled (v3 schema gained a column).

## Verified

- JVM unit tests pass.
- Backup transports (WebDAV, SFTP with host-key pinning, SMB) tested against
  real servers with `INTAKE_REMOTE_IT=1`.
- Two-device sync through the real server, with `INTAKE_SYNC_IT=1`.
- Both release APKs (`app-release.apk`, `wear-release.apk`) were built and
  signed with the same certificate.

## Not built

- The user's actual 12-week plan content. The meal plan module (SPEC section 9: week
  strip, shopping list, steps, cook mode, "can't eat what I cooked", plan-file
  import) is built and data-driven, but ships empty. Fill it by assigning saved
  recipes or importing a plan file (`docs/MEAL-PLAN.md`). `FoodSeed` is still not
  paired with a recipe seeder.
- Demo data loader in Settings (`SettingsRepository.demoDataLoaded` exists).

## Device-testing fixes (branch `worktree-agent-acbf47c924ce706e7`)

- Root cause of the Menu import, Meal templates, Health Connect, Training stats and AI settings crashes: a second `EmptyState`
  composable in `ui/components/ScreenScaffold.kt` (now `FullScreenMessage`) that a titled call inside a `LazyColumn` bound to.
  Guarded by `NoShadowedComposablesTest` and `NavGraphGuardTest`.
- Barcode scanner layout, full-height Log food sheet, OFF language filter (`domain/food/OffLanguage.kt`), product thumbnails
  (`ui/images/ProductImages.kt`, rules in `domain/food/ProductImagePolicy.kt`), week range labels (`domain/report/WeekLabel.kt`),
  pill backdrop blur (`ui/navigation/PillBackdrop.kt`).
- Schema v3 gains `food.imageUrl` (`migrateFoodUi_2_3`). New portable setting `off_other_languages`.
- NOT verified on a device: any of the UI above, the camera preview z-order, the blur, the sheet insets, and image loading
  over the network. The language rule is tested against captured responses in `src/test/resources/off`.

## NOT verified

- Health Connect sync and the Health Connect screen have never run on a device. The fake-client tests prove the reading, paging, permission and mapping logic; they cannot prove what a real Health Connect returns or whether the permission dialog grants what the screen shows. READ_HEALTH_DATA_HISTORY (data older than 30 days before the first grant) and READ_HEALTH_DATA_IN_BACKGROUND are not requested: foreground reads of the last 30 days do not need them.
- Recipe screens (photo, menu, line tags, highlight and scroll, groups in cook mode, editor group field, shopping note) have not been seen on a device, and photos have not been fetched over a real network. Parsing is tested on small hand-written fixtures plus a manual read of the structure of two real pages; the two real pages were not committed.
- Exercise photos, the muscle map, the exercise sheet, the custom exercise form (camera, gallery, tap-the-body picker),
  My workouts, the profile focus/avoid/weekday pickers, the Today rest-day card and "How this plan was built" were never
  seen on a device (no emulator). The map outlines were only checked as a rendered preview, not in Compose. The camera
  FileProvider and permission flow, the fade animation and reduce-motion behaviour, and thumbnail scrolling performance are untested.

- The motion polish was never seen running (no emulator): sweeps, count-ups, the protein burst, the water wave, stagger,
  check morphs, the rest ring, chart draw-in, shimmer, press scale, haptics, the new Settings layout and the folded hubs.
  Haptic types (`Confirm`, `ToggleOn`/`ToggleOff`) and `Modifier.onGloballyPositioned` off-screen detection are untested on hardware.
- Onboarding and the Today tour were never seen on a screen (no emulator): the step transitions, the IME
  behaviour on About you, the spotlight cut-out and bubble placement (phone and the vertical rail), the
  scroll-to-target on Today, TalkBack announcements and the notification permission prompt are unchecked.
  Pure logic is unit-tested.
- Coach: no device run. Not seen: the check-in screen and Today card layout, the weekly notification and its tap
  to open the screen, the Health Connect signals (sleep, resting HR) feeding the recovery rule, and Apply against a
  real program. HRV is not captured by the app yet. The pure rules, schedule, reword guard, settings export and the
  migration are unit-tested.
- Settings restore: the DataStore write path is not exercised by a JVM test (the encode/decode rules are).

- Hydration v2 on a device: the coarse location prompt and fix, the live Open-Meteo calls from the app (the URLs
  and response shapes were checked with curl from the build container, and the parsers are unit-tested against
  those responses), the drink chips and water sheet layout, and the Settings, Water section have never been seen
  on a screen. The logged-workout sweat estimate has not run against a real session. The planned-training-day flat
  bonus is only used when a session has started but has no time yet, because the app has no "today is a training
  day" signal to read.
- Meal plans and recipes by hand and from a link: the plan manager, week strip, recipe editor and link-import
  screens have never been seen on a screen (no emulator). The repository code that talks to Room
  (create, switch, archive, duplicate, move and remove weeks, re-import by name) is not covered by a database
  test, only its pure parts (schedule, id scoping, migration SQL, parsers) are. The link fetch has not run
  against a real site.

- No emulator or on-screen visual check of any screen (this includes the script import sheets and the reference screen, and the whole training rework: library, builder, generator wizard and preview, freestyle workout, templates).
- Profile & goals, Your plan, the Today baseline and workout cards, and the Android 13 notification
  permission prompt have never been seen on a screen or a device. The "plan is ready" notification
  (channel `baseline-week`) and the daily `BaselineWorker` schedule are untested on hardware, and
  the worker's timing under Doze is not checked. The numbers are covered by 93 JVM tests; the
  data glue (`ProfileRepository`, DataStore round trip on a device) is compiled but has no
  database-level test.
- The watch's feed for a freestyle workout: a freestyle exercise appears on the watch only once a set is logged for it.
- The floating pill: slide gesture, spring highlight, haptics, colours in both themes, the edge
  back-gesture rule, TalkBack, and the nested-graph tab back stacks (save/restore, pop to
  root, duplicated shared destinations) are compiled and unit-tested for their pure logic only.
- No real OpenRouter calls. The client, prompts and parsing are tested only
  against fakes and fixtures. That includes the new gateway guard, usage log, budget and cost model
  (fake HTTP layer); the Settings -> AI switch, budget, meter and cost cards have not been seen on a
  screen, and structured menu parsing has only been run on hand-written JSON-LD, not real restaurant pages.
  PDF menus still go to the model (no PDF text extractor without a new dependency).
- No real watch and phone pairing. The Data Layer path has not run on devices. The watch's workout link was fixed and a
  quick remote added (`docs/WEAR.md`): the cause was a missing `preview` build type in `wear/`, so the watch could not pair
  with the owner's Intake Preview phone app. All of it is compiled, linted and unit-tested (`RemoteProtocolTest`, 14 wearprotocol
  tests) only. The pair must be installed as the same variant; `docs/WEAR.md` has the tasks and APK paths.
- No NFC hardware. Tag writing and reading are untested on a device.
- Health Connect has not run on a device.
- Vision (photo estimate) is not benchmarked. No photos with known answers are
  bundled, so the picker shows it as "not benchmarked".

## Invariants to keep

- Keys are user-supplied and kept in EncryptedSharedPreferences. They are sent
  only in headers and never logged.
- Nothing is hard-deleted. Rows get `deletedAt`, and every read filters
  `deletedAt IS NULL`. Sync relies on this.
- Timestamps are UTC epoch millis. Day boundaries come from `DayRange`/`Clock`.
  Weights are stored in kg and lengths in cm. Pounds and inches are display
  only.
- Never use `fallbackToDestructiveMigration`.
- A model can raise an allergen warning but never clear one. The local engine
  decides.
- Room schema v2 is FROZEN at 4952404 (the released APK). Never edit `2.json` or
  `MIGRATION_1_2`. All newer schema changes go into `MIGRATION_2_3` (v3, unreleased) as
  small `migrateXxx_2_3` functions. `MigrationSchemaTest` upgrades the released v2 to v3.
- A v2 backup imports into v3: missing columns take their entity defaults, and
  `LegacyRows` marks non-`seed-` `allergen_alias` rows custom, as the migration does.
- `domain/` must not import `android.*`.
- Every way to add food goes through `AllergenRepository.scan` first.
- Macro columns on `food` are per 100 g. `food_log` stores absolute amounts
  copied at log time.
- Instrumented test method names must be camelCase. D8 rejects spaces in dexed
  lambda class names below DEX 040.

## Build environment notes

- AGP 9 has built-in Kotlin support. Do not apply `org.jetbrains.kotlin.android`.
  The root `build.gradle.kts` `buildscript` block raises Kotlin and KSP, so keep
  it in step with `libs.versions.toml`.
- KSP is pinned at 2.3.12 because the 2.3.13 plugin marker is incompletely
  published.
- Charts use Compose Canvas, not Vico.
- `local.properties` holds the SDK path and signing properties. It is untracked.
  Never commit or print it.
- Release signing properties: `RELEASE_STORE_FILE`, `RELEASE_STORE_PASSWORD`,
  `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`. The wear module reads the same
  ones, so both APKs get the same key.

## Known gaps and judgment calls

- Not stored by program import: day notes and exercise notes (no columns). New
  exercises from a script get primary muscle "other".
- Plan export writes shopping rows the recipes would not generate themselves;
  generated lists and the plan-wide pantry go back as they came. Check marks are not exported.
- The mockup's "optional web assistant" is not built. It would add a network
  path beyond those in SPEC section 3.2. Amend the spec or drop it from the
  design before anyone writes it.
- Whole-word allergen matching does not catch derived words such as "creamery".
  A test pins this.
- `TrainingRepository.consecutiveFailures` looks only at the last session.
- The sync server stores rows as plaintext SQLite, by design.
- The MCP server from the amendments roadmap is not built.
- Nutrition meals card lists only Breakfast, Lunch, Dinner, Snacks (no Drinks row; day totals still include drinks). Denied location on the nearby card shows a note and an Open app settings button. Unit-tested only, not seen on a device.
- Feedback R5 item 18 (branch `worktree-agent-a65d6d2a107e6b2eb`): press ripple now clipped to the shape on the shared Segmented, ChoiceChip, IntakeCard and AvatarButton, and on the Train Workout/Exercises/Videos switch. Guarded by ClickableClipOrderTest. Unit-tested only, not seen on a device; inline screen clickables on rounded Surfaces are still square (listed in the commit message).


## Round 5 items 1 to 3: nearby chains, batched AI, staged imports (branch `worktree-agent-a2bb1c5265e1024f0`, not pushed)

- **Safety (item 2).** Root cause: AI estimates carried a model-written ingredient list, so `MenuSearch.hasNoIngredientInfo` said the item had ingredient information and a clean scan drew the green chip. Now `MenuAllergenEvidence.statesNothing` (description marker "AI estimate", or no ingredient text) forces "Check with the restaurant" in `PlanBFinder.menuOptions`, `menuOptionsOfSource`, `option()` (saved and AI-found options), `SwapRepository.savedEatOut` and Log food. `stageItems` saves CHECK_LABEL for any item with no ingredient text (was CLEAR when read by AI). Model claims are stored as a stated "May contain" line on estimates.
- **Missed restaurants (item 1).** Popeyes matched the table but its only page is a JavaScript shell, and the 6 AI lookups (2 per restaurant) were spent on the nearest three. DQ: "DQ Grill & Chill" was not an alias. Added 26 chains, alt_name/short_name matching and name-prefix matching with descriptor words, batched AI (`NearbyAiBatch`, `NearbyMenuSearch.lookupBatch`, `NearbySearchRunner.aiPhase`), the "Look up the rest with AI" button. URL checks (honest user agent, once each, 2026-11-13): statuses are in the JSON notes. New chains carry no Wikidata id because it could not be checked (the Wikidata API rate-limited the container); they match by name and brand.
- **Staged imports (item 3).** No migration: staged items are menu_item rows under a hidden source `staged:<id>`, the source status is the new `MenuRunStatus.TO_REVIEW` (stored by name). MenuDao queries leave staging rows out. Closing the sheet keeps the import; "Discard import" (confirmed) soft deletes it. The weekly refresh skips a source waiting for review.
- **Not verified:** everything on a device; the real behaviour of the batched model call (schema, web search, cost per call); which URLs a phone can reach; reopening a review restores default accept/reject choices, not the person's earlier toggles, and not the import's warnings.
- **Live Update polish (workout rest and background tasks).** The rest notification no longer repeats itself: title "Rest" (the system chronometer adds the countdown; "Rest · 0:48" only while paused), text "Next: Deadlift · set 3 of 5 · 100 kg × 5" in display units; during a set the exercise is the title and "Set 3 of 5 · 100 kg × 5" the text. One progress bar meaning sets done (a segment per exercise, as long as its sets, no points, no tracker icon), tinted with the theme colour (`NotificationAccent`, kept current by `SettingsRepository`; none for "Match wallpaper"). New 24dp monochrome glyph `ic_stat_intake` (the launcher ring and chevron, filling the canvas) is the small icon of every notification. Chip text: sets done ("3/15"), or the frozen time of a paused rest; nothing while a rest ticks, because a text set once would freeze next to the moving chronometer. Background tasks: same icon and colour, a text equal to the title is replaced. Logic is in `domain/task/WorkoutLiveText.kt` and `TaskNotificationText.nonRepeating`, unit-tested in `TaskLogicTest`. **Not verified on a device (unit tests and compile only):** how the Android 16 Now Bar, chip, ProgressStyle segments and the chronometer position render; whether the system still draws a dot at the bar's end; the icon at real size; the tint on a light notification shade.
- **Live Update rework (workout notification, 3001), after the owner saw polish 15a6a7c on a Samsung phone (Android 16).** Seen there: the system chronometer glued onto the title ("Rest01:26"), a third line from the sub text, a wrapped "lb × 6", one undivided bar, a stray pill at the left of the bar during rest and a dot at its right end. Now: no system chronometer, no `when`, no sub text, no `ProgressStyle`. Rest = title "Rest · 1:26" (the `TimerService` posts once a second, only while a rest runs, dropped by a generation check under a lock if it was paused, stopped or replaced meanwhile, and by the epoch and `WorkoutLiveGuard` after the session ends), text "Next: Incline dumbbell press · 38.5 lb × 6", chip text is the clock; paused: "Rest paused · 1:26". Set = title the exercise, text "Set 1 of 2 · 38.5 lb × 6" ("Paused · " in front when paused), chip "sets done/total"; no elapsed clock (it would need a chronometer or per-second posts for the whole workout). The workout's name is no longer shown. Bar = one plain determinate `setProgress(total sets, sets done)` on every Android version, because `ProgressStyle` always draws a tracker dot at the current position (the left pill at 0) and an end dot, and One UI drew the per-exercise segments as one bar; a plain bar has neither and is a standard style, so it is still promotable. The segments/`completedPerEntry`/chronometer helpers were removed. "38.5 lb" and "× 6" use U+00A0. Unit-tested in `TaskLogicTest` (`WorkoutLiveTextTest`). **Not verified on a device or API 36 emulator** (no image installed and under 6 GB disk free): how One UI draws the plain bar inside a promoted update, the 1/s title updates and the chip, and whether the per-second post flickers.
- **Live Update v2 (workout notification 3001: bars, picture, Log set; no schema change).** Research (SDK 37 jar, androidx.core 1.19.1 API jar, developer.android.com live-update page): a promoted update has ONE bar (the `ProgressStyle` segments), no custom views, must be ongoing with a title, not colorized, channel not MIN; `NotificationCompat.ProgressStyle` takes segments (length, colour), points, tracker/start/end icons, and below API 36 degrades to a plain bar with max = sum of segment lengths. `Notification.MetricStyle` exists only from API 37 (not on the owner's Android 16), so it is not used. Now: **Rest** = bar fills with the elapsed rest (done piece in the theme colour, rest muted, timer glyph at the fill, "go" glyph at the end), buttons "-15 s", "+30 s", "Skip rest", picture = the NEXT exercise. **Set** = one segment per set of the exercise in hand (logged ones in the theme colour), dumbbell glyph at the fill, sub text "Exercise 3 of 6", picture = the exercise's bundled start photo or own photo (local, 256 px, cached; none for a custom exercise without a photo), button "Log set" (logs the plan's weight x reps through `TrainingRepository.logSet`, starts the rest as the screen does; not offered while paused, during a rest, for AMRAP or unknown weight, or when the next set is another exercise; a stale or repeated tap logs nothing, `WorkoutLiveGuard` and the session check apply). No "Skip exercise": the app has no such concept. Logic in `domain/task/WorkoutLiveBar.kt`, tests in `WorkoutLiveBarTest`. **Not verified on a device or emulator:** how One UI draws the segments, the tracker/end glyphs (the system's white end dot may still show), the sub text (an earlier build showed it as an extra line), the large icon, three action buttons, and the Log set tap from a killed-screen state (the notification is then redrawn from an advanced copy of the last state, and its next exercise is unknown until the app is opened).
- **Stuck workout notification (fix).** Cause: after Discard the set list emptied, the live-update collector saw a new snapshot for the (still loaded) session and re-posted notification 3001 after it was cancelled; tapping it opened the deleted session as an empty workout. Now every end path (finish, finish at, discard) cancels the collector and the notification first (`ActiveWorkoutViewModel.endLive`) and marks the session ended in `WorkoutLiveGuard`, so `update` and `restore` ignore it; the app start cancels a leftover 3001 when no session is in progress (`IntakeApplication`); a tap opens the session in progress only, else clears the notification (`AppFlowViewModel.activeWorkoutId`). Unit-tested: the guard and the tap rule. **Not verified on a device or emulator:** that the notification disappears on discard, minimise-then-discard and after a process kill; the tap with no session. Still open: ending a session by "Undo finish" with another one running does not clear that other one's notification until the next app start or tap.

- **NFC tap does nothing with the app open.** Root cause: the write sheet kept reader mode on after "Tag written" (MealTemplatesScreen.WriteSheet), so a test tap with the app open went to the writer, and nothing else delivered tags to the activity, so a tap relied on the system matching the manifest filter and the application record. Now `MainActivity` enables foreground dispatch while resumed (tags arrive in `onNewIntent` on any screen), the write sheet releases reader mode once a tag is written, and `domain/nfc/TagTapRouter` decides log prompt, broken link, or a brief "not an Intake tag" message (blank and foreign tags log nothing). Unit-tested only (`TagTapRouterTest`); NOT verified on a device, no NFC on the emulator.
- **NFC cold-start follow-up (owner: a written tag does nothing even with the app closed).** Likely cause, not confirmed on a device: the tag was written by the raw Type 2 path with capability container size 0x3F for an NTAG215 (the NFC Forum value is 0x3E, 496 bytes), so the phone does not see it as NDEF and neither the manifest filter nor the application record ever fires. Now `ntagUserBytes(0x11)` is 496; a TECH_DISCOVERED filter (NfcA + MifareUltralight, `res/xml/nfc_tech_filter.xml`) plus foreground dispatch deliver such a tag to `MainActivity`, which reads the card itself and routes it. NOTE: the CC page is one-time-programmable, so a tag already written with 0x3F cannot be corrected; use a fresh tag to test the cold-start path. Unit-tested only; NOT verified on a device.
- **NFC writer no longer touches a card's one-time-programmable area unless the card is truly blank.** `Type2Tag.planWrite` decides before any write: an existing CC (including the 0x3F an earlier build wrote) is never rewritten, the TLV must fit both the CC-declared size and the chip size from GET_VERSION, and only an all-zero page 3 is set, to the NFC Forum value (NTAG215 = 0x3E). Order stays Ndef, then NdefFormatable, then raw Type 2 as the last resort. Checked against the Android NFC stack source (rw_t2t_ndef.cc, android14-release): it does not compare the CC size with the chip, so 0x3F alone does not stop NDEF detection; the earlier "CC size" cause is therefore doubtful. Not verified on a device.

## QA pass 16 fixes (Q16-1 to Q16-4)

- **Export streams (Q16-3).** `BackupService.exportTo` writes the file with `BackupJsonWriter` straight to the output stream, reading each table in id-ordered pages (new `...Page` queries in `ExportDao`, no schema change) so neither the file nor a table is held in memory. Same keys and key order as before; the text is now compact instead of indented. A passphrase export is streamed through `BackupCrypto.encryptingStream`, the same `INTAKE-ENC1` layout. Import preview reads local rows in pages, but still reads the whole backup file and parses it as one tree (old files, with or without indentation, still import; that side was not changed further).
- **Failure state (Q16-3).** An `OutOfMemoryError` (an Error, not an Exception) used to end the worker with no reason. The runner and worker now catch Throwable, remove the file, report a failure with a notification, and the in-app message under Export now has Retry beside Dismiss.
- **Partial file (Q16-4).** Cancel and failure delete the file the picker made (document delete, then the resolver, then empty it). The export goes through the document picker, not MediaStore, so there is no IS_PENDING entry to remove.
- **Stale notifications (Q16-2).** Finished notifications are tagged `kind|key`; starting or finishing a task clears older ones of that kind (`StaleNotifications`), an import also clears "Backup read ... to review", and dropping or cancelling the review clears it too.
- **Main thread (Q16-1).** Today's state combine (with the weight smoothing) now runs under `flowOn(Dispatchers.Default)`; the same for the Progress, Nutrition and Train home states and Today's extras.
- **Not verified:** none of this has run on an emulator or a phone. Unit tests cover the writer round trip (page boundaries, soft-deleted rows, encrypted stream) and the stale-notification rule. Not seen: a 40k-row export on a real 192 MB heap, that cancel really removes the 0-byte file on the Downloads provider, the tray after each case, Retry on the failure page, and cold-start ANR rate.

## QA pass 17 fixes (Q17-1 to Q17-5)

- **Retry after a failed export (Q17-2).** The partial file is no longer deleted when Retry is on offer: a failed or interrupted plain export empties it (`ExportPartialFile`, domain rule with tests), so Retry writes into the same document. It is deleted on cancel, on a passphrase export (no Retry possible), and when the person taps Dismiss on the failure. If the person never retries and never dismisses (for example swipes the notification away), an empty file stays in the folder.
- **Failure after a force-stop (Q17-3).** The Export section now also shows a failed export from an earlier process (read from WorkManager's task state, with the kept input deciding whether Retry is offered), with Retry and Dismiss. Results already shown or dismissed are remembered in the `background_tasks` prefs (`handled_task_ids`, last 50) so they do not come back.
- **Old banner (Q17-1).** Starting an export, or a new export appearing from a notification's Retry, clears the earlier result message.
- **Rest-done after Discard (Q17-5).** Stopping a rest (`TimerService.stop`, and `WorkoutLiveUpdate.clear`, which every session-end path calls: finish, finishAt, discard, endLive) bumps an epoch on the caller's thread; the countdown posts its done alert only if the epoch is unchanged and `WorkoutLiveGuard.allowsRestAlert(liveSessionId)` holds (no live session or an ended one drops it). Unit test added.
- **Cold start (Q17-4).** WorkManager scheduling and the old-credential clean-up moved off the main thread in `IntakeApplication.onCreate`. `androidx.profileinstaller` 1.4.0 is already on the classpath (transitive, resolved in the Gradle cache), so Compose's bundled baseline profiles are installed; the app has no baseline profile of its own and none was added. No change to Compose layout or Hilt setup.
- **Not verified:** none of this has run on an emulator or a phone. Needs an emulator retest: plain export force-stopped then Retry (file written, no 0-byte file after Dismiss), the in-app failure card after a force-stop, the banner clearing on a new export, discard within a second of the rest ending (no "Time to go again"), and the cold-launch ANR rate.

## QA pass 18 fixes (Q18-1 to Q18-6, Q17-4)

- **Dark text (Q18-1).** The Quick log title now sets `onSurface`; the app shell (`IntakeApp`) provides `LocalContentColor = onBackground`, since it is drawn outside any Surface and bare `Text` got the near-black default. No other hard-coded dark text colours were found (the remaining `Color.White`/`Black` uses sit on photos, video and scrims).
- **Sheets at large text (Q18-2).** Quick log: max height is the screen minus the status bar, the content scrolls, and the bottom padding (dock clearance + 20 dp) is inside the scroll. The Today log-entry sheets, the Drinks sheet and the meal-template NFC write sheet were plain columns and now scroll. Other modal sheets already scroll or hold a bounded lazy list.
- **Export notification (Q18-3, Q17-2).** Dismiss in the page clears the failure notification (`BackgroundTaskManager.discard`). Retry on a notification whose task is gone clears it and posts a short "Nothing to retry" note that opens Export (an activity cannot be started from the receiver). A failed notification has a deleteIntent: swiping it away runs the same Dismiss (input dropped, an export's empty file deleted).
- **Clipped labels (Q18-4).** Workout header progress may take two lines; the rest strip stacks its -15 s / +15 s / Skip row under the ring at font 1.3 and up, the step buttons grow with their text, the Up next line wraps to three; the exercise title is `titleMedium`, up to three lines, and "Form" is icon only; You > Progress photos stacks the two buttons at font 1.3 and up.
- **Macro tiles (Q18-5).** `MacroRingSplit.tileKcal` applies 4/4/9 to the unrounded grams (O30-2 still holds: tile kcal is grams x factor, not label kcal). A note under the tiles explains the difference from Eaten. Unit tests added.
- **Export cancel and interrupted (Q18-6).** The export write runs on its own job and is awaited, so Cancel is felt at once: the stream is closed and the file deleted in the handler. `InterruptedTaskSweeper` runs at launch and on every activity resume: a non-resumable task WorkManager still lists as running that this process did not start is cleared (partial file) and its failure shown; the worker, when it later runs, sees the `.settled` marker and does not repeat it.
- **Cold start (Q17-4).** `SettingsRepository.settings` now maps under `flowOn(Dispatchers.Default)`. No `runBlocking` or first-value read on main in MainActivity, IntakeApp or the nav host.
- **Not verified:** nothing has run on an emulator or phone. Needs an emulator retest: dark Log something title; the sheet at font 1.5 scrolling clear of the pill; Dismiss and swipe-away removing the notification and the empty file; Retry on a stale notification (note appears, tap opens Export); the workout header, rest strip, Up next and exercise title at 1.0 and 1.5; You > Add photo at 1.5; the two-banana tiles and the note; passphrase export Cancel (file gone at once); force-stop then relaunch (failure within seconds, no growth of the partial file); cold-launch ANR rate.
- **NFC tap prompt is a sheet and survives a cold start.** The "Log <meal>?" dialog is now `ui/tagtap/TagTapSheet` (modal bottom sheet styled like the write sheet): placeholder tile (meal templates have no photo column, so no photo), name, kcal, protein/carbs/fat (a macro nobody listed shows "not listed" or "N g+", never 0), the first foods then "+N more", the allergen warning when any food raised one (never hidden; Log still re-checks and refuses blocked or may-contain foods), the meal chips with the same time-of-day default, Log and Cancel, and the existing Undo snackbar after logging. A deleted template or bad link shows the broken-link message. The pending tap now lives in `TagTapViewModel` (`domain/nfc/TapPromptHolder`), not in an Activity field, and the sheet shows at once as "Looking up your meal" while the database opens. `MainActivity` takes the tag intent in `onResume` and `onNewIntent` (now with `setIntent`) and marks it consumed (`TapIntentGuard`), so a replay after rotation or process recreation never re-shows it. Cause of the cold-start report: NOT reproduced (no device, and the emulator was busy). Code review found the prompt waited on the database open with nothing on screen, was kept in the Activity, and was handled once in `onCreate` only; those are fixed. One path cannot be fixed in the app: if the system falls back to the application record alone and launches the plain launcher intent, no tag data reaches the app. Unit-tested only (`TapPromptTest`); NOT seen on a phone or emulator, light/dark and font 1.5 not checked.
- **NFC tap-to-log: cold start, repeat taps, allergen banner.** (1) Cold start, LIKELY cause (not reproduced; no device): `onCreate` marked the launch intent consumed whenever `savedInstanceState != null`, so an activity recreated during the start, before its first `onResume`, dropped a tap nobody had answered. Now only an intent that was actually answered is marked, and the mark is carried across recreation in `onSaveInstanceState` (`TapIntentGuard.carryOver`). Every intent shape goes through one pure planner (`TapIntentPlanner`): NDEF_DISCOVERED with data, with only EXTRA_NDEF_MESSAGES, with foreign data but our link in a record, our link not in the first record; TECH/TAG_DISCOVERED with records; with only EXTRA_TAG (the app reads the card, using the cached NDEF message if the card has moved, and says so in the sheet if it cannot); ACTION_MAIN from an application-record-only launch carries no tag data, nothing can be done. (2) Repeat taps, LIKELY cause: every tap, including the same tag read twice while held, reset the sheet to "Looking up" (no Log button, slot lost). Same tag while loading or open is now a no-op (`TapPromptHolder.tapped`), a different tag replaces it, the first press of Log logs and a second is ignored. (3) Allergens: the sheet shows an error-coloured banner naming the allergen and foods before any Log button, and the sheet stays open to show a refusal. Rule followed: docs/ALLERGENS.md table, CONTAINS "Red full-width sheet, 'log it anyway' tap", and "Only a person's tap can do this ... records the same note on the entry": the primary button is "Don't log it", "Log anyway" asks once more, then logs with `allergenOverride` and `noteDespite` ("Logged despite: ..."); nothing is cleared, and the check is re-run at log time (a confirmation covers only the conflicts shown). Unit-tested only (`TapIntentPlannerTest`); NOT seen on a phone or emulator.

## QA pass 21 minor fixes (Q21-1, 2, 5, 6, Today serving text, weigh-in count)

- **Serving text (Q21-1).** Breast, thigh, drumstick, leg, pancake, waffle, muffin, bun, meatball, sausage and a few more are now pluralised ("2 breasts (240 g)", "0.25 breasts"); grams, ml, oz, tbsp, tsp never change. `EntryPortion` text (Meal rows) no longer adds "· 2 servings", since the stepper shows it; `ServingDisplay.line` keeps it by default (food page, Log food rows). Today's meal cards use `EntryPortion.rowText` ("Banana · 1 medium (118 g)"), in the person's weight unit; entries logged before schema 9 with no serving weight still show plain grams (the card has no food to fall back on).
- **Q21-2.** The NFC tap sheet uses the plain grabber instead of the stock drag handle (whose "Drag handle" tooltip stuck on screen). Other sheets still use the stock handle.
- **Q21-5.** "Sound when rest ends" and "Flash the screen when rest ends" now follow "Vibrate when rest ends" in Settings > Training.
- **Q21-6.** The Exercises search placeholder counts what the filters leave, the same number as the list header (it counted the whole catalog before).
- **Weigh-in count.** 10 is the right number for the rate (28-day window); the 1M chart spans 30 days, hence 11 points. The description now says "from the N weigh-ins of the last four weeks (28 days; the chart range can reach further back)".
- **Undo on the meal bar.** Code path reviewed (`MealBarViewModel.undo` -> `FoodLogRepository.softDelete`, rows filtered by `deletedAt IS NULL`, bar hides the added line when the row is gone): no defect found, no change. Probably emulator timing (bar shows for 6 s). Needs a device check.
- **Not verified:** unit tests and lint only; nothing seen on an emulator or phone.

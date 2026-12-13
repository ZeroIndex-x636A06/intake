# Dev guide: how Intake works under the hood

This is for the owner and for agents. The app deliberately does not explain any of this on screen: a person logging
their weight does not need to know it is stored in kilograms. Everything the screens used to say about internals is
collected here, by area, with pointers to the deeper docs.

Rule of thumb for screen copy: say what a control does and what leaves the phone. Do not say how it is stored,
calculated or scheduled. If you are about to add an explanation of mechanics to a screen, put it here instead.

Deeper docs: [SPEC-v3.md](SPEC-v3.md) (current brief, wins over older specs), [ALLERGENS.md](ALLERGENS.md),
[SYNC-EXPORT.md](SYNC-EXPORT.md), [FOOD-DATA.md](FOOD-DATA.md), [MEAL-PLAN.md](MEAL-PLAN.md),
[PRIVACY.md](PRIVACY.md), [HYDRATION.md](HYDRATION.md), [WORKOUTS.md](WORKOUTS.md), [WEAR.md](WEAR.md),
[REMINDERS.md](REMINDERS.md), [GOALS.md](GOALS.md), [COACH.md](COACH.md), [AI-COSTS.md](AI-COSTS.md),
[scripting/](scripting/README.md).

## 1. Data and units storage

- Weights are stored in kilograms and lengths in centimetres, whatever display unit is chosen. The unit settings
  (Settings > Appearance and units) only change how numbers are shown and parsed, so switching units never touches
  history. The Log weight screen used to say "Entered in lb and in; stored in kilograms and centimetres so the unit
  setting can change later without touching your history". Settings > Weight and Length used to add "Stored in kg
  (cm) whatever you pick".
- Nutrition is stored per 100 g (per 100 ml for drinks) so any portion works later. The Create food forms used to say
  "Enter the numbers for one serving as they appear on the label. They are stored per 100 g (per 100 ml for a drink)
  so any portion works later." The form converts the per-serving numbers to per-100 on save.
- Timestamps are UTC epoch millis. Nothing is hard-deleted: every table has `deletedAt`.
- Barcodes are saved on a food, so the next scan of that item resolves straight from the local table without a lookup
  (the Add this product form used to say this).
- Foods the user searches for, scans or creates land in Your foods and favourites, including drinks that exist in no
  database (a creamer). The empty state used to suggest entering the regular 40 or so foods once so that the food
  database stops being the problem: that is the design intent of the library, not something to tell the user.
- The check-in weekday setting: with no day chosen, the weekly check-in uses the weekday the baseline started, else
  Monday.
- Room schema rules (never edit released versions, every migration needs a `MigrationSchemaTest` case) are in
  `CLAUDE.md`.

## 2. Food and nutrition maths

- Totals are computed from per-100 values times grams. A recipe or template ingredient counts toward totals only when
  it has an amount and all four macros; otherwise the recipe is shown as "No macros yet" rather than a partial total.
- The estimated one-rep max uses one formula everywhere (Settings > Training > Estimated 1RM formula, Epley by
  default). That setting drives the workout log, records, the calculators and the progression percentages. The
  setting copy used to list those places.
- Food sources (your own foods, the bundled offline USDA reference `food_ref_v1.db`, optional online sources) are
  described in [FOOD-DATA.md](FOOD-DATA.md).
- Open Food Facts contributions send per-100 values; see [FOOD-DATA.md](FOOD-DATA.md) and `OffContribution.kt`.
  The OFF username and password are stored in encrypted preferences and go only in the POST body over HTTPS to
  openfoodfacts.org, when a contribution is confirmed. Settings used to spell out "request body over HTTPS".

## 3. Allergens engine

Local and deterministic. A model or an imported file can raise a warning but never clear one. Ingredient panels and
Open Food Facts tags are never downgraded. Nothing in the copy cleanup touched allergen warnings. Full design in
[ALLERGENS.md](ALLERGENS.md).

## 4. Targets and the activity bonus

- Targets come from profile, weight trend and goal (see [GOALS.md](GOALS.md)). "Recalculate from my data" reruns that
  maths with the current weight trend; the setting used to say "Runs the target maths again with today's weight
  trend".
- With body fat known, resting calories use lean mass (Katch-McArdle) and protein follows lean mass.
- The calorie floor is 1.1 times resting calories unless "Allow calories below the floor" is on (advanced).
- Carb cycling and refeeds redistribute within the week; the weekly total is unchanged.
- Active-calorie bonus: off by default. Only the burn inside workouts recorded by the watch or phone is added, with
  resting burn subtracted, because wearable estimates run high and counting them twice stalls a cut.
- Baseline week: the plan is built from the person's own logged eating and weight, needing
  `BaselineReadiness.MIN_LOGGED_DAYS` food days and `MIN_WEIGH_IN_DAYS` weigh-ins, else it starts from a formula and
  says so.
- The "one thing today" card on Today is picked by fixed rules, no AI, in this priority order: a waiting check-in, a
  missing weigh-in, protein far behind in the evening, today's workout, water behind, then the baseline week. The
  info tip used to list this order.

## 5. Hydration model

Full detail in [HYDRATION.md](HYDRATION.md). Things the screens no longer say:

- Weather adjustment: the day's forecast high, plus humidity when hot. 25 to 30 C adds 250 ml, 30 to 35 C adds
  500 ml, above 35 C adds 750 ml, and a humid day a little more, up to 1 L. Cooler days add nothing.
- Location: only the coarse location permission is used. One fix is taken when Today opens and the cached forecast is
  a day old; coordinates are rounded to about 10 km and cached (preferences `weather_cache_*`). A typed city or ZIP is
  sent once to Open-Meteo's place search to get coordinates, which are then kept rounded to about 10 km. Offline, the
  target just has no weather line.
- Sweat rate: weigh before and after a session; each kilogram lost is about a litre of fluid; add what was drunk,
  divide by hours for litres per hour. Values outside 0.1 to 3 L/h over at least 10 minutes are rejected.
- The what-leaves-the-phone facts for weather are kept on screen (Privacy screen and the location settings).

## 6. Training and the workout clock

- The workout clock, idle prompt ("Still training?" after N hours with no set logged offers to finish at the last
  set) and the rest timer are in [WORKOUTS.md](WORKOUTS.md).
- Effort scale: RIR (reps in reserve) and RPE (6 to 10) are both saved the same way, as one number per set, so the
  scale setting only changes the picker and the labels. The setting used to say this.
- Plate maths uses the bar weight and the plates available per side, both stored in kg.

## 7. Notifications and live updates

- Reminders are scheduled with WorkManager and skip when the condition is already met (see
  [REMINDERS.md](REMINDERS.md)): workout reminders are not sent once today's workout is done; meal reminders only if
  nothing is logged for that meal; water reminders every two hours between the chosen hours and only when behind for
  the time of day.
- Samsung Now Bar switch: One UI only shows chosen apps in the Now Bar. With "Show workout in the Now Bar" on,
  Intake's workout live update is promoted so it appears in the Now Bar and status bar, but One UI labels it "Gemini
  Intelligence". The setting copy used to explain that Samsung only shows chosen apps; it now just says what you get
  and the Samsung label.
- Long exports keep going if the screen is left and show a progress notification (this one is still shown on screen).

## 8. AI features and privacy

- AI is optional and runs only on an explicit user action (SPEC-v3 "AI policy"). Never for targets, allergens, plans,
  lookups or parsing. Cost and model plumbing is in [AI-COSTS.md](AI-COSTS.md) and [BENCHMARK.md](BENCHMARK.md).
- API keys live in EncryptedSharedPreferences and appear only in request headers or POST bodies, never in URLs or
  logs. Screens say "encrypted on this phone, sent only to X" once; the Keys group used to add "Keys live in the
  encrypted key store ... never go in a link or a log".
- The YouTube key is for search; results are cached in the `video_cache` table to save the roughly 100 searches a day
  free quota, and Settings > Videos can clear the cache. The key field used to say results are kept on the phone to
  save quota.
- Caption import for Make workout uses yt-dlp on the phone, with no API key; captions stay local unless the user taps
  Improve with AI. The yt-dlp and terms-of-service warning stays on the Offline downloads setting.
- The full what-is-sent list is `PrivacyScreen.kt` and [PRIVACY.md](PRIVACY.md).

## 9. Backups, export and sync

- Export JSON contains every table including soft-deleted rows, and only each photo's date and angle; photo files go
  in a separate optional zip. Import merges by last change and shows a preview before writing. Photos are never synced
  or uploaded.
- Encrypted exports use the passphrase from the Export passphrase field, used for that export only and never saved.
- Sync is self-hosted. It runs about 30 seconds after a change, every 30 minutes by WorkManager, and on Sync now,
  only while paired. Conflicts: last change wins on every device, the other version is kept as a conflict row. See
  [SYNC-EXPORT.md](SYNC-EXPORT.md).
- The export reminder is off while sync is on, because the server keeps a copy.

## 10. Health Connect

Reads exercise, calories, steps, sleep, heart rate, weight, body fat and lean mass; writes nutrition, weight, water
and workouts, each behind its own switch. Health Connect steps replace the onboarding activity-day choice once a
baseline has real step data. Data goes only to the on-phone Health Connect store.

## 11. Scripting

Meal plan and program scripts are parsed locally by the Intake script language (`domain/script/`). Reference:
[scripting/README.md](scripting/README.md), [MEAL-PLAN.md](MEAL-PLAN.md).

## 12. Tour sandbox

The tour runs against demo data only; nothing is saved and real data is untouched. The demo state is thrown away when
the tour ends. (`ui/onboarding/Tour.kt`, `domain/onboarding/TourPlan.kt`.)

## 13. Onboarding

Setup answers fill the profile; the entered weight is saved as the first weigh-in. "Run setup again" re-fills answers
and deletes nothing.

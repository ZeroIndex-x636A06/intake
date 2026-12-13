# Release plan (repo copy)

The owner keeps the full launch plan in their own document. This file holds the parts that need code or store work, so the
next session can act on them. Order: finish the Personal edition, then the future-features list (`docs/TASKS.md`), then
the Public edition split and store release.

## Samsung Now Bar and status-bar pill (Live notifications)

### Where things stand (Dec 2026)

- **Android's own route is done.** Intake already implements Android 16 Live Updates: `ProgressStyle`,
  `setRequestPromotedOngoing(true)`, `setShortCriticalText`, and `POST_PROMOTED_NOTIFICATIONS` in the manifest
  (`timer/WorkoutLiveUpdate.kt`). On a Pixel or any phone that follows stock Android 16 this gives the status-bar chip and
  the lock-screen card under Intake's own name, with no allowlist. Not yet seen on such a phone.
- **Samsung adds an allowlist** on top of Google's API (One UI 7, 8, 8.5, 9). Apps not on it get an ordinary notification:
  no pill, no Now Bar card.
- **The Personal edition uses a workaround.** It adds Samsung's `android.ongoingActivityNoti.automation` extra, found by
  tigerduck-app-android PR #126. On One UI 8.5 and later this gets the pill, but One UI labels the card **"Gemini
  Intelligence"** and does not follow the per-second updates. Another app (blackchapel/ridelink PR #4) dropped it for the
  same reason. It is a Settings switch, on by default in the Personal edition. **The Public edition must not ship it:**
  turn off the build-level switch (`SAMSUNG_NOW_BAR_BYPASS`) in the public build, so the extra is never added and the
  setting is hidden.

### How to get on Samsung's allowlist (public release)

Samsung publishes **no form, programme page or contact address** for this, as far as research in Dec 2026 could find.
Accepted third-party apps so far are large partners (Uber, Uber Eats, Waymo, Zomato; Google Maps and Sports), and nothing
public says how they were onboarded. The path below is the best available, not a documented process.

1. **Publish first.** Release Intake on Google Play (and optionally the Galaxy Store) under its final package name and
   signing key. The allowlist goes by package name; a sideloaded or `.preview` build cannot be listed.
2. **Create a Samsung Developers account** at developer.samsung.com and open a support request or ticket with the subject
   "Request: allowlist <package> for One UI Live Notifications / Now Bar". Post the same request in the Samsung Developers
   forum (forum.developer.samsung.com). If you have any Samsung business or partner contact, ask them too.
3. **Send with the request:**
   - package name and Play Store (or Galaxy Store) listing URL;
   - signing certificate SHA-256 (in case they match on it as well);
   - a short screen recording on a Galaxy phone: a workout with the rest timer in the notification;
   - the use case in one paragraph: a time-sensitive, ongoing activity (a workout in progress and its rest countdown),
     started by the person, ending when the workout ends;
   - the notification's content: title, text, progress, actions, and which extras it sets;
   - the privacy policy URL (`docs/PRIVACY.md` published).
4. **If Samsung approves,** ask which contract they want on each One UI version:
   - One UI 7: Samsung's own extras (`android.ongoingActivityNoti.style = 1`, `primaryInfo`, `secondaryInfo`,
     `chipIcon`, `chipBgColor`, `chipExpandedText`, `actionType`, `progress`, `progressMax`, `nowbarPrimaryInfo`,
     `nowbarSecondaryInfo`) plus manifest meta-data `com.samsung.android.support.ongoing_activity = true`. The Now Bar
     shows only Standard or Custom styles, not Progress (akexorcist.dev write-up).
   - One UI 8 and later: Google's Live Updates, which Intake already sends. Whether an allow-listed app needs the Samsung
     extras as well is **unconfirmed**; ask.
   - Never combine `style` with the `automation` workaround: `style >= 1` cancels it.
5. **Expect no timeline.** Ship without it; nothing in the app depends on the allowlist.

Whether a workout timer qualifies is **unconfirmed**. It fits the "ongoing, time-sensitive" idea of Live Updates, and a
community SDK (pagg0000/nowbar-sdk) has a workout card, but Samsung has said nothing about it.

### What users can do meanwhile (put in the Public edition's help text)

- Samsung: Settings > Lock screen and AOD > Now bar > Live notifications > View more, and turn Intake on if it is listed
  (apps not on Samsung's list may not appear there).
- One UI 8 beta had a Developer options toggle, "Live notifications for all apps". Whether it is in stable One UI 8 or
  8.5 is unconfirmed; check on a device before mentioning it to users.
- Other Android 16 phones: Settings > Notifications > Intake > Live notifications (on by default for most).

### Sources

- Android Live Updates: https://developer.android.com/develop/ui/views/notifications/live-update
- The workaround and its version results: https://github.com/tigerduck-app/tigerduck-app-android/pull/126
- The Gemini label: https://github.com/blackchapel/ridelink/pull/4
- One UI 7 extras: https://akexorcist.dev/live-notifications-and-now-bar-in-samsung-one-ui-7-as-developer-en/
- Supported apps: https://www.androidauthority.com/samsung-now-bar-double-apps-3580334/
- One UI 8 and Live Updates: https://www.androidauthority.com/one-ui-8-live-updates-support-3573794/
- Samsung's Now bar settings: https://www.samsung.com/us/support/answer/ANS10004605/
- Community SDK: https://github.com/pagg0000/nowbar-sdk

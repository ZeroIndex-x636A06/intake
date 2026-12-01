# Cloud container helpers

Only for building and testing in a cloud container. Nothing here ships in the app. See `docs/HANDOFF.md` section 4.

- `mvn-mirror.py`: a caching mirror of Maven Central on `127.0.0.1:8099` that fetches with curl. Gradle's own client
  gets HTTP 429 from Maven Central in these containers. Run it in the background: `python3 tools/cloud/mvn-mirror.py &`.
- `mirror.gradle.kts`: copy to `~/.gradle/init.d/`. It points every Maven Central repository at the mirror.
- `emu-ui.py`: drives an emulator over adb: `dump` (visible text with tap coordinates), `tap "text"`, `tapxy x y`,
  `text "..."`, `back`, `swipe up|down`, `shot name` (a half-size screenshot into `$EMU_SHOTS`), `crash`.
- `start-emu.sh [avd]`, `emu-ready.sh`: start the emulator detached (default AVD `phone30`) and wait until it is stable. Copy to `/root/`
  if you want the short paths. `phone35` exists but needs about 7.4 GB free to start; see `tools/qa/README.md`.
- QA playbook, seed and checklist: `tools/qa/`.
- `memguard.sh`: memory watchdog. Start it in every container (`setsid nohup tools/cloud/memguard.sh >/dev/null 2>&1 </dev/null &`).
  It makes Gradle and the emulator the OOM killer's first victims and kills the build daemons when memory runs low.
- `user-gradle.properties`: copy to `~/.gradle/gradle.properties` to cap Gradle and Kotlin daemon memory.

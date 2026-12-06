#!/bin/bash
# Waits until the emulator's system services have been up for a full minute (system server restarts once after boot).
# Usage: emu-ready.sh   ($ADB overrides the adb path). Then it turns animations off and hides error dialogs.
A=${ADB:-/root/android-sdk/platform-tools/adb}; ok=0
for i in $(seq 1 150); do
  if $A shell pm list packages 2>/dev/null | grep -q "package:android$" && $A shell dumpsys window 2>/dev/null | grep -q "mCurrentFocus=Window"; then ok=$((ok+1)); else ok=0; fi
  [ $ok -ge 6 ] && break; sleep 10
done
$A shell input keyevent 66 2>/dev/null
for k in window_animation_scale transition_animation_scale animator_duration_scale; do $A shell settings put global $k 0; done
$A shell settings put global hide_error_dialogs 1
# Render at 720x1560 instead of 1080x2340: with no KVM the guest draws in software, and this cut cold start from about
# 70 s to about 25 s of main-thread CPU (Dec 2026). Layouts are the same in dp; screenshots are smaller.
$A root >/dev/null 2>&1; sleep 3; $A wait-for-device
$A shell wm size 720x1560; $A shell wm density 300
$A shell settings put system screen_off_timeout 1800000; $A shell svc power stayon true
echo "stable after ${i}0s"

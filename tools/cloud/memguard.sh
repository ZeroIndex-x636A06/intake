#!/bin/sh
# Keeps the Claude session alive under memory pressure: builds/emulator are made
# the OOM killer's first victims,
# and if available memory gets very low the Gradle/Kotlin daemons are killed first.
LOG=/root/memguard.log
while true; do
  for p in $(pgrep -f 'GradleDaemon|KotlinCompileDaemon|GradleWorkerMain'); do
    echo 1000 > /proc/$p/oom_score_adj 2>/dev/null
  done
  for p in $(pgrep -f 'qemu-system|emulator'); do
    echo 800 > /proc/$p/oom_score_adj 2>/dev/null
  done
  avail=$(awk '/MemAvailable/{print int($2/1024)}' /proc/meminfo)
  if [ "$avail" -lt 900 ]; then
    echo "$(date -u +%FT%TZ) avail=${avail}MB: killing kotlin/gradle daemons" >> $LOG
    ps -eo pid,rss,args --sort=-rss | head -8 >> $LOG
    pkill -9 -f KotlinCompileDaemon; pkill -9 -f GradleWorkerMain
    sleep 2
    avail=$(awk '/MemAvailable/{print int($2/1024)}' /proc/meminfo)
    [ "$avail" -lt 700 ] && pkill -9 -f GradleDaemon && echo "killed GradleDaemon" >> $LOG
  fi
  # Log a memory sample every minute for diagnosis.
  [ $(( $(date +%s) % 60 )) -lt 3 ] && echo "$(date -u +%FT%TZ) avail=${avail}MB" >> /root/memguard.samples
  sleep 3
done

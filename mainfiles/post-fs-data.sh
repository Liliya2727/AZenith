#!/system/bin/sh

#
# Copyright (C) 2026-2027 Zexshia
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#      http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.
#

readonly MODDIR="${0%/*}"
readonly MODULE_CONFIG="/data/adb/.config/AZenith"
LOCK_FILE="/dev/.azenithSingleInstance"

# Single Instance Lock
# Ksu in Metamodule mode, post-fs-data runs twice within the same boot.
# Expire stale locks (>= 30s) so an emulated soft reboot can recover if
# the daemon exited before removing LOCK_FILE.
now_ts=$(date +%s 2>/dev/null || echo 0)
if [ -f "$LOCK_FILE" ]; then
    prev_ts=$(cat "$LOCK_FILE" 2>/dev/null || echo 0)
    case "$prev_ts" in
        ''|*[!0-9]*) prev_ts=0 ;;
        *) ;;
    esac
    case "$now_ts" in
        ''|*[!0-9]*) now_ts=0 ;;
        *) ;;
    esac
    if [ "$now_ts" -eq 0 ] || [ "$prev_ts" -eq 0 ] || \
       { [ "$now_ts" -ge "$prev_ts" ] && [ $((now_ts - prev_ts)) -lt 30 ]; }; then
        exit 1
    fi
fi
echo "$now_ts" > "$LOCK_FILE"

# KSU Run Stop in Emulated Soft Reboot, but our daemon is running as detached process, making ksu failed to kill the daemon
# So we have to kill it here before anti-bootloop or module.prop updates run.
# Clear old process
for p in $(/system/bin/toybox pidof sys.azenith-service); do
    kill -TERM "$p" 2>/dev/null
done
for p in $(/system/bin/toybox pidof sys.azenith-appmonitoring); do
    kill -TERM "$p" 2>/dev/null
done

# Wait briefly for old processes to exit before continuing
wait_i=0
while [ "$wait_i" -lt 20 ]; do
    svc_pids=$(/system/bin/toybox pidof sys.azenith-service 2>/dev/null)
    mon_pids=$(/system/bin/toybox pidof sys.azenith-appmonitoring 2>/dev/null)
    [ -z "$svc_pids" ] && [ -z "$mon_pids" ] && break
    sleep 0.1
    wait_i=$((wait_i + 1))
done
for p in $(/system/bin/toybox pidof sys.azenith-service 2>/dev/null); do
    kill -KILL "$p" 2>/dev/null
done
for p in $(/system/bin/toybox pidof sys.azenith-appmonitoring 2>/dev/null); do
    kill -KILL "$p" 2>/dev/null
done

# Keep binder_companion.lock intact: it uses an fcntl record lock released by
# the kernel on process exit, and unlinking it breaks single-instance locking.
rm -f "$MODULE_CONFIG/.lock"

# ZTE / nubia MyOS: whitelist zx.azenith in autoLaunch.db before system_server
# boots so AutoLaunchManagerService loads the updated policy on this same boot.
if [ -f "/data/system/autoLaunch.db" ] && [ -x "$MODDIR/system/bin/sys.azenith-service" ]; then
    "$MODDIR/system/bin/sys.azenith-service" --whitelist-oem >/dev/null 2>&1 || true
fi

# Anti bootloop
BOOTCOUNT=0
# shellcheck disable=SC1091
[ -f "$MODDIR/count.sh" ] && . "$MODDIR/count.sh"

BOOTCOUNT=$(( BOOTCOUNT + 1))

if [ ! -f "/data/adb/modules/AZenith/explicit_I_want_a_bootloop" ] && [ "$BOOTCOUNT" -gt 2 ]; then
    touch "$MODDIR/disable"
    rm -f "$MODDIR/count.sh"
    rm -f /data/adb/service.d/.azenith_cleanup.sh
    string="description=anti-bootloop triggered. module disabled. enable to activate."
    sed -i "s/^description=.*/$string/g" "$MODDIR/module.prop"
    exit 1
else
    echo "BOOTCOUNT=$BOOTCOUNT" > "$MODDIR/count.sh"

    if [ -f "$MODDIR/module.prop.orig" ]; then
        cp -f "$MODDIR/module.prop.orig" "$MODDIR/module.prop"
    fi
    
fi

exit 0

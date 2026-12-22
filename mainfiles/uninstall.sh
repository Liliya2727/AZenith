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

q() {
    pkill -9 -f "$1"
}

resetprop | awk -F'[][]' '/persist\.sys\.azenith/ {print $2}' | while read -r prop; do
    resetprop -p --delete "$prop"
done

for prop in sys.azenith.state sys.azenith.service sys.azenith.litemode; do
    resetprop --delete "$prop" 2>/dev/null
done

for prop in \
    persist.sys.rynx.learning_enabled \
    persist.sys.rynx.thermalcore-bigdata.path \
    persist.sys.rynx.thermal_path \
    persist.sys.rynx.actuator \
    persist.sys.rynx.thermalcore-debug \
    persist.sys.rianixia.learning_enabled \
    persist.sys.rianixia.thermalcore-bigdata.path; do
    resetprop -p --delete "$prop"
done

: > "/data/adb/modules/AZenith/remove"

# Stop running daemons before removing config directories so they cannot
# recreate files during uninstall.
for bin in sys.azenith-rianixiathermalcore sys.azenith-service sys.azenith-appmonitoring; do
    for p in $(/system/bin/toybox pidof "$bin" 2>/dev/null); do
        kill -TERM "$p" 2>/dev/null
    done
done
wait_i=0
while [ "$wait_i" -lt 20 ]; do
    alive=""
    for bin in sys.azenith-rianixiathermalcore sys.azenith-service sys.azenith-appmonitoring; do
        [ -n "$(/system/bin/toybox pidof "$bin" 2>/dev/null)" ] && alive=1
    done
    [ -z "$alive" ] && break
    sleep 0.1
    wait_i=$((wait_i + 1))
done
for bin in sys.azenith-rianixiathermalcore sys.azenith-service sys.azenith-appmonitoring; do
    for p in $(/system/bin/toybox pidof "$bin" 2>/dev/null); do
        kill -KILL "$p" 2>/dev/null
    done
done
q zx.azenith.screenrec.ScreenRecMain

rm -rf \
    "/data/adb/.config/AZenith" \
    "/data/AZenith" \
    "/data/local/tmp/azenith_screenrec" \
    "/data/local/tmp/azenith_gamelist"
        
pm uninstall zx.azenith >/dev/null 2>&1 &

for dir in "/data/adb/ap/bin" "/data/adb/ksu/bin"; do
    { [ -L "$dir/zx" ] || [ -e "$dir/zx" ]; } && rm -rf "$dir/zx"
done

for dir in "/data/adb/ap/bin" "/data/adb/ksu/bin"; do
    [ -d "$dir" ] && find "$dir" -name "sys.azenith-*" -exec rm -f {} +
done


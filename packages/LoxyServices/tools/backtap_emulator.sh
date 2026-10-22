#!/bin/bash
# Loxy back tap on the Android Emulator: sends two (default) or three short knocks on the back
# of the virtual phone through the emulator console. Each knock is a +z accelerometer pulse
# (towards the screen side) of about the adb round trip (tens of ms), the gaps are ~0.25 s.
#
#   tools/backtap_emulator.sh        # double knock
#   tools/backtap_emulator.sh 3      # triple knock
#
# The script leaves the accelerometer at the upright portrait pose (0:9.77:0). Untested on a
# running emulator so far: if the knocks are not seen, check "adb logcat -s LoxyBackTap" and
# raise Loxy UI > back tap sensitivity. Proximity for the lift-to-wake pocket test:
#   adb emu sensor set proximity 0   # near (covered)
#   adb emu sensor set proximity 1   # far
set -u
n="${1:-2}"
case "$n" in
    2|3) ;;
    *) echo "usage: $0 [2|3]" >&2; exit 2 ;;
esac
adb emu sensor set acceleration 0:9.77:0 >/dev/null
sleep 0.6
for _ in $(seq 1 "$n"); do
    adb emu sensor set acceleration 0:9.77:12 >/dev/null
    adb emu sensor set acceleration 0:9.77:0 >/dev/null
    sleep 0.2
done

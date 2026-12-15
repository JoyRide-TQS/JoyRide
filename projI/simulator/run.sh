#!/bin/sh
# Starts the fleet simulator (Group 11's image, unchanged: java -jar /app/app.jar) on its scenario, and restarts it on a
# new one (SCRUM-429). The simulator reads its scenario only at start-up, so the vehicles JoyRide adds reach it in a
# scenario the backend generates (/generated/scenario.yml), from the committed one (/config/scenario.yml) and each
# vehicle's last state. The script runs the newer of the two and checks every few seconds whether that changed.
#
# A generated scenario the simulator refuses (it stops at once) is set aside, and the committed one runs until the
# backend writes another. Docker's stop signal stops the simulator too.

BASE=/config/scenario.yml
GENERATED=/generated/scenario.yml
CHECK_EVERY=5
refused=""
pid=""

log() {
    echo "[run.sh] $*"
}

checksum() {
    md5sum < "$1" 2>/dev/null
}

# The scenario to run: the generated one while it is newer than the committed one and was not refused
scenario() {
    if [ -s "$GENERATED" ] && [ "$GENERATED" -nt "$BASE" ] && [ "$(checksum "$GENERATED")" != "$refused" ]; then
        echo "$GENERATED"
    else
        echo "$BASE"
    fi
}

stop() {
    if [ -n "$pid" ]; then
        kill "$pid" 2>/dev/null
        wait "$pid"
    fi
    exit 0
}
trap stop TERM INT

while true; do
    file=$(scenario)
    sum=$(checksum "$file")
    log "starting the simulator on $file"
    SIMULATOR_SCENARIO_FILE="file:$file" java -jar /app/app.jar &
    pid=$!
    changed=""
    while kill -0 "$pid" 2>/dev/null; do
        sleep "$CHECK_EVERY" &
        wait $!
        next=$(scenario)
        if [ "$next" != "$file" ] || [ "$(checksum "$next")" != "$sum" ]; then
            changed=yes
            log "the scenario changed: restarting the simulator on $next"
            kill "$pid" 2>/dev/null
            wait "$pid"
            break
        fi
    done
    if [ -z "$changed" ]; then
        wait "$pid"
        status=$?
        if [ "$file" = "$GENERATED" ]; then
            log "the simulator refused the generated scenario (exit $status): running the committed one until the next"
            refused=$sum
        else
            log "the simulator stopped (exit $status): starting it again in 10 s"
            sleep 10 &
            wait $!
        fi
    fi
    pid=""
done

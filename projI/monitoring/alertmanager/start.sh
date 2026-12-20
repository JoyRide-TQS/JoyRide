#!/bin/sh
# Writes Alertmanager's configuration and starts it: Alertmanager does not read variables in its configuration file,
# and the two addresses are secrets that stay in .env, never in Git (docs/OBSERVABILITY.md). Each is optional:
#   ALERT_DISCORD_WEBHOOK_URL  the Discord channel of the alerts; empty: they notify no one
#   ALERT_HEARTBEAT_URL        the outside service that warns when the Watchdog alert stops; empty: no heartbeat
set -eu
umask 077

config=/tmp/alertmanager.yml
webhook_file=/tmp/discord-webhook
heartbeat_file=/tmp/heartbeat-url

alerts_receiver=none
watchdog_receiver=none
if [ -n "${ALERT_DISCORD_WEBHOOK_URL:-}" ]; then
    alerts_receiver=discord
    printf '%s' "$ALERT_DISCORD_WEBHOOK_URL" > "$webhook_file"
else
    echo "ALERT_DISCORD_WEBHOOK_URL is empty: alerts notify no one"
fi
if [ -n "${ALERT_HEARTBEAT_URL:-}" ]; then
    watchdog_receiver=heartbeat
    printf '%s' "$ALERT_HEARTBEAT_URL" > "$heartbeat_file"
else
    echo "ALERT_HEARTBEAT_URL is empty: no heartbeat"
fi

cat > "$config" <<YAML
route:
    receiver: $alerts_receiver
    group_by: [alertname]
    group_wait: 30s
    group_interval: 5m
    # Reminder while an alert is still firing
    repeat_interval: 4h
    routes:
        # Always firing: never to Discord. A ping every 4 to 5 minutes; the outside service expects one every 5
        -   matchers: [alertname="Watchdog"]
            receiver: $watchdog_receiver
            group_wait: 0s
            group_interval: 1m
            repeat_interval: 4m
receivers:
    -   name: none
YAML

if [ "$alerts_receiver" = discord ]; then
    cat >> "$config" <<YAML
    -   name: discord
        discord_configs:
            -   webhook_url_file: $webhook_file
                # Also when the alert is over
                send_resolved: true
                # Pings everyone who can see the channel, but not when the alert is over
                content: '{{ if eq .Status "firing" }}@everyone{{ end }}'
                # The address tells production from staging
                title: '[{{ .Status | toUpper }}] {{ .GroupLabels.alertname }} - JoyRide ($JOYRIDE_PUBLIC_URL)'
                message: '{{ range .Alerts }}{{ .Annotations.summary }} ({{ .Labels.severity }}, {{ .Labels.slo }}) {{ end }}- $JOYRIDE_PUBLIC_URL/grafana/alerting/list'
YAML
fi

if [ "$watchdog_receiver" = heartbeat ]; then
    cat >> "$config" <<YAML
    -   name: heartbeat
        webhook_configs:
            -   url_file: $heartbeat_file
                # Any request counts as "alive": never send one because the alert stopped
                send_resolved: false
YAML
fi

exec /bin/alertmanager --config.file="$config" --storage.path=/alertmanager

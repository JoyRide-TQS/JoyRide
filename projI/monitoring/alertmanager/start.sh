#!/bin/sh
# Writes Alertmanager's configuration and starts it: Alertmanager does not read variables in its configuration file,
# and the webhook's address is a secret that stays in .env, never in Git (docs/OBSERVABILITY.md).
# With no ALERT_DISCORD_WEBHOOK_URL, alerts are received but notify no one.
set -eu
umask 077

config=/tmp/alertmanager.yml
webhook_file=/tmp/discord-webhook

if [ -z "${ALERT_DISCORD_WEBHOOK_URL:-}" ]; then
    echo "ALERT_DISCORD_WEBHOOK_URL is empty: alerts notify no one"
    cat > "$config" <<YAML
route:
    receiver: none
receivers:
    -   name: none
YAML
else
    printf '%s' "$ALERT_DISCORD_WEBHOOK_URL" > "$webhook_file"
    cat > "$config" <<YAML
route:
    receiver: discord
    group_by: [alertname]
    group_wait: 30s
    group_interval: 5m
    # Reminder while an alert is still firing
    repeat_interval: 4h
receivers:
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

exec /bin/alertmanager --config.file="$config" --storage.path=/alertmanager

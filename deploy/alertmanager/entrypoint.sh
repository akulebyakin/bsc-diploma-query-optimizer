#!/bin/sh
# Renders alertmanager.yml with the Telegram chat ID from the environment and starts Alertmanager.
# The image runs as user nobody with a read-only config mount, so the rendered copy goes to /tmp.
set -eu

: "${TELEGRAM_CHAT_ID:?set TELEGRAM_CHAT_ID (numeric Telegram chat ID, negative for groups)}"
if ! printf '%s' "$TELEGRAM_CHAT_ID" | grep -Eq '^-?[0-9]+$'; then
  echo "TELEGRAM_CHAT_ID must be an integer" >&2
  exit 64
fi
if [ ! -r /run/secrets/telegram_bot_token ]; then
  echo "secret telegram_bot_token is missing or not readable by uid $(id -u)" >&2
  exit 66
fi

sed "s/\${TELEGRAM_CHAT_ID}/${TELEGRAM_CHAT_ID}/" /etc/alertmanager/alertmanager.yml > /tmp/alertmanager.yml
exec /bin/alertmanager --config.file=/tmp/alertmanager.yml --storage.path=/alertmanager "$@"

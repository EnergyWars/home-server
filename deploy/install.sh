#!/usr/bin/env bash
set -euo pipefail

if [[ $EUID -ne 0 ]]; then
  echo "Bitte mit sudo ausführen: sudo $0 <home-server-*.tar>" >&2
  exit 1
fi

ARCHIVE="${1:-}"
if [[ -z "$ARCHIVE" || ! -f "$ARCHIVE" ]]; then
  echo "Aufruf: sudo $0 <home-server-*.tar>" >&2
  exit 1
fi

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
APP_DIR=/opt/home-server
DATA_DIR=/var/lib/home-server
CONF_DIR=/etc/home-server
SERVICE_USER=homeserver

if ! command -v java >/dev/null 2>&1; then
  apt-get update -qq
  DEBIAN_FRONTEND=noninteractive apt-get install -y -qq openjdk-21-jre-headless
fi
JAVA_MAJOR=$(java -XshowSettings:properties -version 2>&1 | awk -F= '/java.specification.version/ {gsub(/ /,"",$2); print $2}')
if [[ "${JAVA_MAJOR%%.*}" -lt 17 ]]; then
  echo "Java 17 oder neuer wird benötigt (gefunden: $JAVA_MAJOR)." >&2
  exit 1
fi

if ! id "$SERVICE_USER" >/dev/null 2>&1; then
  useradd --system --home-dir "$DATA_DIR" --shell /usr/sbin/nologin "$SERVICE_USER"
fi
if getent group bluetooth >/dev/null; then
  usermod -aG bluetooth "$SERVICE_USER"
fi

install -d -m 0755 "$APP_DIR"
install -d -m 0700 -o "$SERVICE_USER" -g "$SERVICE_USER" "$DATA_DIR"
install -d -m 0750 -g "$SERVICE_USER" "$CONF_DIR"

if ! command -v rfkill >/dev/null 2>&1; then
  DEBIAN_FRONTEND=noninteractive apt-get install -y -qq rfkill || true
fi
if command -v rfkill >/dev/null 2>&1; then
  rfkill unblock bluetooth || true
fi
if command -v bluetoothctl >/dev/null 2>&1; then
  bluetoothctl power on >/dev/null 2>&1 || true
fi

systemctl stop home-server.service 2>/dev/null || true
rm -rf "${APP_DIR:?}"/*
tar -xf "$ARCHIVE" -C "$APP_DIR" --strip-components=1
chown -R root:root "$APP_DIR"

if [[ ! -f "$CONF_DIR/home-server.env" ]]; then
  install -m 0640 -g "$SERVICE_USER" "$SCRIPT_DIR/home-server.env.example" "$CONF_DIR/home-server.env"
fi

install -m 0644 "$SCRIPT_DIR/home-server.service" /etc/systemd/system/home-server.service
systemctl daemon-reload
systemctl enable --now home-server.service

echo
echo "Home Server läuft. Status: systemctl status home-server"
echo "API-Token (für die App):  sudo cat $DATA_DIR/api-token"

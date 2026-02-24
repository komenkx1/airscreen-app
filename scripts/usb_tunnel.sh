#!/usr/bin/env bash
set -euo pipefail

RTSP_PORT="${RTSP_PORT:-7000}"
RTP_TCP_PORT="${RTP_TCP_PORT:-7001}"
TOUCH_PORT="${TOUCH_PORT:-33335}"

adb start-server
adb devices

echo "[1/3] Forward RTSP control host->device over USB..."
adb forward "tcp:${RTSP_PORT}" "tcp:${RTSP_PORT}"

echo "[2/3] Forward RTP interleaved TCP host->device over USB..."
adb forward "tcp:${RTP_TCP_PORT}" "tcp:${RTP_TCP_PORT}"

echo "[3/3] Reverse touch control channel device->host over USB..."
adb reverse "tcp:${TOUCH_PORT}" "tcp:${TOUCH_PORT}"

cat <<EOF

USB tunnel active.

Important constraints:
- adb reverse only supports TCP, not UDP multicast.
- adb forward also only supports TCP (no UDP/mDNS).
- mDNS/Bonjour discovery (_airplay._tcp / _raop._tcp) is not forwarded by adb reverse.
- For cable-only mode, use direct IP/connect flow + RTSP interleaved RTP over TCP.

EOF

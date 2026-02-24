#!/bin/bash

# Script untuk run dan monitor AirPlay di device fisik

DEVICE_ID="49473FCF4F3843FC0C"

echo "=== Stopping emulator ==="
adb -s emulator-5554 emu kill 2>/dev/null || echo "Emulator already stopped"

echo ""
echo "=== Building and running on physical device ==="
npx expo run:android --device

echo ""
echo "=== Monitoring logs from device $DEVICE_ID ==="
adb -s $DEVICE_ID logcat | grep -E "(AirPlay|RTSP|RTP|Bonjour|H264)"

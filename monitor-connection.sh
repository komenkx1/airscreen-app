#!/bin/bash

# Monitor AirPlay connection dengan timestamp yang lebih jelas

echo "=== Monitoring AirPlay Connection ==="
echo "Device: 192.168.0.108 (Android)"
echo "Client: 192.168.0.106 (Mac)"
echo ""
echo "Waiting for connection events..."
echo ""

adb logcat -v time | grep -E "(AirPlay|RTSP|RTP|Bonjour|H264)" --line-buffered | while read line; do
  echo "$line"
  
  # Highlight important events
  if echo "$line" | grep -q "client connected"; then
    echo ">>> CLIENT CONNECTED <<<"
  fi
  
  if echo "$line" | grep -q "RECORD"; then
    echo ">>> STREAMING STARTED <<<"
  fi
  
  if echo "$line" | grep -q "First RTP packet"; then
    echo ">>> VIDEO DATA RECEIVED <<<"
  fi
  
  if echo "$line" | grep -q "TEARDOWN"; then
    echo ">>> CONNECTION CLOSED <<<"
  fi
done

#!/bin/bash

# Script untuk cek apakah pairing tersimpan di SharedPreferences
# Gunakan setelah mencoba connect dari Mac

echo "=========================================="
echo "Checking AirPlay Pairing Storage"
echo "=========================================="
echo ""

PACKAGE="wahyu.airscreen"
PREFS_FILE="airscreen_ap2_auth.xml"

echo "Package: $PACKAGE"
echo "Prefs file: $PREFS_FILE"
echo ""

# Check if file exists
echo "[1] Checking if prefs file exists..."
adb shell "run-as $PACKAGE ls -la /data/data/$PACKAGE/shared_prefs/" 2>/dev/null | grep "$PREFS_FILE"
if [ $? -eq 0 ]; then
    echo "✓ Prefs file found!"
    echo ""
    
    # Show content
    echo "[2] Prefs file content:"
    echo "----------------------------------------"
    adb shell "run-as $PACKAGE cat /data/data/$PACKAGE/shared_prefs/$PREFS_FILE" 2>/dev/null
    echo ""
    echo "----------------------------------------"
    echo ""
    
    # Parse and show pairing count
    echo "[3] Analysis:"
    CONTENT=$(adb shell "run-as $PACKAGE cat /data/data/$PACKAGE/shared_prefs/$PREFS_FILE" 2>/dev/null)
    
    if echo "$CONTENT" | grep -q "pairings_json"; then
        echo "✓ Pairings JSON key found"
        
        # Try to count pairings (rough estimate)
        PAIRING_COUNT=$(echo "$CONTENT" | grep -o '"id"' | wc -l)
        echo "✓ Estimated pairing count: $PAIRING_COUNT"
    else
        echo "✗ No pairings_json key found"
    fi
    
    if echo "$CONTENT" | grep -q "accessory_ltsk"; then
        echo "✓ Accessory LTSK (long-term secret key) found"
    else
        echo "✗ No accessory LTSK found"
    fi
else
    echo "✗ Prefs file NOT found!"
    echo ""
    echo "Possible reasons:"
    echo "  1. App hasn't been paired yet"
    echo "  2. Pairing failed to save"
    echo "  3. App data was cleared"
    echo ""
    echo "All prefs files in app:"
    adb shell "run-as $PACKAGE ls -la /data/data/$PACKAGE/shared_prefs/" 2>/dev/null
fi

echo ""
echo "=========================================="

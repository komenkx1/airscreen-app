#!/bin/bash

# Script untuk rebuild dan test AirScreen dengan logging lengkap
# Dibuat untuk debugging masalah autentikasi AirPlay

echo "=========================================="
echo "AirScreen Rebuild & Test Script"
echo "=========================================="
echo ""

# Warna untuk output
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
NC='\033[0m' # No Color

# Step 1: Clean build
echo -e "${YELLOW}[1/4] Cleaning build...${NC}"
cd android
./gradlew clean
cd ..
echo -e "${GREEN}✓ Clean complete${NC}"
echo ""

# Step 2: Rebuild app
echo -e "${YELLOW}[2/4] Building app...${NC}"
npx expo run:android --device
if [ $? -ne 0 ]; then
    echo -e "${RED}✗ Build failed!${NC}"
    exit 1
fi
echo -e "${GREEN}✓ Build complete${NC}"
echo ""

# Step 3: Wait for app to start
echo -e "${YELLOW}[3/4] Waiting for app to start (10 seconds)...${NC}"
sleep 10
echo -e "${GREEN}✓ App should be running now${NC}"
echo ""

# Step 4: Start monitoring
echo -e "${YELLOW}[4/4] Starting log monitor...${NC}"
echo -e "${GREEN}Monitoring logs for: NativeAp2Auth, RtspServer, AirPlayReceiverEngine${NC}"
echo ""
echo "=========================================="
echo "LOGS (Press Ctrl+C to stop)"
echo "=========================================="
echo ""

adb logcat -c  # Clear old logs
adb logcat | grep -E "(NativeAp2Auth|RtspServer|AirPlayReceiverEngine)"

#!/bin/bash

# Quick rebuild - hanya rebuild module yang berubah tanpa full clean

echo "=========================================="
echo "Quick Rebuild AirScreen"
echo "=========================================="
echo ""

GREEN='\033[0;32m'
YELLOW='\033[1;33m'
NC='\033[0m'

echo -e "${YELLOW}[1/3] Stopping app...${NC}"
adb shell am force-stop wahyu.airscreen
sleep 1
echo -e "${GREEN}✓ Done${NC}"
echo ""

echo -e "${YELLOW}[2/3] Rebuilding...${NC}"
npx expo run:android --device
if [ $? -ne 0 ]; then
    echo "Build failed!"
    exit 1
fi
echo -e "${GREEN}✓ Done${NC}"
echo ""

echo -e "${YELLOW}[3/3] Starting monitor...${NC}"
sleep 3
echo -e "${GREEN}✓ Ready${NC}"
echo ""
echo "=========================================="
echo "LOGS - Connect dari Mac sekarang"
echo "=========================================="
echo ""

adb logcat -c
adb logcat | grep -E "(NativeAp2Auth|RtspServer)"

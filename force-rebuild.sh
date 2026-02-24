#!/bin/bash

# Force rebuild untuk memastikan semua perubahan kode ter-compile

echo "=========================================="
echo "Force Rebuild AirScreen"
echo "=========================================="
echo ""

RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
NC='\033[0m'

# Step 1: Kill running app
echo -e "${YELLOW}[1/6] Stopping app...${NC}"
adb shell am force-stop wahyu.airscreen
sleep 2
echo -e "${GREEN}✓ App stopped${NC}"
echo ""

# Step 2: Clean Gradle cache
echo -e "${YELLOW}[2/6] Cleaning Gradle cache...${NC}"
cd android
./gradlew clean
./gradlew cleanBuildCache
cd ..
echo -e "${GREEN}✓ Gradle cache cleaned${NC}"
echo ""

# Step 3: Clean node modules build cache
echo -e "${YELLOW}[3/6] Cleaning node build cache...${NC}"
rm -rf node_modules/.cache
rm -rf .expo
echo -e "${GREEN}✓ Node cache cleaned${NC}"
echo ""

# Step 4: Rebuild native modules
echo -e "${YELLOW}[4/6] Rebuilding native modules...${NC}"
cd android
./gradlew :app:assembleDebug --rerun-tasks
if [ $? -ne 0 ]; then
    echo -e "${RED}✗ Build failed!${NC}"
    cd ..
    exit 1
fi
cd ..
echo -e "${GREEN}✓ Native modules rebuilt${NC}"
echo ""

# Step 5: Install to device
echo -e "${YELLOW}[5/6] Installing to device...${NC}"
npx expo run:android --device --no-build-cache
if [ $? -ne 0 ]; then
    echo -e "${RED}✗ Install failed!${NC}"
    exit 1
fi
echo -e "${GREEN}✓ App installed${NC}"
echo ""

# Step 6: Wait and start monitoring
echo -e "${YELLOW}[6/6] Starting log monitor...${NC}"
sleep 5
echo -e "${GREEN}✓ Ready to test${NC}"
echo ""
echo "=========================================="
echo "MONITORING LOGS"
echo "=========================================="
echo ""
echo "Cari log ini untuk konfirmasi kode baru:"
echo "  - 'Pair-Setup state: M1'"
echo "  - 'Saving pairing for controller'"
echo "  - 'Pairing saved. Total pairings: 1'"
echo ""
echo "Jika masih muncul 'WORKAROUND', rebuild gagal!"
echo ""
echo "Press Ctrl+C to stop monitoring"
echo ""

adb logcat -c
adb logcat | grep -E "(NativeAp2Auth|RtspServer|AirPlayReceiverEngine)"

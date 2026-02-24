#!/bin/bash

# Build APK only without installing

echo "=========================================="
echo "Building AirScreen APK"
echo "=========================================="
echo ""

GREEN='\033[0;32m'
YELLOW='\033[1;33m'
RED='\033[0;31m'
NC='\033[0m'

echo -e "${YELLOW}Building...${NC}"
npx expo run:android --no-build-cache --no-install

if [ $? -ne 0 ]; then
    echo -e "${RED}Build failed!${NC}"
    exit 1
fi

echo ""
echo -e "${GREEN}✓ Build SUCCESS${NC}"
echo ""
echo "APK location:"
find android/app/build/outputs/apk -name "*.apk" -type f
echo ""
echo "To install manually:"
echo "  adb install -r android/app/build/outputs/apk/debug/app-debug.apk"

# Quick Start - Testing Autentikasi AirScreen

## ⚠️ PENTING: Kode Belum Ter-compile!

Log menunjukkan app masih versi lama dengan workaround. Perlu **force rebuild**.

## Status
✅ Kode sudah dibersihkan dari workaround
✅ Autentikasi native AP2 aktif
✅ Logging lengkap sudah ditambahkan
❌ **Perlu force rebuild agar perubahan ter-compile**

## Force Rebuild (WAJIB!)

### 1. Force Rebuild
```bash
./force-rebuild.sh
```

Script ini akan:
- Stop app
- Clean Gradle cache lengkap
- Clean node cache
- Force recompile semua file
- Install ke device
- Monitor logs otomatis

**ATAU manual:**
```bash
adb shell am force-stop wahyu.airscreen
cd android && ./gradlew clean cleanBuildCache && cd ..
rm -rf node_modules/.cache .expo
cd android && ./gradlew :app:assembleDebug --rerun-tasks && cd ..
npx expo run:android --device --no-build-cache
```

### 2. Verifikasi Rebuild Berhasil

Setelah rebuild, cek log. HARUS muncul:
```
D/NativeAp2Auth: AP2 auth request: /pair-verify
D/NativeAp2Auth: Pair-Verify state: M1
```

Jika masih muncul `"WORKAROUND: Skipping authentication"` = rebuild gagal!

### 3. Connect dari Mac
- Buka Control Center
- Klik Screen Mirroring
- Pilih "AirScreen-Android"

### 4. Cek Pairing
```bash
./check-pairing.sh
```

## Yang Harus Dicari di Log

### ✅ Log Kode Baru (HARUS muncul):
```
D/NativeAp2Auth: AP2 auth request: /pair-setup
D/NativeAp2Auth: Pair-Setup state: M1
D/NativeAp2Auth: Pair-Setup state: M3
D/NativeAp2Auth: Pair-Setup state: M5
D/NativeAp2Auth: Pair-Setup M5: Processing pairing request
D/NativeAp2Auth: Saving pairing for controller: xxx
D/NativeAp2Auth: Pairing saved. Total pairings: 1
```

### ❌ Log Kode Lama (TIDAK BOLEH muncul):
```
D/RtspServer: WORKAROUND: Skipping authentication
```

Jika masih muncul WORKAROUND, baca `REBUILD_INSTRUCTIONS.md`.

## Dokumentasi Lengkap

- `TESTING_GUIDE.md` - Panduan testing lengkap dengan analisis log
- `DIAGNOSIS_FINAL.md` - Analisis masalah detail
- `PENJELASAN_PAIR_FLOW.md` - Penjelasan flow pairing AirPlay

## Troubleshooting Cepat

**Build gagal?**
```bash
cd android && ./gradlew clean && cd ..
```

**Device tidak terdeteksi?**
```bash
adb devices
```

**Log tidak muncul?**
```bash
adb logcat -c  # clear old logs
adb logcat | grep -E "(NativeAp2Auth|RtspServer)"
```

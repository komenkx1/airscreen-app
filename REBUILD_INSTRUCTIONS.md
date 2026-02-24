# Instruksi Rebuild - PENTING!

## Masalah Saat Ini

Log menunjukkan app yang running masih **versi lama** dengan workaround:
```
D RtspServer: WORKAROUND: Skipping authentication for /pair-setup
```

Kode baru **tidak ada log ini**. Artinya perubahan belum ter-compile.

## Bukti Kode Belum Ter-compile

❌ Tidak ada log `NativeAp2Auth: Pair-Setup state: M1`
❌ Tidak ada log `NativeAp2Auth: Saving pairing for controller`
❌ Masih ada log `WORKAROUND: Skipping authentication`
❌ File pairing tidak tersimpan di SharedPreferences

## Solusi: Force Rebuild

### Opsi 1: Gunakan Script (RECOMMENDED)

```bash
./force-rebuild.sh
```

Script ini akan:
1. Stop app yang running
2. Clean Gradle cache lengkap
3. Clean node cache
4. Rebuild dengan `--rerun-tasks` (force recompile)
5. Install ke device
6. Monitor logs

### Opsi 2: Manual

```bash
# 1. Stop app
adb shell am force-stop wahyu.airscreen

# 2. Clean everything
cd android
./gradlew clean
./gradlew cleanBuildCache
cd ..
rm -rf node_modules/.cache
rm -rf .expo

# 3. Rebuild dengan force
cd android
./gradlew :app:assembleDebug --rerun-tasks
cd ..

# 4. Install
npx expo run:android --device --no-build-cache

# 5. Monitor
adb logcat -c
adb logcat | grep -E "(NativeAp2Auth|RtspServer)"
```

## Verifikasi Rebuild Berhasil

Setelah rebuild, connect dari Mac dan cek log:

### ✅ Log yang HARUS muncul (kode baru):
```
D/NativeAp2Auth: AP2 auth request: /pair-verify
D/NativeAp2Auth: Pair-Verify state: M1
D/NativeAp2Auth: Pair-Verify state: M3
D/NativeAp2Auth: Pair-Verify M3: Looking for pairing with ID: xxx
W/NativeAp2Auth: Pairing not found for key: xxx

D/NativeAp2Auth: AP2 auth request: /pair-setup
D/NativeAp2Auth: Pair-Setup state: M1
D/NativeAp2Auth: Pair-Setup state: M3
D/NativeAp2Auth: Pair-Setup state: M5
D/NativeAp2Auth: Pair-Setup M5: Processing pairing request
D/NativeAp2Auth: Saving pairing for controller: xxx (key: yyy)
D/NativeAp2Auth: Pairing saved. Total pairings: 1
```

### ❌ Log yang TIDAK BOLEH muncul (kode lama):
```
D/RtspServer: WORKAROUND: Skipping authentication
```

## Troubleshooting

### Masih muncul "WORKAROUND" setelah rebuild?

Kemungkinan:
1. **Gradle cache tidak terhapus** - Coba hapus manual:
   ```bash
   rm -rf android/.gradle
   rm -rf android/app/build
   rm -rf ~/.gradle/caches
   ```

2. **Multiple devices connected** - Pastikan hanya 1 device:
   ```bash
   adb devices
   # Jika ada lebih dari 1, disconnect yang lain
   ```

3. **App tidak ter-install ulang** - Uninstall manual:
   ```bash
   adb uninstall wahyu.airscreen
   # Lalu rebuild lagi
   ```

### Build error?

Jika ada error saat build, share error messagenya.

## Setelah Rebuild Berhasil

1. Connect dari Mac
2. Cek log untuk `"Saving pairing for controller"`
3. Jalankan `./check-pairing.sh` untuk verifikasi pairing tersimpan
4. Connect lagi dari Mac untuk test pair-verify

## Kenapa Ini Terjadi?

Gradle kadang tidak detect perubahan di file Kotlin, terutama jika:
- File di-edit saat app running
- Cache tidak di-clear setelah perubahan besar
- Build incremental skip file yang sebenarnya berubah

Solusinya: **Force rebuild dengan clean cache**.

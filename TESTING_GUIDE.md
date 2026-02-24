# Panduan Testing AirScreen - Autentikasi Fixed

## Status Kode
✅ Semua workaround telah dihapus
✅ Autentikasi native AP2 aktif dengan logging lengkap
✅ Feature flags sudah benar

## Langkah Testing

### 1. Rebuild Aplikasi

Gunakan script otomatis:
```bash
./rebuild-and-test.sh
```

Atau manual:
```bash
# Clean build
cd android && ./gradlew clean && cd ..

# Rebuild dan install
npx expo run:android --device

# Monitor logs
adb logcat -c
adb logcat | grep -E "(NativeAp2Auth|RtspServer|AirPlayReceiverEngine)"
```

### 2. Test Koneksi dari Mac

1. Buka Control Center di Mac
2. Klik Screen Mirroring
3. Pilih "AirScreen-Android"
4. Tunggu proses koneksi

### 3. Analisis Log

#### Log yang Diharapkan - Koneksi Pertama (Pair-Setup)

```
D/AirPlayReceiverEngine: Starting AirPlay receiver: AirScreen-Android (02:11:22:33:44:55)
D/AirPlayReceiverEngine: Using native AP2 auth provider
D/RtspServer: RTSP server started on port 7000
D/RtspServer: RTSP client connected from /192.168.0.106:xxxxx
D/RtspServer: RTSP Request: GET /info
D/RtspServer: RTSP Response: GET /info -> 200

D/RtspServer: RTSP Request: POST /pair-verify
D/NativeAp2Auth: AP2 auth request: /pair-verify
D/NativeAp2Auth: Pair-Verify state: M1
D/RtspServer: Auth /pair-verify -> 200
D/RtspServer: RTSP Response: POST /pair-verify -> 200

D/RtspServer: RTSP Request: POST /pair-verify
D/NativeAp2Auth: AP2 auth request: /pair-verify
D/NativeAp2Auth: Pair-Verify state: M3
D/NativeAp2Auth: Pair-Verify M3: Looking for pairing with ID: xxx
W/NativeAp2Auth: Pairing not found for key: xxx
D/RtspServer: Auth /pair-verify -> 200
D/RtspServer: RTSP Response: POST /pair-verify -> 200

D/RtspServer: RTSP Request: POST /pair-setup
D/NativeAp2Auth: AP2 auth request: /pair-setup
D/NativeAp2Auth: Pair-Setup state: M1
D/RtspServer: Auth /pair-setup -> 200
D/RtspServer: RTSP Response: POST /pair-setup -> 200

D/RtspServer: RTSP Request: POST /pair-setup
D/NativeAp2Auth: AP2 auth request: /pair-setup
D/NativeAp2Auth: Pair-Setup state: M3
D/RtspServer: Auth /pair-setup -> 200
D/RtspServer: RTSP Response: POST /pair-setup -> 200

D/RtspServer: RTSP Request: POST /pair-setup
D/NativeAp2Auth: AP2 auth request: /pair-setup
D/NativeAp2Auth: Pair-Setup state: M5
D/NativeAp2Auth: Pair-Setup M5: Processing pairing request
D/NativeAp2Auth: Saving pairing for controller: xxx (key: yyy)
D/NativeAp2Auth: Pairing saved. Total pairings: 1
D/RtspServer: Auth /pair-setup -> 200
D/RtspServer: RTSP Response: POST /pair-setup -> 200
```

**PENTING:** Setelah pair-setup M5, Mac HARUS reconnect dan lanjut ke SETUP/RECORD.

#### Log yang Diharapkan - Koneksi Kedua (Pair-Verify Berhasil)

```
D/RtspServer: RTSP client connected from /192.168.0.106:xxxxx
D/RtspServer: RTSP Request: GET /info
D/RtspServer: RTSP Response: GET /info -> 200

D/RtspServer: RTSP Request: POST /pair-verify
D/NativeAp2Auth: AP2 auth request: /pair-verify
D/NativeAp2Auth: Pair-Verify state: M1
D/RtspServer: Auth /pair-verify -> 200
D/RtspServer: RTSP Response: POST /pair-verify -> 200

D/RtspServer: RTSP Request: POST /pair-verify
D/NativeAp2Auth: AP2 auth request: /pair-verify
D/NativeAp2Auth: Pair-Verify state: M3
D/NativeAp2Auth: Pair-Verify M3: Looking for pairing with ID: xxx
D/NativeAp2Auth: Pair-Verify M3: Available pairings: yyy
D/NativeAp2Auth: Pair-Verify M3: Pairing found, verifying signature
D/RtspServer: Auth /pair-verify -> 200
D/RtspServer: RTSP Response: POST /pair-verify -> 200

D/RtspServer: RTSP Request: SETUP
D/RtspServer: RTSP Response: SETUP -> 200

D/RtspServer: RTSP Request: RECORD
D/RtspServer: RTSP Response: RECORD -> 200

D/H264RtpReceiver: First RTP packet received
```

### 4. Cek Pairing Storage

Setelah koneksi pertama, cek apakah pairing tersimpan:

```bash
./check-pairing.sh
```

Atau manual:
```bash
adb shell run-as wahyu.airscreen cat /data/data/wahyu.airscreen/shared_prefs/airscreen_ap2_auth.xml
```

Output yang diharapkan:
```xml
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <string name="accessory_ltsk">base64_encoded_key...</string>
    <string name="pairings_json">[{"id":"base64...","ltpk":"base64...","permissions":1}]</string>
</map>
```

## Diagnosis Masalah

### Masalah 1: Pairing Tidak Tersimpan

**Gejala:**
- Log menunjukkan "Saving pairing for controller"
- Tapi `check-pairing.sh` tidak menemukan file atau file kosong
- Setiap koneksi selalu pair-setup, tidak pernah pair-verify saja

**Penyebab Potensial:**
1. SharedPreferences tidak persist
2. Context salah
3. Permission issue

**Solusi:**
Cek log untuk error saat save, dan pastikan tidak ada app data clearing.

### Masalah 2: Pair-Verify Gagal Meskipun Pairing Tersimpan

**Gejala:**
- `check-pairing.sh` menunjukkan pairing tersimpan
- Log menunjukkan "Pairing found, verifying signature"
- Tapi Mac tetap fallback ke pair-setup

**Penyebab Potensial:**
1. Signature verification gagal
2. Controller ID tidak match
3. TLV encoding salah

**Solusi:**
Perlu debug lebih dalam di signature verification.

### Masalah 3: Mac Disconnect Setelah Pair-Setup

**Gejala:**
- Pair-setup berhasil (M1→M3→M5 complete)
- Log menunjukkan "Pairing saved"
- Tapi Mac langsung disconnect
- Tidak ada request SETUP/RECORD

**Penyebab Potensial:**
1. Mac mendeteksi error di encrypted response
2. Mac menunggu FairPlay setup tambahan
3. Response header tidak sesuai ekspektasi Mac

**Solusi:**
Ini masalah yang sedang kita hadapi. Perlu analisis lebih lanjut.

## Kemungkinan Root Cause

Berdasarkan log sebelumnya, masalahnya adalah:

**Mac tidak reconnect setelah pair-setup berhasil.**

Ini bisa karena:

1. **Transient Pairing Flag**: Mac mengirim flag "transient" yang artinya pairing tidak boleh disimpan. Tapi kita sudah save anyway.

2. **FairPlay Setup Incomplete**: Mac mungkin mengharapkan FairPlay setup yang lebih lengkap sebelum bisa streaming.

3. **Response Format**: Ada sesuatu di response pair-setup M6 yang membuat Mac tidak puas.

## Next Steps

1. **Rebuild dan test** dengan logging baru
2. **Share log lengkap** dari koneksi pertama
3. **Cek pairing storage** dengan `check-pairing.sh`
4. Jika pairing tersimpan tapi Mac tetap disconnect, kita perlu:
   - Analisis response pair-setup M6 lebih detail
   - Cek apakah ada FairPlay setup yang kurang
   - Compare dengan implementasi AirPlay receiver lain yang berhasil

## Tools

- `rebuild-and-test.sh` - Rebuild dan monitor logs otomatis
- `check-pairing.sh` - Cek apakah pairing tersimpan
- `monitor-connection.sh` - Monitor logs saja (tanpa rebuild)

## Referensi

- `DIAGNOSIS_FINAL.md` - Analisis masalah lengkap
- `PENJELASAN_PAIR_FLOW.md` - Penjelasan flow pairing AirPlay
- `README_AIRSCREEN_IMPLEMENTATION.md` - Dokumentasi implementasi

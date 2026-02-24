# Diagnosis Final: AirScreen Connection Issue

## Masalah Utama
**Sinyal AirScreen muncul tapi gagal connect** karena Mac tidak bisa melanjutkan ke tahap streaming setelah authentication.

## Root Cause
Dari analisis log, masalahnya adalah **Pairing Loop**:
1. Mac mencoba pair-verify → GAGAL
2. Mac fallback ke pair-setup → BERHASIL (status 200)
3. Koneksi ditutup setelah pair-setup
4. Mac tidak reconnect untuk mulai streaming
5. **Saat connect lagi, Mac lupa pairing dan ulangi dari awal**

## Kemungkinan Penyebab

### 1. Pairing Tidak Tersimpan di Android (PALING MUNGKIN)
**Gejala:**
- Setiap connect selalu pair-setup, tidak pernah pair-verify saja
- Tidak ada log "Saving pairing for controller" (belum rebuild)

**Penyebab Potensial:**
- SharedPreferences tidak persist
- Context yang salah saat save
- Permission issue untuk write SharedPreferences
- App data di-clear setiap restart

**Solusi:**
```kotlin
// Cek di NativeAp2AuthProvider.kt
private val prefs = context.applicationContext.getSharedPreferences(
  PREFS_NAME, 
  Context.MODE_PRIVATE  // ← Pastikan ini MODE_PRIVATE, bukan MODE_WORLD_READABLE
)
```

### 2. Pair-Verify Selalu Return Error
**Gejala:**
- Mac mencoba pair-verify 2x sebelum fallback ke pair-setup
- Response 200 tapi Mac tidak terima sebagai success

**Penyebab Potensial:**
- TLV encoding salah
- Signature verification gagal
- Controller ID tidak match
- Response header salah (Content-Type, dll)

**Solusi:**
Tambahkan logging detail di pair-verify M1 dan M3

### 3. Mac Menunggu Request Lain Setelah Pair-Setup
**Gejala:**
- Pair-setup berhasil (200) tapi koneksi langsung ditutup
- Tidak ada request SETUP/RECORD

**Penyebab Potensial:**
- Mac menunggu FairPlay setup yang lebih lengkap
- Mac menunggu response header tertentu
- Mac mendeteksi error di encrypted payload

**Solusi:**
Cek implementasi FairPlay setup

### 4. Transient Pairing Flag
**Gejala:**
- Pair-setup berhasil tapi tidak persist

**Penyebab:**
Di pair-setup M1, ada flag `transient`:
```kotlin
val transient = (flagsValue and Ap2Tlv8.Flag.TRANSIENT) != 0
```

Jika Mac mengirim flag TRANSIENT, pairing tidak akan disimpan (by design).

**Solusi:**
Log flag ini dan jika transient=true, ignore flag dan save anyway untuk testing.

## Action Items

### Immediate (Rebuild Required)
1. **Rebuild app** dengan logging baru
2. **Test lagi** dan cek log untuk:
   - "Saving pairing for controller: XXX"
   - "Pair-Verify M3: Looking for pairing with ID: XXX"
   - "Pair-Setup M5: Processing pairing request"

### Debug Commands
```bash
# Rebuild
npx expo run:android --device

# Monitor dengan filter spesifik
adb logcat | grep -E "(NativeAp2Auth|RtspServer)"

# Cek SharedPreferences setelah pair-setup
adb shell run-as wahyu.airscreen ls -la /data/data/wahyu.airscreen/shared_prefs/
adb shell run-as wahyu.airscreen cat /data/data/wahyu.airscreen/shared_prefs/airscreen_ap2_auth.xml
```

### Expected Log Sequence (Setelah Rebuild)
```
# First connection (pair-setup)
D/RtspServer: RTSP client connected
D/RtspServer: RTSP Request: POST /pair-verify
D/NativeAp2Auth: Pair-Verify state: M1
D/NativeAp2Auth: Pair-Verify M3: Looking for pairing with ID: XXX
W/NativeAp2Auth: Pairing not found for key: XXX
D/RtspServer: RTSP Response: POST /pair-verify -> 200 (with error TLV)
D/RtspServer: RTSP Request: POST /pair-setup
D/NativeAp2Auth: Pair-Setup state: M1
D/NativeAp2Auth: Pair-Setup state: M3
D/NativeAp2Auth: Pair-Setup state: M5
D/NativeAp2Auth: Pair-Setup M5: Processing pairing request
D/NativeAp2Auth: Saving pairing for controller: XXX (key: YYY)
D/NativeAp2Auth: Pairing saved. Total pairings: 1
D/RtspServer: Client disconnected after 6 requests

# Second connection (should use pair-verify)
D/RtspServer: RTSP client connected
D/RtspServer: RTSP Request: POST /pair-verify
D/NativeAp2Auth: Pair-Verify state: M1
D/NativeAp2Auth: Pair-Verify M3: Looking for pairing with ID: XXX
D/NativeAp2Auth: Pair-Verify M3: Available pairings: YYY
D/NativeAp2Auth: Pair-Verify M3: Pairing found, verifying signature
D/RtspServer: RTSP Response: POST /pair-verify -> 200
D/RtspServer: RTSP Request: SETUP
D/RtspServer: RTSP Request: RECORD
D/H264RtpReceiver: First RTP packet received
```

## Workaround Sementara

Jika masalah persist, kita bisa implement "no-auth mode" untuk testing:

```kotlin
// Di RtspServer.kt, tambahkan flag
private val skipAuth = true  // untuk testing

// Di buildResponse
method == "POST" && isAuthPath(route) -> {
  if (skipAuth) {
    // Return success tanpa auth
    RtspResponse(statusCode = 200)
  } else {
    val authResult = authProvider.handle(route, headers, body)
    RtspResponse(...)
  }
}
```

Tapi ini TIDAK AMAN untuk production!

## Next Steps

1. **Rebuild** dengan logging baru
2. **Test** dan share log lengkap dengan filter `NativeAp2Auth|RtspServer`
3. **Cek SharedPreferences** setelah pair-setup
4. Jika pairing tersimpan tapi pair-verify tetap gagal, kita debug signature verification
5. Jika pairing tidak tersimpan, kita fix persistence issue

# Current Issue: Mac Tidak Mengirim Pair-Setup M5

## Status Debugging

✅ Kode ter-compile dengan benar
✅ Logging lengkap aktif
✅ SRP verification SUCCESS
❌ Mac tidak mengirim M5 setelah menerima M4

## Log Analysis

### Flow yang Terjadi

```
1. Mac → Android: GET /info (200 OK)
2. Mac → Android: POST /pair-verify M1 (200 OK, no pairing found)
3. Mac → Android: POST /pair-verify M1 lagi (200 OK, no pairing found)
4. Mac → Android: POST /pair-setup M1 (200 OK)
   - Setup code: 3939
   - Flags: 16 (transient: true)
5. Mac → Android: POST /pair-setup M3 (200 OK)
   - SRP verification: SUCCESS ✅
6. Mac: Timeout setelah 5 detik ❌
7. Connection closed
```

### Key Findings

1. **Transient Pairing**: Mac mengirim flag `transient: true`
   - Artinya: Pairing tidak disimpan (temporary)
   - Tapi Mac tetap harus mengirim M5 untuk complete handshake

2. **SRP Verification SUCCESS**: Autentikasi berhasil
   - Client public key: 384 bytes ✅
   - Client proof: 64 bytes ✅
   - Server proof: 64 bytes ✅
   - Verification: SUCCESS ✅

3. **Mac Tidak Mengirim M5**: Setelah menerima M4, Mac diam selama 5 detik lalu timeout

## Kemungkinan Penyebab

### 1. Socket Timeout Terlalu Pendek (MOST LIKELY)

Socket timeout kita 5 detik. Mac mungkin butuh waktu lebih lama untuk:
- Process M4 response
- Generate M5 request
- Atau Mac menunggu user input (PIN/password)

**Solusi**: Tingkatkan timeout ke 30 detik

### 2. Mac Tidak Puas dengan M4 Response

Kemungkinan:
- TLV encoding salah
- Response header tidak sesuai
- Proof calculation salah (tapi verification SUCCESS, jadi unlikely)

**Solusi**: Compare dengan implementasi lain yang berhasil

### 3. Transient Pairing Tidak Didukung Penuh

Mac mengirim `transient: true` tapi kita mungkin tidak handle dengan benar.

**Solusi**: Cek apakah ada special handling untuk transient pairing

### 4. Mac Mengharapkan FairPlay Setup Dulu

Beberapa Mac mungkin mengharapkan FairPlay setup sebelum pair-setup.

**Solusi**: Cek apakah ada request `/fp-setup` yang kita miss

## Changes Made

### 1. Increased Socket Timeout

```kotlin
// RtspServer.kt
socket.soTimeout = 30000  // Was 5000
```

### 2. Added Detailed Logging

```kotlin
// NativeAp2AuthProvider.kt
Log.d(TAG, "Pair-Setup state: M$state (body size: ${requestBody.size} bytes)")
Log.d(TAG, "Pair-Setup M1: Starting SRP with setup code: $setupCode")
Log.d(TAG, "Pair-Setup M1: Flags value: $flagsValue, transient: $transient")
Log.d(TAG, "Pair-Setup M3: SRP verification SUCCESS")

// RtspServer.kt
Log.d(TAG, "  Body size: ${body.size} bytes")
```

## Next Steps

### Test 1: Dengan Timeout Lebih Lama

```bash
./quick-rebuild.sh
```

Cek apakah Mac akhirnya mengirim M5 setelah timeout dinaikkan.

**Expected**: 
- Jika Mac mengirim M5: Log akan muncul `"Pair-Setup state: M5"`
- Jika Mac tetap timeout: Masalah bukan di timeout

### Test 2: Cek Request Body Size

Dari log baru, cek:
- Apakah ada request dengan body size besar setelah M3?
- Apakah Mac mengirim request lain yang kita tidak handle?

### Test 3: Compare dengan Implementasi Lain

Cek implementasi AirPlay receiver lain:
- [UxPlay](https://github.com/FDH2/UxPlay)
- [RPiPlay](https://github.com/FD-/RPiPlay)
- [AirPlay2-Receiver](https://github.com/openairplay/airplay2-receiver)

Bandingkan:
- Response format M4
- Handling transient pairing
- Socket timeout settings

## Possible Solutions

### Solution A: Disable Transient Pairing

Force save pairing even if transient flag is set:

```kotlin
// In handlePairSetupM1
val transient = false  // Always false, ignore Mac's flag
```

### Solution B: Return Error for Transient Pairing

Tell Mac we don't support transient pairing:

```kotlin
// In handlePairSetupM1
if (transient) {
  Log.w(TAG, "Transient pairing not supported")
  return tlvErrorResponse(Ap2Tlv8.State.M2, Ap2Tlv8.Error.UNAVAILABLE, contentType)
}
```

### Solution C: Implement PIN-based Pairing

Mac might be waiting for PIN display/input:

```kotlin
// Show PIN on Android screen
// Wait for Mac to send M5 with PIN
```

## References

- [HAP Specification](https://developer.apple.com/homekit/specification/)
- [SRP Protocol](https://en.wikipedia.org/wiki/Secure_Remote_Password_protocol)
- [AirPlay 2 Protocol Analysis](https://emanuelecozzi.net/docs/airplay2)

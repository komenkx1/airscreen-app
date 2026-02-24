# Penjelasan AirPlay Pairing Flow

## Yang Terjadi di Log Anda:

```
RTSP Request: POST /pair-verify  (2x)
RTSP Request: POST /pair-setup   (2x)
```

## Ini NORMAL! Berikut Penjelasannya:

### Flow 1: Pair-Verify Gagal (Device Belum Paired)
1. Mac mencoba `/pair-verify` dulu (cek apakah sudah pernah paired)
2. Pair-verify gagal karena Mac belum pernah paired dengan device ini
3. Mac fallback ke `/pair-setup` (pairing baru)

### Flow 2: Pair-Setup Berhasil
1. Mac melakukan pair-setup M1, M3, M5
2. Android response dengan M2, M4, M6
3. Pairing credentials disimpan di kedua device
4. **Koneksi ditutup setelah pair-setup selesai** ← INI NORMAL!

### Flow 3: Reconnect dengan Pair-Verify (Seharusnya)
Setelah pair-setup berhasil, Mac harus:
1. **Reconnect** ke Android
2. Melakukan `/pair-verify` (kali ini berhasil karena sudah paired)
3. Lanjut ke `SETUP` → `RECORD` → mulai streaming

## Masalah: Mac Tidak Reconnect

Dari log Anda, Mac berhenti setelah pair-setup dan tidak reconnect. Ini bisa karena:

### 1. Mac Menunggu Sesuatu Sebelum Reconnect
Kemungkinan Mac menunggu:
- Response header tertentu
- Delay timeout
- User action

### 2. Pairing Tidak Tersimpan dengan Benar
Cek apakah pairing tersimpan di Android:
```bash
adb shell run-as wahyu.airscreen cat /data/data/wahyu.airscreen/shared_prefs/airscreen_ap2_auth.xml
```

### 3. Mac Mendeteksi Error di Response
Meskipun status code 200, mungkin ada issue di:
- TLV encoding
- Signature verification
- Encrypted payload

## Cara Test:

### Test 1: Cek Apakah Pairing Tersimpan
Setelah pair-setup, restart app dan coba connect lagi. Jika pairing tersimpan, log harus menunjukkan:
```
RTSP Request: POST /pair-verify  (berhasil, tidak fallback ke pair-setup)
RTSP Request: SETUP
RTSP Request: RECORD
```

### Test 2: Force Pair-Verify
Hapus pairing di Mac:
1. System Settings > General > AirDrop & Handoff
2. Atau hapus di Keychain Access

Lalu coba connect lagi.

### Test 3: Monitor Lebih Lama
Tunggu 5-10 detik setelah pair-setup. Mac mungkin delay sebelum reconnect.

## Solusi Sementara: Skip Pairing

Jika ingin test streaming tanpa pairing yang kompleks, kita bisa:
1. Disable authentication requirement
2. Atau implement "no-auth" mode untuk development

Tapi ini tidak recommended untuk production karena security.

## Next Steps:

1. **Rebuild app** dengan logging tambahan yang sudah saya buat
2. **Test lagi** dan lihat apakah ada log "Client disconnected after X requests"
3. **Tunggu 10 detik** setelah pair-setup, lihat apakah Mac reconnect
4. **Share log lengkap** termasuk beberapa detik setelah pair-setup selesai

Jalankan:
```bash
npx expo run:android --device
./monitor-connection.sh
```

Lalu coba connect dari Mac dan tunggu 10-15 detik.

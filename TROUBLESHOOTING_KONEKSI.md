# Troubleshooting Koneksi AirScreen

## Masalah: Sinyal AirScreen Muncul Tapi Gagal Connect

### Langkah Debugging

Setelah menambahkan logging yang lebih detail, jalankan aplikasi dan cek logcat Android:

```bash
adb logcat | grep -E "(AirPlay|RTSP|RTP|Bonjour|H264)"
```

### Kemungkinan Penyebab & Solusi

#### 1. Port Sudah Terpakai
**Gejala:** Log menunjukkan error "Failed to start RTSP server on port 7000" atau "Failed to start RTP receiver on port 5004"

**Solusi:**
- Ganti port di `App.tsx` atau `app.config.js`:
```tsx
<AirPlayReceiverSurface
  airPlayPort={7001}  // ganti dari 7000
  rtpPort={5005}      // ganti dari 5004
  ...
/>
```

#### 2. Masalah Autentikasi AP2
**Gejala:** 
- Log menunjukkan "AP2 auth request: /pair-verify" tapi tidak ada log "RTSP Response"
- Atau status code 500/502 pada auth endpoint

**Solusi A - Gunakan Native Auth (Recommended):**
```tsx
<AirPlayReceiverSurface
  ap2AuthProxyBaseUrl={null}  // atau hapus prop ini
  ...
/>
```

**Solusi B - Jika Pakai Proxy, Pastikan Proxy Jalan:**
```bash
# Terminal 1: Jalankan proxy
python3 scripts/ap2_auth_proxy.py --host 127.0.0.1 --port 7111

# Terminal 2: Forward port via ADB
adb reverse tcp:7111 tcp:7111
```

#### 3. Surface Belum Siap
**Gejala:** Log menunjukkan "Cannot create decoder: surface not attached yet"

**Solusi:** Ini normal saat startup. Decoder akan dibuat otomatis saat surface ready. Tapi jika terus muncul, cek:
- Pastikan `NativeAirPlayReceiverView` di-render dengan benar
- Cek tidak ada error di React Native layer

#### 4. Permissions Tidak Granted
**Gejala:** Bonjour service tidak muncul di network

**Solusi:**
```bash
# Rebuild app untuk apply permissions
npx expo prebuild --clean
npx expo run:android
```

Atau manual grant di Settings > Apps > [Your App] > Permissions

#### 5. Multicast Lock Gagal
**Gejala:** Device tidak muncul di AirPlay list di Mac/iOS

**Solusi:**
- Pastikan WiFi aktif (bukan mobile data)
- Pastikan Mac dan Android di network WiFi yang sama
- Beberapa router memblok multicast/mDNS - coba router lain atau hubungkan langsung

#### 6. Firewall Memblok Koneksi
**Gejala:** 
- Log menunjukkan "RTSP server started on port 7000"
- Tapi tidak ada log "RTSP client connected"

**Solusi:**
- Matikan firewall sementara di Mac untuk testing
- Atau tambahkan rule untuk allow incoming connection ke port 7000

### Cara Cek Koneksi Manual

#### Test 1: Cek Bonjour Service
Di Mac, jalankan:
```bash
dns-sd -B _airplay._tcp
```

Harus muncul device name Anda. Jika tidak muncul, masalah di Bonjour publisher.

#### Test 2: Cek RTSP Server
```bash
# Ganti 192.168.1.100 dengan IP Android Anda
curl -v http://192.168.1.100:7000/info
```

Harus return XML response. Jika connection refused, RTSP server tidak jalan.

#### Test 3: Cek Port Terbuka
```bash
# Di Android via adb shell
adb shell netstat -an | grep -E "(7000|5004)"
```

Harus muncul LISTEN state untuk kedua port.

### Log yang Normal

Saat koneksi berhasil, Anda harus melihat urutan log seperti ini:

```
D/AirPlayReceiverEngine: Starting AirPlay receiver: AirScreen-Android (02:11:22:33:44:55) on ports RTSP=7000 RTP=5004
D/AirPlayReceiverEngine: Using native AP2 auth provider
D/H264RtpReceiver: RTP receiver started on port 5004
D/RtspServer: RTSP server started on port 7000
D/AirPlayBonjour: Bonjour services published on 192.168.1.100:7000
D/AirPlayReceiverEngine: AirPlay receiver started successfully
W/AirPlayReceiverEngine: Cannot create decoder: surface not attached yet
D/RtspServer: RTSP client connected from /192.168.1.10:xxxxx
D/RtspServer: RTSP Request: OPTIONS *
D/RtspServer: RTSP Response: OPTIONS * -> 200
D/RtspServer: RTSP Request: POST /pair-verify
D/NativeAp2Auth: AP2 auth request: /pair-verify
D/RtspServer: RTSP Response: POST /pair-verify -> 200
D/RtspServer: RTSP Request: GET /info
D/RtspServer: RTSP Response: GET /info -> 200
D/RtspServer: RTSP Request: SETUP rtsp://...
D/RtspServer: RTSP Response: SETUP rtsp://... -> 200
D/RtspServer: RTSP Request: RECORD rtsp://...
D/RtspServer: RTSP Response: RECORD rtsp://... -> 200
D/AirPlayReceiverEngine: Creating H264 decoder: 2560x1440
D/H264RtpReceiver: First RTP packet received from /192.168.1.10:xxxxx
```

### Jika Masih Gagal

1. Pastikan Mac dan Android di subnet yang sama (misal 192.168.1.x)
2. Coba restart WiFi di kedua device
3. Coba pairing ulang (hapus pairing lama di Mac)
4. Cek apakah ada VPN aktif yang bisa interfere
5. Share full logcat output untuk analisis lebih lanjut

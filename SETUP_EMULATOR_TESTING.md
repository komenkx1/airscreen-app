# Setup AirPlay Testing di Emulator

## Masalah
Emulator Android menggunakan IP internal `10.0.2.16` yang tidak bisa diakses dari Mac host. AirPlay memerlukan koneksi network langsung.

## Solusi: ADB Reverse Port Forwarding

### Step 1: Forward Ports dari Mac ke Emulator
```bash
# Forward RTSP port
adb reverse tcp:7000 tcp:7000

# Forward RTP port  
adb reverse tcp:5004 tcp:5004

# Forward touch receiver port (jika pakai)
adb forward tcp:33335 tcp:33335
```

### Step 2: Modifikasi Bonjour Publisher untuk Testing

Karena Bonjour/mDNS tidak bisa bekerja dengan port forwarding, kita perlu test manual tanpa discovery.

### Step 3: Test Manual Connection

Di Mac, test RTSP endpoint:
```bash
# Ganti localhost dengan IP Mac jika perlu
curl -v http://localhost:7000/info
```

## Limitasi Emulator

**Tidak Bisa:**
- Bonjour/mDNS discovery (device tidak akan muncul di AirPlay list)
- Multicast networking
- WiFi Direct
- Koneksi langsung dari iOS/Mac AirPlay client

**Bisa (dengan workaround):**
- Test RTSP endpoint secara manual
- Test RTP streaming dengan tools seperti ffmpeg
- Test auth flow dengan curl/postman

## Recommended: Gunakan Device Fisik

Untuk testing AirPlay yang proper:

1. **Gunakan device Android fisik**
2. **Connect ke WiFi yang sama dengan Mac**
3. **Pastikan tidak ada VPN aktif**
4. **Pastikan router tidak block multicast**

```bash
# Check device
adb devices

# Run on physical device
npx expo run:android --device

# Check logs
adb logcat | grep -E "(AirPlay|RTSP|RTP|Bonjour)"
```

### Cek IP WiFi di Device Fisik

Setelah jalan di device fisik, log harus menunjukkan IP WiFi yang benar:
```
D/AirPlayBonjour: Bonjour services published on /192.168.1.100:7000
```

Bukan `10.0.2.16` (emulator) atau `127.0.0.1` (localhost).

## Alternative: Test dengan Tools

Jika hanya ingin test protocol tanpa AirPlay client:

### Test RTSP Flow
```bash
# OPTIONS
curl -X OPTIONS http://localhost:7000/ -H "CSeq: 1"

# GET /info
curl http://localhost:7000/info -H "CSeq: 2"

# SETUP
curl -X SETUP http://localhost:7000/stream \
  -H "CSeq: 3" \
  -H "Transport: RTP/AVP/UDP;unicast;client_port=5004-5005"
```

### Send Test RTP Packets
```bash
# Install ffmpeg
brew install ffmpeg

# Send test H264 stream
ffmpeg -re -i test_video.mp4 \
  -c:v libx264 -f rtp rtp://localhost:5004
```

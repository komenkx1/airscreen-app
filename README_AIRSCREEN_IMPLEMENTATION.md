# AirScreen Zero-Client Receiver (Expo Dev Build)

## File Deliverables
- `app.plugin.js`
- `modules/airplay-receiver/android/src/main/java/com/airscreen/receiver/*.kt`
- `src/native/AirPlayReceiverNative.ts`
- `src/components/AirPlayReceiverSurface.tsx`
- `scripts/mac_touch_receiver.py`
- `scripts/usb_tunnel.sh`
- `scripts/ap2_auth_proxy.py`

## 1) Integrasi Expo Plugin
Tambahkan plugin di `app.json` atau `app.config.js`:

```json
{
  "expo": {
    "plugins": ["./app.plugin.js"]
  }
}
```

Plugin ini menambahkan:
- `android.permission.INTERNET`
- `android.permission.ACCESS_WIFI_STATE`
- `android.permission.CHANGE_WIFI_MULTICAST_STATE`
- `android.permission.WAKE_LOCK`

## 2) Dependency Android Native
Tambahkan dependency di Gradle module Android Anda:

```gradle
implementation("org.jmdns:jmdns:3.5.10")
implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
```

## 3) Cara Pakai React Native Component
Contoh penggunaan:

```tsx
import AirPlayReceiverSurface from "./src/components/AirPlayReceiverSurface";

export default function Screen() {
  return (
    <AirPlayReceiverSurface
      macHost="192.168.1.10"
      macPort={33335}
      streamWidth={2560}
      streamHeight={1440}
      airPlayPort={7000}
      rtpPort={5004}
      dropThresholdMs={24}
      ap2AuthProxyBaseUrl="http://127.0.0.1:7111"
    />
  );
}
```

## 3.1) AP2 Auth Core (Native Android)
Secara default, modul Android sekarang menangani endpoint AP2 berikut langsung di native code (tanpa proxy eksternal):
- `POST /pair-setup`
- `POST /pair-verify`
- `POST /fp-setup`
- `POST /fp-setup2`
- `POST /auth-setup`
- `POST /pair-pin-start`
- `POST /pair-add`
- `POST /pair-remove`
- `POST /pair-list`

Core native ini sudah mencakup:
- Pair-Setup (SRP + verifikasi Ed25519 + HKDF + ChaCha20-Poly1305)
- Pair-Verify (X25519 + HKDF + verifikasi signature controller)
- FairPlay setup response dasar (`/fp-setup`)
- Pairings store lokal (`SharedPreferences`) agar pairing bisa bertahan antar restart app

`ap2AuthProxyBaseUrl` tetap tersedia sebagai fallback opsional bila Anda ingin men-delegate auth ke core eksternal (Rust/C++/server lain).

Helper proxy opsional:

```bash
python3 scripts/ap2_auth_proxy.py --host 127.0.0.1 --port 7111 --upstream http://127.0.0.1:7112
```

## 4) macOS Touch Receiver
Install dependency:

```bash
pip3 install pyobjc
```

Run daemon:

```bash
python3 scripts/mac_touch_receiver.py --port 33335 --display-index 1
```

> Pastikan process Python/Terminal diberi Accessibility permission di macOS.

## 5) USB Tunnel (ADB)

```bash
bash scripts/usb_tunnel.sh
```

Catatan:
- `adb forward` / `adb reverse` hanya TCP.
- mDNS multicast tidak bisa ditunnel native via ADB.
- Untuk mode USB-only: gunakan RTSP interleaved RTP-over-TCP + direct connect flow.

## 6) Low-Latency Settings yang Sudah Dipakai
- Hardware decode `MediaCodec` async callback.
- Render langsung ke `SurfaceView`.
- Queue input kecil (`MAX_QUEUED_SAMPLES = 6`) agar backlog tidak menumpuk.
- Drop frame yang telat (`dropThresholdMs`, default 24ms).
- Touch move di-throttle ~125Hz (8ms) untuk menekan beban JS bridge.

## 7) Batasan Protokol AirPlay
Implementasi ini sudah menyediakan:
- Bonjour publish `_airplay._tcp` + `_raop._tcp`
- RTSP + `/info` + routing endpoint AP2 auth
- RTP/H264 decode path low-latency

Untuk mode **AirPlay 2 Extended Desktop penuh** di macOS, masih ada kemungkinan perlu melengkapi detail proprietary yang belum tercakup penuh (terutama varian autentikasi/kapabilitas tertentu), sehingga fallback ke core eksternal tetap relevan untuk eksperimen lanjutan.

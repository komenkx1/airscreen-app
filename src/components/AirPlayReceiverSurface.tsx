import React, { useCallback, useEffect, useRef, useState } from "react";
import {
  ActivityIndicator,
  LayoutChangeEvent,
  StyleProp,
  StyleSheet,
  Text,
  View,
  ViewStyle,
} from "react-native";
import AirPlayReceiverModule, {
  NativeAirPlayReceiverView,
  isAirPlayReceiverNativeAvailable,
  TouchEventType,
} from "../native/AirPlayReceiverNative";

type Props = {
  style?: StyleProp<ViewStyle>;
  macHost: string;
  macPort?: number;
  streamWidth?: number;
  streamHeight?: number;
  airPlayPort?: number;
  rtpPort?: number;
  deviceName?: string;
  deviceId?: string;
  dropThresholdMs?: number;
  ap2AuthProxyBaseUrl?: string | null;
};

const clamp01 = (value: number) => Math.max(0, Math.min(1, value));
const normalizeProxyBaseUrl = (value: unknown): string | null => {
  if (typeof value === "string") {
    const trimmed = value.trim();
    return trimmed.length > 0 ? trimmed : null;
  }
  return null;
};

export function AirPlayReceiverSurface({
  style,
  macHost,
  macPort = 33335,
  streamWidth = 2560,
  streamHeight = 1440,
  airPlayPort = 7000,
  rtpPort = 5004,
  deviceName = "AirScreen-Android",
  deviceId = "02:11:22:33:44:55",
  dropThresholdMs = 24,
  ap2AuthProxyBaseUrl = null,
}: Props) {
  const [size, setSize] = useState({ width: 1, height: 1 });
  const lastMoveSentAtMsRef = useRef(0);
  const normalizedProxyBaseUrl = normalizeProxyBaseUrl(ap2AuthProxyBaseUrl);

  useEffect(() => {
    if (!isAirPlayReceiverNativeAvailable || !AirPlayReceiverModule) {
      return;
    }

    AirPlayReceiverModule.configureAp2AuthProxy(normalizedProxyBaseUrl);
    AirPlayReceiverModule.setFrameDropThresholdMs(dropThresholdMs);
    AirPlayReceiverModule.startReceiver(
      deviceName,
      deviceId,
      airPlayPort,
      rtpPort,
      streamWidth,
      streamHeight
    ).catch((error) => {
      console.warn("AirPlay startReceiver failed", error);
    });

    return () => {
      AirPlayReceiverModule.stopReceiver();
    };
  }, [airPlayPort, normalizedProxyBaseUrl, deviceId, deviceName, dropThresholdMs, rtpPort, streamHeight, streamWidth]);

  const onLayout = useCallback((event: LayoutChangeEvent) => {
    const { width, height } = event.nativeEvent.layout;
    setSize({
      width: Math.max(1, width),
      height: Math.max(1, height),
    });
  }, []);

  const sendTouch = useCallback(
    (eventType: TouchEventType, x: number, y: number) => {
      const normalizedX = clamp01(x / size.width);
      const normalizedY = clamp01(y / size.height);

      void AirPlayReceiverModule.sendTouchToMac(
        macHost,
        macPort,
        eventType,
        normalizedX,
        normalizedY
      ).catch(() => {
      });
    },
    [macHost, macPort, size.height, size.width]
  );

  if (!isAirPlayReceiverNativeAvailable || !AirPlayReceiverModule || !NativeAirPlayReceiverView) {
    return (
      <View style={[styles.container, styles.center, style]}>
        <ActivityIndicator size="small" color="#fff" />
        <Text style={styles.messageTitle}>Native module belum tersedia di Expo Go</Text>
        <Text style={styles.messageBody}>
          Gunakan Development Build (`expo run:android`) untuk mengaktifkan AirPlay receiver.
        </Text>
      </View>
    );
  }

  return (
    <View
      style={[styles.container, style]}
      onLayout={onLayout}
      onStartShouldSetResponder={() => true}
      onMoveShouldSetResponder={() => true}
      onResponderGrant={(event) => {
        sendTouch(
          TouchEventType.Down,
          event.nativeEvent.locationX,
          event.nativeEvent.locationY
        );
      }}
      onResponderMove={(event) => {
        const now = Date.now();
        if (now - lastMoveSentAtMsRef.current < 8) {
          return;
        }
        lastMoveSentAtMsRef.current = now;

        sendTouch(
          TouchEventType.Move,
          event.nativeEvent.locationX,
          event.nativeEvent.locationY
        );
      }}
      onResponderRelease={(event) => {
        sendTouch(
          TouchEventType.Up,
          event.nativeEvent.locationX,
          event.nativeEvent.locationY
        );
      }}
    >
      <NativeAirPlayReceiverView
        style={StyleSheet.absoluteFill}
        streamWidth={streamWidth}
        streamHeight={streamHeight}
        dropThresholdMs={dropThresholdMs}
      />
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    flex: 1,
    backgroundColor: "#000",
  },
  center: {
    alignItems: "center",
    justifyContent: "center",
    paddingHorizontal: 20,
    gap: 8,
  },
  messageTitle: {
    marginTop: 10,
    color: "#fff",
    fontWeight: "700",
    fontSize: 14,
  },
  messageBody: {
    color: "#b3b3b3",
    textAlign: "center",
    fontSize: 12,
  },
});

export default AirPlayReceiverSurface;

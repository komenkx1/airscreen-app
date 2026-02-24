import {
  requireNativeViewManager,
  requireOptionalNativeModule,
} from "expo-modules-core";
import type { ViewProps } from "react-native";

export enum TouchEventType {
  Down = 0,
  Move = 1,
  Up = 2,
}

export type AirPlayReceiverViewProps = ViewProps & {
  streamWidth?: number;
  streamHeight?: number;
  dropThresholdMs?: number;
};

type AirPlayReceiverModuleType = {
  startReceiver(
    deviceName: string,
    deviceId: string,
    airPlayPort: number,
    rtpPort: number,
    width: number,
    height: number
  ): Promise<void>;
  stopReceiver(): void;
  setFrameDropThresholdMs(value: number): void;
  sendTouchToMac(
    host: string,
    port: number,
    eventType: number,
    normalizedX: number,
    normalizedY: number
  ): Promise<void>;
  configureAp2AuthProxy(baseUrl: string | null): void;
};

const AirPlayReceiverModule =
  requireOptionalNativeModule<AirPlayReceiverModuleType>("AirPlayReceiver") ?? null;

export const NativeAirPlayReceiverView =
  AirPlayReceiverModule != null
    ? requireNativeViewManager<AirPlayReceiverViewProps>("AirPlayReceiver")
    : null;

export const isAirPlayReceiverNativeAvailable = AirPlayReceiverModule != null;

export default AirPlayReceiverModule;

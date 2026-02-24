import Constants from "expo-constants";
import { StatusBar } from "expo-status-bar";
import { SafeAreaView, StyleSheet, Text, View } from "react-native";
import AirPlayReceiverSurface from "./src/components/AirPlayReceiverSurface";

type ExtraConfig = {
  macHost?: string;
  touchPort?: number;
  ap2AuthProxyBaseUrl?: unknown;
};

const extra = (Constants.expoConfig?.extra ?? {}) as ExtraConfig;
const normalizeProxyBaseUrl = (value: unknown): string | null => {
  if (typeof value === "string") {
    const trimmed = value.trim();
    return trimmed.length > 0 ? trimmed : null;
  }
  if (value && typeof value === "object") {
    const maybeObject = value as Record<string, unknown>;
    const fromBaseUrl = maybeObject.baseUrl;
    if (typeof fromBaseUrl === "string" && fromBaseUrl.trim().length > 0) {
      return fromBaseUrl.trim();
    }
    const fromUrl = maybeObject.url;
    if (typeof fromUrl === "string" && fromUrl.trim().length > 0) {
      return fromUrl.trim();
    }
  }
  return null;
};

export default function App() {
  const macHost = extra.macHost ?? "192.168.1.10";
  const touchPort = extra.touchPort ?? 33335;
  const ap2AuthProxyBaseUrl = normalizeProxyBaseUrl(extra.ap2AuthProxyBaseUrl);

  return (
    <SafeAreaView style={styles.container}>
      <StatusBar style="light" />
      <View style={styles.header}>
        <Text style={styles.title}>AirScreen Receiver</Text>
        <Text style={styles.subtitle}>
          Host macOS touch receiver: {macHost}:{touchPort}
        </Text>
      </View>
      <AirPlayReceiverSurface
        style={styles.surface}
        macHost={macHost}
        macPort={touchPort}
        ap2AuthProxyBaseUrl={ap2AuthProxyBaseUrl}
      />
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  container: {
    flex: 1,
    backgroundColor: "#020202",
  },
  header: {
    paddingHorizontal: 16,
    paddingTop: 12,
    paddingBottom: 8,
    backgroundColor: "#101010",
  },
  title: {
    color: "#ffffff",
    fontSize: 18,
    fontWeight: "700",
  },
  subtitle: {
    marginTop: 4,
    color: "#b7b7b7",
    fontSize: 12,
  },
  surface: {
    flex: 1,
  },
});

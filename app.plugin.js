const { AndroidConfig, createRunOncePlugin, withAndroidManifest } = require("@expo/config-plugins");

const PLUGIN_NAME = "airplay-receiver-permissions";
const PLUGIN_VERSION = "1.0.0";

const REQUIRED_PERMISSIONS = [
  "android.permission.INTERNET",
  "android.permission.ACCESS_WIFI_STATE",
  "android.permission.CHANGE_WIFI_MULTICAST_STATE",
  "android.permission.WAKE_LOCK",
];

function ensureUsesPermission(androidManifest, permissionName) {
  const existing = androidManifest.manifest["uses-permission"] || [];
  const alreadyExists = existing.some((item) => item?.$?.["android:name"] === permissionName);
  if (alreadyExists) {
    return androidManifest;
  }

  existing.push({
    $: { "android:name": permissionName },
  });
  androidManifest.manifest["uses-permission"] = existing;
  return androidManifest;
}

function withAirPlayPermissions(config) {
  return withAndroidManifest(config, (configWithManifest) => {
    REQUIRED_PERMISSIONS.forEach((permissionName) => {
      ensureUsesPermission(configWithManifest.modResults, permissionName);
    });
    return configWithManifest;
  });
}

module.exports = createRunOncePlugin(withAirPlayPermissions, PLUGIN_NAME, PLUGIN_VERSION);

// Reexport the native module. On web, it will be resolved to AirPlayReceiverModule.web.ts
// and on native platforms to AirPlayReceiverModule.ts
export { default } from './src/AirPlayReceiverModule';
export { default as AirPlayReceiverView } from './src/AirPlayReceiverView';
export * from  './src/AirPlayReceiver.types';

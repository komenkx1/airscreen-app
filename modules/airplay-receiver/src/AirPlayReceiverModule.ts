import { NativeModule, requireNativeModule } from 'expo';

import { AirPlayReceiverModuleEvents } from './AirPlayReceiver.types';

declare class AirPlayReceiverModule extends NativeModule<AirPlayReceiverModuleEvents> {
  PI: number;
  hello(): string;
  setValueAsync(value: string): Promise<void>;
}

// This call loads the native module object from the JSI.
export default requireNativeModule<AirPlayReceiverModule>('AirPlayReceiver');

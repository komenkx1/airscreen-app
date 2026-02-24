import { registerWebModule, NativeModule } from 'expo';

import { ChangeEventPayload } from './AirPlayReceiver.types';

type AirPlayReceiverModuleEvents = {
  onChange: (params: ChangeEventPayload) => void;
}

class AirPlayReceiverModule extends NativeModule<AirPlayReceiverModuleEvents> {
  PI = Math.PI;
  async setValueAsync(value: string): Promise<void> {
    this.emit('onChange', { value });
  }
  hello() {
    return 'Hello world! 👋';
  }
};

export default registerWebModule(AirPlayReceiverModule, 'AirPlayReceiverModule');

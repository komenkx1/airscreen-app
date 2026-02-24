import { requireNativeView } from 'expo';
import * as React from 'react';

import { AirPlayReceiverViewProps } from './AirPlayReceiver.types';

const NativeView: React.ComponentType<AirPlayReceiverViewProps> =
  requireNativeView('AirPlayReceiver');

export default function AirPlayReceiverView(props: AirPlayReceiverViewProps) {
  return <NativeView {...props} />;
}

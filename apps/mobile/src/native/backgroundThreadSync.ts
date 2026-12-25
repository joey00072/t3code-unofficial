import { requireOptionalNativeModule } from "expo";
import { AppRegistry, Platform } from "react-native";

interface ThreadSyncControls {
  configureThreadSync(title: string | null): Promise<void>;
  waitForThreadSyncEnd(): Promise<void>;
}

const controls =
  Platform.OS === "android"
    ? requireOptionalNativeModule<ThreadSyncControls>("T3ThreadSync")
    : null;

export const backgroundThreadSyncAvailable = controls !== null;

if (controls) {
  // The existing runtime owns the subscriptions. Keep its timers running until the service ends.
  AppRegistry.registerHeadlessTask("T3ThreadSync", () => () => controls.waitForThreadSyncEnd());
}

export function configureThreadSync(title: string | null) {
  void controls?.configureThreadSync(title);
}

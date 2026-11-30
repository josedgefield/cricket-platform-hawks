// Browsers don't get push notifications from the club app (yet): the phone app does.
export const pushSupported = false;

export type PushPermission = 'granted' | 'denied' | 'undetermined';

export async function pushPermission(): Promise<PushPermission> {
  return 'denied';
}

export async function registerForPush(_ask: boolean): Promise<string | null> {
  return 'Notifications work in the phone app. The web version can’t receive them.';
}

export async function unregisterPush(): Promise<void> {}

export function usePushTaps() {}

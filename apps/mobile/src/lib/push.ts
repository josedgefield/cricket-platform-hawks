import Constants from 'expo-constants';
import * as Notifications from 'expo-notifications';
import { router } from 'expo-router';
import * as SecureStore from 'expo-secure-store';
import { useEffect } from 'react';
import { Platform } from 'react-native';

import { api } from '@/lib/api';

// Push notifications on the installed iPhone/Android app. The web build uses push.web.ts.
const KEY = 'hawks.push-token';

export const pushSupported = true;

export type PushPermission = 'granted' | 'denied' | 'undetermined';

Notifications.setNotificationHandler({
  handleNotification: async () => ({
    shouldShowBanner: true,
    shouldShowList: true,
    shouldPlaySound: true,
    shouldSetBadge: false,
  }),
});

export async function pushPermission(): Promise<PushPermission> {
  const { status } = await Notifications.getPermissionsAsync();
  return status === 'granted' ? 'granted' : status === 'denied' ? 'denied' : 'undetermined';
}

/**
 * Registers this phone with the club server. With {@code ask} false it only does so when the
 * member already allowed notifications (no surprise prompt at sign-in). Returns why it couldn't.
 */
export async function registerForPush(ask: boolean): Promise<string | null> {
  try {
    let permission = await pushPermission();
    if (permission !== 'granted' && ask) {
      const { status } = await Notifications.requestPermissionsAsync();
      permission = status === 'granted' ? 'granted' : 'denied';
    }
    if (permission !== 'granted') {
      return ask ? 'Notifications are turned off for Hawks CC in your phone settings.' : null;
    }
    if (Platform.OS === 'android') {
      await Notifications.setNotificationChannelAsync('default', {
        name: 'Club updates',
        importance: Notifications.AndroidImportance.DEFAULT,
      });
    }
    const projectId = (Constants.expoConfig?.extra as { eas?: { projectId?: string } } | undefined)?.eas?.projectId;
    const token = (await Notifications.getExpoPushTokenAsync(projectId ? { projectId } : undefined)).data;
    await api.registerDevice(token, Platform.OS === 'ios' ? 'ios' : 'android');
    await SecureStore.setItemAsync(KEY, token);
    return null;
  } catch (e) {
    return e instanceof Error ? `Couldn't turn on notifications: ${e.message}` : "Couldn't turn on notifications.";
  }
}

/** On sign-out: stop notifications for whoever signs in next on this phone. Never throws. */
export async function unregisterPush(): Promise<void> {
  try {
    const token = await SecureStore.getItemAsync(KEY);
    if (token) {
      await api.unregisterDevice(token);
      await SecureStore.deleteItemAsync(KEY);
    }
  } catch {
    // offline or already signed out: the server drops the phone when Expo reports it gone
  }
}

function open(data: unknown) {
  const path = (data as { path?: unknown } | null)?.path;
  if (typeof path === 'string' && path.startsWith('/')) {
    router.push(path as never);
  }
}

/** Tapping a notification opens the notice or match it's about. */
export function usePushTaps() {
  useEffect(() => {
    void Notifications.getLastNotificationResponseAsync().then((r) => {
      if (r) open(r.notification.request.content.data);
    });
    const sub = Notifications.addNotificationResponseReceivedListener((r) => open(r.notification.request.content.data));
    return () => sub.remove();
  }, []);
}

import { jest } from '@jest/globals';

process.env.EXPO_PUBLIC_API_URL = 'https://field-service.test';

jest.mock('expo-secure-store', () => ({
  getItemAsync: jest.fn(async () => null),
  setItemAsync: jest.fn(async () => undefined),
  deleteItemAsync: jest.fn(async () => undefined),
}));

jest.mock('expo-router', () => {
  const { useEffect } = jest.requireActual<typeof import('react')>('react');
  const router = { push: jest.fn(), back: jest.fn(), replace: jest.fn(), canGoBack: () => false };
  // Screens stay focused for the lifetime of their mounted test route.
  return {
    useFocusEffect: (effect: Parameters<typeof useEffect>[0]) => useEffect(effect, [effect]),
    useRouter: () => router,
  };
});

jest.mock('react-native-safe-area-context', () => ({
  SafeAreaView: jest.requireActual<typeof import('react-native')>('react-native').View,
}));

jest.mock('expo-image', () => ({
  Image: jest.requireActual<typeof import('react-native')>('react-native').View,
}));

jest.mock('@expo/vector-icons/Feather', () => () => null);

jest.mock('expo-file-system', () => {
  const { File } = jest.requireActual<{ File: typeof globalThis.File }>('node:buffer');
  const deleted = new Set<string>();

  class CacheFile extends File {
    readonly uri: string;

    constructor(uri: string) {
      super(['test JPEG bytes'], uri.split('/').pop() ?? 'photo.jpg', { type: 'image/jpeg' });
      this.uri = uri;
    }

    get exists() {
      return !deleted.has(this.uri);
    }

    delete() {
      deleted.add(this.uri);
    }
  }

  return { File: CacheFile, Paths: { cache: { uri: 'file:///cache' } } };
});

import { Stack } from 'expo-router';

export const unstable_settings = { anchor: 'index' };

export default function DispatchLayout() {
  return <Stack screenOptions={{ headerShown: false }} />;
}

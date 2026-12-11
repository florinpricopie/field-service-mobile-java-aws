import { Stack } from 'expo-router';
import { StatusBar } from 'expo-status-bar';
import { ActivityIndicator, StyleSheet, View } from 'react-native';
import { SessionProvider, useSession } from '../features/auth/session';
import { colors } from '../shared/colors';

export default function RootLayout() {
  return (
    <SessionProvider>
      <StatusBar style="dark" />
      <Routes />
    </SessionProvider>
  );
}

function Routes() {
  const { session } = useSession();
  if (session === undefined) {
    return (
      <View style={styles.loading}>
        <ActivityIndicator accessibilityLabel="Loading your session" color={colors.action} />
      </View>
    );
  }

  return (
    <Stack screenOptions={{ headerShown: false }}>
      <Stack.Protected guard={session === null}>
        <Stack.Screen name="index" />
      </Stack.Protected>
      <Stack.Protected guard={session?.user.role === 'technician'}>
        <Stack.Screen name="work-orders" />
      </Stack.Protected>
      <Stack.Protected guard={session?.user.role === 'manager'}>
        <Stack.Screen name="dispatch" />
      </Stack.Protected>
    </Stack>
  );
}

const styles = StyleSheet.create({
  loading: { flex: 1, alignItems: 'center', justifyContent: 'center', backgroundColor: colors.background },
});

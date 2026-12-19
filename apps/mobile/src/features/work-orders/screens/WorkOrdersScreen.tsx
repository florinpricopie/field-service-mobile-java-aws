import { useRouter } from 'expo-router';
import { useState } from 'react';
import { ActivityIndicator, FlatList, Pressable, StyleSheet, Text, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { colors } from '../../../shared/colors';
import { FieldMark, Icon } from '../../../shared/ui';
import { useSession } from '../../auth';
import { StatusBadge } from '../components/StatusBadge';
import { formatSchedule } from '../model/work-orders';
import { useWorkOrders } from '../state/useWorkOrders';

export function WorkOrdersScreen() {
  const router = useRouter();
  const { session, signOut } = useSession();
  const { orders, loading, error, refresh } = useWorkOrders();
  const [logoutError, setLogoutError] = useState(false);

  async function logout() {
    setLogoutError(false);
    try {
      await signOut();
    } catch {
      setLogoutError(true);
    }
  }

  const emptyMessage = loading
    ? <ActivityIndicator accessibilityLabel="Loading work orders" color={colors.action} />
    : <Text style={styles.empty}>You have no assigned work orders.</Text>;

  return (
    <SafeAreaView style={styles.screen}>
      <View style={styles.toolbar}>
        <View style={styles.brand}>
          <FieldMark />
          <Text style={styles.brandText}>Field Service</Text>
        </View>
        <Pressable testID="work-orders-sign-out" accessibilityRole="button" onPress={logout}
          style={({ pressed }) => [styles.button, pressed && styles.pressed]}>
          <Icon name="log-out" size={17} color={colors.action} />
          <Text style={styles.buttonText}>Sign out</Text>
        </Pressable>
      </View>
      <FlatList
        automaticallyAdjustContentInsets={false}
        contentInsetAdjustmentBehavior="never"
        contentContainerStyle={styles.list}
        data={orders}
        keyExtractor={(order) => order.id}
        refreshing={loading && orders.length > 0}
        onRefresh={refresh}
        ListEmptyComponent={error ? undefined : emptyMessage}
        ListHeaderComponent={(
          <View style={styles.listHeader}>
            <View style={styles.overview}>
              <Text accessibilityRole="header" style={styles.heading}>Work orders</Text>
              <Text style={styles.technician}>{session?.user.displayName}</Text>
            </View>
            {logoutError && <Text accessibilityRole="alert" style={styles.error}>Sign-out failed. Try again.</Text>}
            {!!error && (
              <View style={styles.feedback}>
                <Text accessibilityRole="alert" style={styles.error}>{error}</Text>
                <Pressable accessibilityRole="button" onPress={refresh} style={styles.button}>
                  <Text style={styles.buttonText}>Retry</Text>
                </Pressable>
              </View>
            )}
            {(orders.length > 0 || (!loading && !error)) && (
              <Text accessibilityRole="header" style={styles.sectionHeading}>
                {orders.length} {orders.length === 1 ? 'assignment' : 'assignments'}
              </Text>
            )}
          </View>
        )}
        renderItem={({ item }) => (
          <Pressable
            testID={`work-order-${item.id}`}
            accessibilityRole="button"
            onPress={() => router.push({ pathname: '/work-orders/[id]', params: { id: item.id } })}
            style={({ pressed }) => [styles.card, pressed && styles.pressed]}
          >
            <View style={styles.cardContent}>
              <StatusBadge status={item.status} />
              <Text style={styles.title}>{item.title}</Text>
              <View style={styles.schedule}>
                <Icon name="calendar" size={16} color={colors.secondary} />
                <Text style={styles.scheduleText}>{formatSchedule(item.scheduledStartAt, item.scheduledEndAt)}</Text>
              </View>
            </View>
            <View style={styles.chevron}>
              <Icon name="chevron-right" size={19} color={colors.action} />
            </View>
          </Pressable>
        )}
      />
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.background },
  toolbar: {
    flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', gap: 12,
    width: '100%', maxWidth: 680, alignSelf: 'center', paddingHorizontal: 22, paddingVertical: 8,
  },
  brand: { flexDirection: 'row', alignItems: 'center', gap: 9, flexShrink: 1 },
  brandText: { color: colors.ink, fontSize: 16, fontWeight: '800', flexShrink: 1 },
  button: { minHeight: 44, flexDirection: 'row', gap: 7, alignItems: 'center', paddingVertical: 7 },
  buttonText: { color: colors.action, fontWeight: '700' },
  list: { width: '100%', maxWidth: 680, alignSelf: 'center', paddingHorizontal: 22, paddingTop: 12, paddingBottom: 24, gap: 12 },
  listHeader: { gap: 16 },
  overview: { backgroundColor: colors.forest, borderRadius: 21, padding: 23, gap: 6 },
  heading: { color: colors.surface, fontSize: 34, fontWeight: '800', letterSpacing: -1.1 },
  technician: { color: colors.onForest, fontSize: 16 },
  sectionHeading: { color: colors.ink, fontSize: 16, fontWeight: '700', paddingTop: 2 },
  feedback: { backgroundColor: colors.surface, borderRadius: 14, paddingHorizontal: 15, paddingTop: 12 },
  error: { color: colors.error, lineHeight: 21 },
  empty: { color: colors.secondary, lineHeight: 22, paddingVertical: 8 },
  card: {
    flexDirection: 'row', alignItems: 'center', gap: 12, padding: 17,
    backgroundColor: colors.surface, borderWidth: 1, borderColor: colors.border, borderRadius: 17,
  },
  cardContent: { flex: 1, gap: 9 },
  pressed: { opacity: 0.8 },
  title: { color: colors.ink, fontSize: 20, fontWeight: '800', letterSpacing: -0.35 },
  schedule: { flexDirection: 'row', alignItems: 'center', gap: 8 },
  scheduleText: { color: colors.secondary, fontSize: 14, lineHeight: 20, flexShrink: 1 },
  chevron: {
    width: 34, height: 34, borderRadius: 17, backgroundColor: colors.mint, alignItems: 'center', justifyContent: 'center',
  },
});

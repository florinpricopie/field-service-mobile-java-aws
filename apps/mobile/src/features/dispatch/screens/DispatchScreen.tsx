import { useRouter } from 'expo-router';
import { useState } from 'react';
import { ActivityIndicator, FlatList, Pressable, StyleSheet, Text, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { colors } from '../../../shared/colors';
import { FieldMark, Icon } from '../../../shared/ui';
import { useSession } from '../../auth';
import { StatusBadge, formatDateTime, formatSchedule } from '../../work-orders';
import type { AvailableRequest, CompanyWorkSummary } from '../model/dispatch';
import { useDispatch } from '../state/useDispatch';

const tabs = [
  { id: 'available', label: 'Available requests', icon: 'inbox' },
  { id: 'company', label: 'Company work', icon: 'briefcase' },
] as const;

type RequestItem = AvailableRequest | CompanyWorkSummary;

export function DispatchScreen() {
  const router = useRouter();
  const { session, signOut } = useSession();
  const { requests, company, loading, loadError, claimMessage, claimingId, refresh, claim } = useDispatch();
  const [tab, setTab] = useState<typeof tabs[number]['id']>('available');
  const [logoutError, setLogoutError] = useState(false);
  const showingInbox = tab === 'available';
  const items = showingInbox ? requests : company.workOrders;

  async function logout() {
    setLogoutError(false);
    try {
      await signOut();
    } catch {
      setLogoutError(true);
    }
  }

  async function takeRequest(id: string) {
    if (await claim(id)) setTab('company');
  }

  return (
    <SafeAreaView style={styles.screen}>
      <View style={styles.toolbar}>
        <View style={styles.brand}>
          <FieldMark />
          <Text style={styles.brandText}>Field Service</Text>
        </View>
        <Pressable testID="dispatch-sign-out" accessibilityRole="button" onPress={logout} style={styles.link}>
          <Icon name="log-out" size={17} color={colors.action} />
          <Text style={styles.linkText}>Sign out</Text>
        </Pressable>
      </View>

      <View style={styles.header}>
        <View style={styles.overview}>
          <Text accessibilityRole="header" style={styles.heading}>Dispatch</Text>
          <Text style={styles.companyName}>{company.companyName ?? session?.user.displayName}</Text>
        </View>
        <View style={styles.tabs}>
          {tabs.map(({ id, label, icon }) => {
            const selected = tab === id;
            return (
              <Pressable key={id} accessibilityRole="tab" accessibilityState={{ selected }}
                onPress={() => setTab(id)} style={[styles.tab, selected && styles.selectedTab]}>
                <Icon name={icon} size={16} color={selected ? colors.action : colors.secondary} />
                <Text style={[styles.tabText, selected && styles.selectedTabText]}>{label}</Text>
              </Pressable>
            );
          })}
        </View>
        {logoutError && <Text accessibilityRole="alert" style={styles.error}>Sign-out failed. Try again.</Text>}
        {!!claimMessage && <Text accessibilityRole="alert" style={styles.notice}>{claimMessage}</Text>}
        {!!loadError && (
          <View style={styles.feedback}>
            <Text accessibilityRole="alert" style={styles.error}>{loadError}</Text>
            <Pressable accessibilityRole="button" onPress={refresh} style={styles.link}>
              <Text style={styles.linkText}>Retry</Text>
            </Pressable>
          </View>
        )}
      </View>

      <FlatList<RequestItem>
        contentInsetAdjustmentBehavior="never"
        contentContainerStyle={styles.list}
        data={items}
        keyExtractor={({ id }) => id}
        refreshing={loading && items.length > 0}
        onRefresh={refresh}
        ListEmptyComponent={loadError ? undefined : loading
          ? <ActivityIndicator accessibilityLabel="Loading dispatch" color={colors.action} />
          : <Text style={styles.empty}>{showingInbox ? 'No requests are available.' : 'Your company has no work yet.'}</Text>}
        renderItem={({ item }) => {
          if ('status' in item) {
            return (
              <Pressable
                testID={`dispatch-order-${item.id}`}
                accessibilityRole="button"
                accessibilityState={{ disabled: loading }}
                disabled={loading}
                onPress={() => router.push({ pathname: '/dispatch/[id]', params: { id: item.id } })}
                style={({ pressed }) => [styles.card, styles.companyCard, pressed && styles.pressed]}
              >
                <View style={styles.cardContent}>
                  <StatusBadge status={item.status} />
                  <RequestSummary item={item} />
                </View>
                <View style={styles.chevron}>
                  <Icon name="chevron-right" size={19} color={colors.action} />
                </View>
              </Pressable>
            );
          }

          const disabled = loading || claimingId !== null || !!loadError;
          const busy = claimingId === item.id;
          return (
            <View style={styles.card}>
              <RequestSummary item={item} />
              <View style={styles.requestFooter}>
                <Text style={styles.received}>Received {formatDateTime(item.receivedAt)}</Text>
                <Pressable testID={`dispatch-claim-${item.id}`} accessibilityRole="button" accessibilityLabel={`Claim ${item.title}`}
                  accessibilityState={{ disabled, busy }} disabled={disabled} onPress={() => { void takeRequest(item.id); }}
                  style={({ pressed }) => [styles.claim, disabled && !busy && styles.disabled, pressed && styles.pressed]}>
                  {busy && <ActivityIndicator color={colors.surface} />}
                  <Text style={styles.claimText}>{busy ? 'Claiming…' : 'Claim'}</Text>
                </Pressable>
              </View>
            </View>
          );
        }}
      />
    </SafeAreaView>
  );
}

function RequestSummary({ item }: { item: RequestItem }) {
  return (
    <>
      <Text style={styles.title}>{item.title}</Text>
      <View style={styles.schedule}>
        <Icon name="calendar" size={16} color={colors.secondary} />
        <Text style={styles.scheduleText}>{formatSchedule(item.scheduledStartAt, item.scheduledEndAt)}</Text>
      </View>
    </>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.background },
  toolbar: {
    width: '100%', maxWidth: 680, alignSelf: 'center', paddingHorizontal: 22, paddingVertical: 8,
    flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', gap: 12,
  },
  brand: { flexDirection: 'row', alignItems: 'center', gap: 9, flexShrink: 1 },
  brandText: { color: colors.ink, fontSize: 16, fontWeight: '800', flexShrink: 1 },
  link: { minHeight: 44, flexDirection: 'row', alignItems: 'center', gap: 7, alignSelf: 'flex-start', paddingVertical: 7 },
  linkText: { color: colors.action, fontWeight: '700' },
  header: { width: '100%', maxWidth: 680, alignSelf: 'center', paddingHorizontal: 22, paddingTop: 10, gap: 12 },
  overview: { backgroundColor: colors.forest, borderRadius: 21, padding: 22, gap: 6 },
  heading: { color: colors.surface, fontSize: 34, fontWeight: '800', letterSpacing: -1.1 },
  companyName: { color: colors.onForest, fontSize: 16 },
  tabs: {
    flexDirection: 'row', gap: 5, padding: 4, borderRadius: 14,
    backgroundColor: colors.mint, borderColor: colors.border, borderWidth: 1,
  },
  tab: {
    flex: 1, flexDirection: 'row', minHeight: 44, alignItems: 'center', justifyContent: 'center',
    gap: 7, borderRadius: 10, paddingHorizontal: 7, paddingVertical: 8,
  },
  selectedTab: { backgroundColor: colors.surface },
  tabText: { color: colors.secondary, fontWeight: '700', fontSize: 14, flexShrink: 1 },
  selectedTabText: { color: colors.action },
  error: { color: colors.error, lineHeight: 21 },
  notice: { color: colors.ink, lineHeight: 21, backgroundColor: colors.mint, borderRadius: 12, padding: 12 },
  feedback: { backgroundColor: colors.surface, borderRadius: 12, paddingHorizontal: 14, paddingTop: 10 },
  list: { width: '100%', maxWidth: 680, alignSelf: 'center', paddingHorizontal: 22, paddingVertical: 14, gap: 12 },
  empty: { color: colors.secondary, fontSize: 15, lineHeight: 22, paddingVertical: 6 },
  card: {
    gap: 9, padding: 16, borderRadius: 17, backgroundColor: colors.surface,
    borderWidth: 1, borderColor: colors.border,
  },
  companyCard: { flexDirection: 'row', alignItems: 'center', gap: 12 },
  cardContent: { flex: 1, gap: 9 },
  chevron: { width: 34, height: 34, borderRadius: 17, backgroundColor: colors.mint, alignItems: 'center', justifyContent: 'center' },
  title: { color: colors.ink, fontSize: 20, fontWeight: '800', letterSpacing: -0.35 },
  schedule: { flexDirection: 'row', alignItems: 'center', gap: 8 },
  scheduleText: { color: colors.secondary, fontSize: 14, flexShrink: 1, lineHeight: 20 },
  requestFooter: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center', gap: 8, marginTop: 3 },
  received: { color: colors.secondary, fontSize: 12, flexShrink: 1, lineHeight: 17 },
  claim: {
    minHeight: 44, flexDirection: 'row', alignItems: 'center', justifyContent: 'center', gap: 7,
    backgroundColor: colors.action, borderRadius: 11, paddingHorizontal: 16, paddingVertical: 8,
  },
  claimText: { color: colors.surface, fontSize: 14, fontWeight: '700' },
  disabled: { opacity: 0.62 },
  pressed: { opacity: 0.78 },
});

import { useRouter } from 'expo-router';
import { ActivityIndicator, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { colors } from '../../../shared/colors';
import { Icon, PrimaryButton } from '../../../shared/ui';
import { getStatusAppearance } from '../components/StatusBadge';
import { WorkOrderOverview } from '../components/WorkOrderOverview';
import { SavedWorkOrderReport, WorkOrderReportForm } from '../components/WorkOrderReport';
import { formatDateTime } from '../model/work-orders';
import { useCompleteWorkOrder } from '../state/useCompleteWorkOrder';
import { useStartWorkOrder } from '../state/useStartWorkOrder';
import { useWorkOrderDetail } from '../state/useWorkOrderDetail';

export function WorkOrderDetailScreen({ id }: { id: string }) {
  const router = useRouter();
  const detail = useWorkOrderDetail(id);
  const { order, loading, error, reload, refreshReportPhoto } = detail;
  const { starting, start } = useStartWorkOrder(id, detail);
  const { completing, complete } = useCompleteWorkOrder(id, detail);
  const showReportForm = order?.status === 'in_progress';

  function goBack() {
    if (router.canGoBack()) router.back();
    else router.replace('/work-orders');
  }

  return (
    <SafeAreaView style={styles.screen}>
      <View style={styles.toolbar}>
        <Pressable testID="work-order-back" accessibilityRole="button" accessibilityLabel="Back to work orders" onPress={goBack}
          style={({ pressed }) => [styles.back, pressed && styles.pressed]}>
          <Icon name="arrow-left" size={20} color={colors.action} />
          <Text style={styles.backText}>Work orders</Text>
        </Pressable>
      </View>
      <ScrollView
        automaticallyAdjustContentInsets={false}
        contentInsetAdjustmentBehavior="never"
        contentContainerStyle={styles.content}
        keyboardShouldPersistTaps="handled"
        automaticallyAdjustKeyboardInsets
      >
        {loading && <ActivityIndicator accessibilityLabel="Loading work order" color={colors.action} />}
        {!!error && !showReportForm && (
          <View style={styles.section}>
            <Text accessibilityRole="alert" style={styles.error}>{error}</Text>
            {!order && <PrimaryButton label="Retry" onPress={reload} />}
          </View>
        )}
        {order && (
          <>
            <WorkOrderOverview order={order} timestamp={order.startedAt ? { label: 'Started at', at: order.startedAt } : undefined} />
            {showReportForm && <WorkOrderReportForm completing={completing} error={error} complete={complete} />}
            {order.report && <SavedWorkOrderReport key={order.id} report={order.report} refreshPhoto={refreshReportPhoto} />}
            <View style={styles.section}>
              <Text accessibilityRole="header" style={styles.sectionHeading}>History</Text>
              <View>
                {order.history.map((entry, index) => {
                  const { foreground, label } = getStatusAppearance(entry.status);
                  return (
                    <View key={`${entry.status}-${entry.at}-${index}`} style={styles.historyRow}>
                      <View style={styles.timeline}>
                        <View style={[styles.timelineDot, { backgroundColor: foreground }]} />
                        {index < order.history.length - 1 && <View style={styles.timelineLine} />}
                      </View>
                      <View style={[styles.historyText, index < order.history.length - 1 && styles.historySpacing]}>
                        <Text style={styles.label}>{label}</Text>
                        {entry.at && <Text style={styles.historyTime}>{formatDateTime(entry.at)}</Text>}
                      </View>
                    </View>
                  );
                })}
              </View>
            </View>
          </>
        )}
      </ScrollView>
      {order?.status === 'assigned' && (
        <View style={styles.footer}>
          <View style={styles.footerContent}>
            <PrimaryButton testID="work-order-start" label={starting ? 'Starting work…' : 'Start work'}
              busy={starting} onPress={start} icon="arrow-right" />
          </View>
        </View>
      )}
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.background },
  toolbar: { width: '100%', maxWidth: 680, alignSelf: 'center', paddingHorizontal: 22, paddingVertical: 6 },
  back: {
    flexDirection: 'row', alignItems: 'center', alignSelf: 'flex-start', gap: 8, paddingRight: 12,
    minHeight: 44,
  },
  backText: { color: colors.action, fontSize: 16, fontWeight: '700', flexShrink: 1 },
  pressed: { opacity: 0.7 },
  content: { width: '100%', maxWidth: 680, alignSelf: 'center', paddingHorizontal: 22, paddingTop: 6, paddingBottom: 22, gap: 14 },
  section: { gap: 15, padding: 17, borderWidth: 1, borderColor: colors.border, borderRadius: 17, backgroundColor: colors.surface },
  sectionHeading: { color: colors.ink, fontSize: 19, fontWeight: '800', letterSpacing: -0.25 },
  label: { color: colors.ink, fontSize: 14, fontWeight: '700' },
  historyRow: { flexDirection: 'row', gap: 10 },
  timeline: { width: 13, alignItems: 'center', paddingTop: 5 },
  timelineDot: { width: 9, height: 9, borderRadius: 5 },
  timelineLine: { backgroundColor: colors.border, width: 1, flex: 1, marginVertical: 3 },
  historyText: { flex: 1, gap: 3 },
  historySpacing: { paddingBottom: 13 },
  historyTime: { color: colors.secondary, fontSize: 13, lineHeight: 19 },
  footer: { paddingHorizontal: 22, paddingTop: 12, paddingBottom: 6, borderTopWidth: 1, borderTopColor: colors.border },
  footerContent: { width: '100%', maxWidth: 636, alignSelf: 'center' },
  error: { color: colors.error, lineHeight: 21 },
});

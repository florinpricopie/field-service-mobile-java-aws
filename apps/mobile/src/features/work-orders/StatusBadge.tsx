import { StyleSheet, Text, View } from 'react-native';
import { statusLabels, type WorkOrderStatus } from './work-orders';

export type WorkOrderBadgeStatus = WorkOrderStatus | 'claimed';

export const statusColors = {
  claimed: { background: '#E2EEE8', foreground: '#20513F' },
  assigned: { background: '#E9EDF3', foreground: '#40546C' },
  in_progress: { background: '#F8EDCF', foreground: '#6B4810' },
  completed: { background: '#E2F0E5', foreground: '#225D3B' },
} satisfies Record<WorkOrderBadgeStatus, { foreground: string; background: string }>;

export function StatusBadge({ status }: { status: WorkOrderBadgeStatus }) {
  const { background, foreground } = statusColors[status];

  return (
    <View style={[styles.badge, { backgroundColor: background }]}>
      <View style={[styles.dot, { backgroundColor: foreground }]} />
      <Text style={[styles.label, { color: foreground }]}>{status === 'claimed' ? 'Claimed' : statusLabels[status]}</Text>
    </View>
  );
}

const styles = StyleSheet.create({
  badge: { flexDirection: 'row', alignItems: 'center', alignSelf: 'flex-start', gap: 6, borderRadius: 20, paddingHorizontal: 9, paddingVertical: 5 },
  dot: { width: 6, height: 6, borderRadius: 3 },
  label: { fontSize: 12, fontWeight: '700', flexShrink: 1 },
});

import { StyleSheet, Text, View } from 'react-native';
import { colors } from '../../../shared/colors';
import { statusLabels, workOrderStatusSchema, type WorkOrderStatus } from '../model/work-orders';

const statusColors = {
  claimed: { background: '#E2EEE8', foreground: '#20513F' },
  assigned: { background: '#E9EDF3', foreground: '#40546C' },
  in_progress: { background: '#F8EDCF', foreground: '#6B4810' },
  completed: { background: '#E2F0E5', foreground: '#225D3B' },
} satisfies Record<WorkOrderStatus | 'claimed', { foreground: string; background: string }>;

export function getStatusAppearance(status: string) {
  if (status === 'claimed') return { ...statusColors.claimed, label: 'Claimed' };
  const known = workOrderStatusSchema.safeParse(status);
  if (known.success) return { ...statusColors[known.data], label: statusLabels[known.data] };
  return { background: colors.background, foreground: colors.secondary, label: 'Unknown status' };
}

export function StatusBadge({ status }: { status: string }) {
  const { background, foreground, label } = getStatusAppearance(status);

  return (
    <View style={[styles.badge, { backgroundColor: background }]}>
      <View style={[styles.dot, { backgroundColor: foreground }]} />
      <Text style={[styles.label, { color: foreground }]}>{label}</Text>
    </View>
  );
}

const styles = StyleSheet.create({
  badge: { flexDirection: 'row', alignItems: 'center', alignSelf: 'flex-start', gap: 6, borderRadius: 20, paddingHorizontal: 9, paddingVertical: 5 },
  dot: { width: 6, height: 6, borderRadius: 3 },
  label: { fontSize: 12, fontWeight: '700', flexShrink: 1 },
});

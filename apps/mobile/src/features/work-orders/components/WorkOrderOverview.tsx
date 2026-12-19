import { StyleSheet, Text, View } from 'react-native';
import { colors } from '../../../shared/colors';
import { Icon, type IconName } from '../../../shared/ui';
import { StatusBadge } from './StatusBadge';
import { formatDateTime, formatSchedule, type WorkOrderDetail } from '../model/work-orders';

interface WorkOrderOverviewProps {
  order: Pick<WorkOrderDetail, 'title' | 'address' | 'description' | 'scheduledStartAt' | 'scheduledEndAt'>
    & { status: string };
  timestamp?: { label: string; at: string };
}

export function WorkOrderOverview({ order, timestamp }: WorkOrderOverviewProps) {
  return (
    <>
      <View style={styles.hero}>
        <StatusBadge status={order.status} />
        <Text testID="work-order-overview-title" accessibilityRole="header" style={styles.title}>{order.title}</Text>
      </View>
      <View style={styles.section}>
        <DetailsRow icon="map-pin" label="Address" value={order.address} />
        <DetailsRow icon="calendar" label="Scheduled visit" value={formatSchedule(order.scheduledStartAt, order.scheduledEndAt)} />
        <DetailsRow icon="clipboard" label="Job description" value={order.description} />
        {timestamp && <DetailsRow icon="clock" label={timestamp.label} value={formatDateTime(timestamp.at)} />}
      </View>
    </>
  );
}

function DetailsRow({ icon, label, value }: { icon: IconName; label: string; value: string }) {
  return (
    <View style={styles.detailsRow}>
      <View style={styles.detailsIcon}>
        <Icon name={icon} size={18} color={colors.action} />
      </View>
      <View style={styles.detailsText}>
        <Text style={styles.label}>{label}</Text>
        <Text style={styles.text}>{value}</Text>
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  hero: { backgroundColor: colors.forest, padding: 22, gap: 12, borderRadius: 21 },
  title: { color: colors.surface, fontSize: 33, fontWeight: '800', letterSpacing: -1 },
  section: { gap: 15, padding: 17, borderWidth: 1, borderColor: colors.border, borderRadius: 17, backgroundColor: colors.surface },
  detailsRow: { flexDirection: 'row', alignItems: 'flex-start', gap: 11 },
  detailsIcon: { width: 36, height: 36, borderRadius: 10, alignItems: 'center', justifyContent: 'center', backgroundColor: colors.mint },
  detailsText: { flex: 1, gap: 3 },
  label: { color: colors.ink, fontSize: 14, fontWeight: '700' },
  text: { color: colors.secondary, fontSize: 15, lineHeight: 21 },
});

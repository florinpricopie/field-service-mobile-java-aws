import { useRouter } from 'expo-router';
import { useState } from 'react';
import { ActivityIndicator, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { colors } from '../../../shared/colors';
import { Icon, PrimaryButton } from '../../../shared/ui';
import { WorkOrderOverview } from '../../work-orders';
import { useCompanyWorkDetail } from '../state/useCompanyWorkDetail';

export function CompanyWorkDetailScreen({ id }: { id: string }) {
  const router = useRouter();
  const { order, loading, loadError, assigning, assignmentMessage, reload, assign } = useCompanyWorkDetail(id);
  const technicians = order?.eligibleTechnicians;
  const [selectedId, setSelectedId] = useState<string>();
  const selectedTechnician = technicians?.find(({ id }) => id === selectedId);

  function goBack() {
    if (router.canGoBack()) router.back();
    else router.replace('/dispatch');
  }

  return (
    <SafeAreaView style={styles.screen}>
      <View style={styles.toolbar}>
        <Pressable testID="dispatch-back" accessibilityRole="button" accessibilityLabel="Back to dispatch" onPress={goBack} style={styles.back}>
          <Icon name="arrow-left" size={20} color={colors.action} />
          <Text style={styles.backText}>Dispatch</Text>
        </Pressable>
      </View>
      <ScrollView contentInsetAdjustmentBehavior="never" contentContainerStyle={styles.content}>
        {order && (
          <WorkOrderOverview order={order} timestamp={order.claimedAt ? { label: 'Claimed at', at: order.claimedAt } : undefined} />
        )}
        {loading && <ActivityIndicator accessibilityLabel="Loading company work" color={colors.action} />}
        {!!assignmentMessage && <Text accessibilityRole="alert" style={styles.notice}>{assignmentMessage}</Text>}
        {!!loadError && (
          <View style={styles.section}>
            <Text accessibilityRole="alert" style={styles.error}>{loadError}</Text>
            <PrimaryButton label="Retry" disabled={assigning} onPress={reload} />
          </View>
        )}
        {order?.status === 'claimed' && technicians && (
          <View style={styles.section}>
            <Text accessibilityRole="header" style={styles.heading}>Company technicians</Text>
            {technicians.length === 0 ? (
              <Text style={styles.description}>No technicians are available for this company.</Text>
            ) : (
              <>
                <View accessibilityRole="radiogroup" style={styles.choices}>
                  {technicians.map(({ id, displayName }) => {
                    const checked = selectedId === id;
                    return (
                      <Pressable key={id} testID={`dispatch-technician-${id}`} accessibilityRole="radio" accessibilityLabel={displayName}
                        accessibilityState={{ checked, disabled: assigning }} disabled={assigning}
                        onPress={() => setSelectedId(id)} style={({ pressed }) => [
                          styles.choice, checked && styles.checked, pressed && styles.pressed,
                        ]}>
                        <Text style={styles.technician}>{displayName}</Text>
                        <Icon name={checked ? 'check-circle' : 'circle'} size={20} color={checked ? colors.action : colors.secondary} />
                      </Pressable>
                    );
                  })}
                </View>
                <PrimaryButton testID="dispatch-assign" label="Assign technician" icon="user-check" busy={assigning} disabled={!selectedTechnician || loading}
                  onPress={() => { if (selectedTechnician) void assign(selectedTechnician.id); }} />
              </>
            )}
          </View>
        )}
        {order?.technician && (
          <View style={[styles.section, styles.assignee]}>
            <View style={styles.assigneeIcon}>
              <Icon name="user-check" size={18} color={colors.action} />
            </View>
            <View style={styles.assigneeText}>
              <Text style={styles.description}>Assigned technician</Text>
              <Text testID="dispatch-assignee" style={styles.technician}>{order.technician.displayName}</Text>
            </View>
          </View>
        )}
      </ScrollView>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.background },
  toolbar: { width: '100%', maxWidth: 680, alignSelf: 'center', paddingHorizontal: 22, paddingVertical: 6 },
  back: { minHeight: 44, flexDirection: 'row', gap: 8, alignItems: 'center', alignSelf: 'flex-start', paddingRight: 12 },
  backText: { color: colors.action, fontSize: 16, fontWeight: '700' },
  content: { width: '100%', maxWidth: 680, alignSelf: 'center', paddingHorizontal: 22, paddingTop: 6, paddingBottom: 22, gap: 14 },
  section: { gap: 15, padding: 17, borderWidth: 1, borderColor: colors.border, borderRadius: 17, backgroundColor: colors.surface },
  heading: { color: colors.ink, fontSize: 18, fontWeight: '800' },
  description: { color: colors.secondary, fontSize: 15, lineHeight: 21 },
  choices: { gap: 8 },
  choice: {
    minHeight: 48, flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', gap: 10,
    borderWidth: 1, borderColor: colors.border, borderRadius: 11, paddingHorizontal: 12, paddingVertical: 10,
  },
  checked: { backgroundColor: colors.mint, borderColor: colors.action },
  pressed: { opacity: 0.78 },
  technician: { color: colors.ink, fontSize: 16, fontWeight: '700', flexShrink: 1 },
  assignee: { flexDirection: 'row', alignItems: 'center', gap: 11 },
  assigneeIcon: { width: 36, height: 36, borderRadius: 10, alignItems: 'center', justifyContent: 'center', backgroundColor: colors.mint },
  assigneeText: { flex: 1, gap: 3 },
  notice: { color: colors.ink, lineHeight: 21, backgroundColor: colors.mint, borderRadius: 12, padding: 12 },
  error: { color: colors.error, lineHeight: 21 },
});

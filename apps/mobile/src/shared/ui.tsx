import Feather from '@expo/vector-icons/Feather';
import type { ComponentProps } from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';
import { colors } from './colors';

export type IconName = ComponentProps<typeof Feather>['name'];

export function Icon({ name, size, color }: { name: IconName; size: number; color: string }) {
  return <Feather name={name} size={size} color={color} accessible={false} accessibilityElementsHidden importantForAccessibility="no-hide-descendants" />;
}

interface PrimaryButtonProps {
  label: string;
  onPress: () => void;
  testID?: string;
  disabled?: boolean;
  busy?: boolean;
  icon?: IconName;
}

export function PrimaryButton({ label, onPress, testID, disabled = false, busy = false, icon }: PrimaryButtonProps) {
  const unavailable = disabled || busy;

  return (
    <Pressable
      testID={testID}
      accessibilityRole="button"
      accessibilityLabel={label}
      accessibilityState={{ disabled: unavailable, busy }}
      disabled={unavailable}
      onPress={onPress}
      style={({ pressed }) => [styles.button, unavailable && styles.disabled, pressed && styles.pressed]}
    >
      <Text style={styles.buttonText}>{label}</Text>
      {busy ? <ActivityIndicator color={colors.surface} /> : icon && <Icon name={icon} size={19} color={colors.surface} />}
    </Pressable>
  );
}

export function FieldMark() {
  return (
    <View style={styles.mark} accessible={false}>
      <Icon name="tool" size={19} color={colors.forest} />
    </View>
  );
}

const styles = StyleSheet.create({
  button: {
    minHeight: 54, borderRadius: 13, backgroundColor: colors.action, paddingHorizontal: 18, paddingVertical: 12,
    flexDirection: 'row', alignItems: 'center', justifyContent: 'center', gap: 10,
  },
  buttonText: { color: colors.surface, fontSize: 16, fontWeight: '700', flexShrink: 1 },
  disabled: { opacity: 0.64 },
  pressed: { opacity: 0.85 },
  mark: { width: 38, height: 38, borderRadius: 11, backgroundColor: colors.lime, alignItems: 'center', justifyContent: 'center' },
});

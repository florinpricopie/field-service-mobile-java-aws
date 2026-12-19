import { Image } from 'expo-image';
import { useState } from 'react';
import { KeyboardAvoidingView, Platform, Pressable, ScrollView, StyleSheet, Text, TextInput, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { ApiConfigurationError, ApiConnectionError, ApiError } from '../../../shared/api';
import { colors } from '../../../shared/colors';
import { FieldMark, Icon, PrimaryButton } from '../../../shared/ui';
import { loginWithPassword } from '../api/login';
import { useSession } from '../state/session';

const demoAccounts = {
  technician: { email: 'alex@field-service.test', password: 'alex-field-demo' },
  manager: { email: 'jamie@field-service.test', password: 'jamie-field-demo' },
} as const;

export function LoginScreen() {
  const { saveSession } = useSession();
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [pending, setPending] = useState(false);
  const [error, setError] = useState('');
  const canSubmit = email.trim().length > 0 && password.length > 0 && !pending;

  async function submit() {
    if (!canSubmit) return;
    setPending(true);
    setError('');
    try {
      const login = await loginWithPassword(email.trim(), password);
      try {
        await saveSession(login);
      } catch {
        setError('Your session could not be saved. Try again.');
      }
    } catch (failure) {
      if (failure instanceof ApiError) {
        setError(failure.status === 401 ? 'The email or password is incorrect.' : 'Sign-in failed. Try again.');
      } else if (failure instanceof ApiConnectionError || failure instanceof ApiConfigurationError) {
        setError(failure.message);
      } else setError('Sign-in failed.');
    } finally {
      setPending(false);
    }
  }

  function fillDemoAccount(role: keyof typeof demoAccounts) {
    const account = demoAccounts[role];
    setEmail(account.email);
    setPassword(account.password);
    setError('');
  }

  return (
    <SafeAreaView style={styles.screen}>
      <KeyboardAvoidingView style={styles.fill} behavior={Platform.OS === 'ios' ? 'padding' : undefined}>
        <ScrollView contentContainerStyle={styles.content} keyboardShouldPersistTaps="handled">
          <View style={styles.column}>
            <View style={styles.hero}>
              <Image
                source={require('../assets/field-technician.jpg')}
                style={StyleSheet.absoluteFill}
                contentFit="cover"
                accessible={false}
              />
              <View style={[StyleSheet.absoluteFill, styles.shade]} />
              <FieldMark />
              <Text accessibilityRole="header" style={styles.brand}>{'Field\nService'}</Text>
            </View>
            <View style={styles.form}>
              <Text accessibilityRole="header" style={styles.heading}>Sign in</Text>
              <View style={styles.field}>
                <Text style={styles.label}>Email address</Text>
                <View style={styles.inputRow}>
                  <Icon name="mail" size={19} color={colors.secondary} />
                  <TextInput accessibilityLabel="Email address" autoCapitalize="none" autoComplete="email"
                    autoCorrect={false} keyboardType="email-address" editable={!pending} maxLength={254}
                    placeholder="you@example.com" placeholderTextColor={colors.secondary}
                    style={styles.input} value={email} onChangeText={setEmail} />
                </View>
              </View>
              <View style={styles.field}>
                <Text style={styles.label}>Password</Text>
                <View style={styles.inputRow}>
                  <Icon name="lock" size={19} color={colors.secondary} />
                  <TextInput accessibilityLabel="Password" autoCapitalize="none" autoComplete="current-password"
                    editable={!pending} maxLength={256} secureTextEntry returnKeyType="go"
                    placeholder="Enter your password" placeholderTextColor={colors.secondary}
                    style={styles.input} value={password} onChangeText={setPassword} onSubmitEditing={submit} />
                </View>
              </View>
              {!!error && <Text accessibilityRole="alert" style={styles.error}>{error}</Text>}
              <PrimaryButton testID="login-submit" label={pending ? 'Signing in…' : 'Sign in'}
                disabled={!canSubmit} busy={pending} onPress={submit} icon="arrow-right" />
              <View style={styles.demoOptions}>
                <Pressable testID="login-technician-demo" accessibilityRole="button" disabled={pending} onPress={() => fillDemoAccount('technician')}
                  style={({ pressed }) => [styles.demo, pressed && styles.pressed]}>
                  <Icon name="tool" size={17} color={colors.action} />
                  <Text style={styles.demoText}>Technician demo</Text>
                </Pressable>
                <Pressable testID="login-manager-demo" accessibilityRole="button" disabled={pending} onPress={() => fillDemoAccount('manager')}
                  style={({ pressed }) => [styles.demo, pressed && styles.pressed]}>
                  <Icon name="briefcase" size={17} color={colors.action} />
                  <Text style={styles.demoText}>Manager demo</Text>
                </Pressable>
              </View>
            </View>
          </View>
        </ScrollView>
      </KeyboardAvoidingView>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.background },
  fill: { flex: 1 },
  content: { flexGrow: 1, justifyContent: 'center', paddingHorizontal: 22, paddingVertical: 16 },
  column: { alignSelf: 'center', width: '100%', maxWidth: 470, gap: 26 },
  hero: {
    minHeight: 214, padding: 22, gap: 22, justifyContent: 'space-between',
    borderRadius: 23, overflow: 'hidden', backgroundColor: colors.forest,
  },
  shade: { backgroundColor: 'rgba(10, 31, 23, 0.32)' },
  brand: { color: colors.surface, fontSize: 43, fontWeight: '800', letterSpacing: -2, lineHeight: 45 },
  form: { gap: 14 },
  heading: { color: colors.ink, fontSize: 29, fontWeight: '800', letterSpacing: -0.7 },
  field: { gap: 7 },
  label: { color: colors.ink, fontSize: 14, fontWeight: '700' },
  inputRow: {
    flexDirection: 'row', alignItems: 'center', gap: 11, paddingHorizontal: 14,
    borderWidth: 1, borderColor: colors.border, borderRadius: 13, backgroundColor: colors.surface,
  },
  input: { flex: 1, minHeight: 52, paddingVertical: 12, color: colors.ink, fontSize: 16 },
  error: { color: colors.error, lineHeight: 20 },
  demoOptions: { flexDirection: 'row', flexWrap: 'wrap', gap: 8 },
  demo: {
    flexGrow: 1, flexBasis: 132,
    minHeight: 50, alignItems: 'center', justifyContent: 'center', flexDirection: 'row', gap: 9,
    backgroundColor: colors.mint, borderRadius: 13, paddingHorizontal: 12, paddingVertical: 10,
  },
  demoText: { color: colors.action, fontSize: 15, fontWeight: '700', flexShrink: 1 },
  pressed: { opacity: 0.8 },
});

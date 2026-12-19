import type { File } from 'expo-file-system';
import { Image } from 'expo-image';
import { useCallback, useMemo, useRef, useState } from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, TextInput, View } from 'react-native';
import { colors } from '../../../shared/colors';
import { Icon, PrimaryButton } from '../../../shared/ui';
import { formatDateTime, type WorkOrderDetail } from '../model/work-orders';
import { useReportPhoto } from '../state/useReportPhoto';

const maxNoteLength = 1_000;

interface ReportFormProps {
  completing: boolean;
  error: string;
  complete: (note: string, photo: File) => Promise<void>;
}

export function WorkOrderReportForm({ completing, error, complete }: ReportFormProps) {
  const [note, setNote] = useState('');
  const { photo, loadingPhoto, feedback, takePhoto, attachDemoPhoto, openCameraSettings } = useReportPhoto();
  const trimmedNote = note.trim();
  const actionsDisabled = loadingPhoto || completing;
  const canSubmit = Boolean(trimmedNote && photo) && !actionsDisabled;

  return (
    <View style={styles.section}>
      <Text accessibilityRole="header" style={styles.heading}>Work report</Text>
      <Text style={styles.label}>Work note</Text>
      <TextInput
        testID="report-note"
        accessibilityLabel="Work note"
        editable={!completing}
        maxLength={maxNoteLength}
        multiline
        onChangeText={setNote}
        placeholder="Describe the work you completed."
        placeholderTextColor={colors.secondary}
        style={styles.input}
        value={note}
      />
      {photo && (
        <Image
          source={{ uri: photo.uri }}
          style={styles.photo}
          contentFit="contain"
          accessible
          accessibilityLabel="Work photo preview"
        />
      )}
      <Pressable
        accessibilityRole="button"
        accessibilityState={{ disabled: actionsDisabled, busy: loadingPhoto }}
        disabled={actionsDisabled}
        onPress={takePhoto}
        style={[styles.cameraButton, actionsDisabled && styles.disabled]}
      >
        <Icon name="camera" size={18} color={colors.action} />
        <Text style={styles.secondaryText}>{loadingPhoto ? 'Preparing photo…' : photo ? 'Retake photo' : 'Take photo'}</Text>
      </Pressable>
      {__DEV__ && !photo && (
        <Pressable
          testID="report-demo-photo"
          accessibilityRole="button"
          disabled={actionsDisabled}
          onPress={attachDemoPhoto}
          style={[styles.secondaryButton, actionsDisabled && styles.disabled]}
        >
          <Text style={styles.secondaryText}>Attach demo photo</Text>
        </Pressable>
      )}
      {feedback && <Text accessibilityRole="alert" style={styles.error}>{feedback.message}</Text>}
      {feedback?.showSettings && (
        <Pressable
          accessibilityRole="button"
          disabled={actionsDisabled}
          onPress={openCameraSettings}
          style={[styles.secondaryButton, actionsDisabled && styles.disabled]}
        >
          <Text style={styles.secondaryText}>Open settings</Text>
        </Pressable>
      )}
      {!!error && <Text accessibilityRole="alert" style={styles.error}>{error}</Text>}
      <PrimaryButton
        testID="report-complete"
        label={completing ? 'Submitting report…' : error ? 'Retry submission' : 'Complete work'}
        disabled={!canSubmit}
        busy={completing}
        onPress={() => { if (photo) void complete(trimmedNote, photo); }}
        icon="check"
      />
    </View>
  );
}

interface SavedReportProps {
  report: NonNullable<WorkOrderDetail['report']>;
  refreshPhoto: () => Promise<string | null | undefined>;
}

export function SavedWorkOrderReport({ report, refreshPhoto }: SavedReportProps) {
  return (
    <View style={styles.section}>
      <Text accessibilityRole="header" style={styles.heading}>Work report</Text>
      <Text testID="report-saved-note" style={styles.text}>{report.note}</Text>
      <Text style={styles.label}>Completed {formatDateTime(report.completedAt)}</Text>
      {report.photoUrl !== null && <SavedReportPhoto initialUrl={report.photoUrl} refreshPhoto={refreshPhoto} />}
    </View>
  );
}

type PhotoAttempt = { url: string; number: number };
type PhotoState =
  | { phase: 'display'; attempt: PhotoAttempt; loaded: boolean }
  | { phase: 'refreshing' | 'failed' | 'unavailable' };

function SavedReportPhoto({ initialUrl, refreshPhoto }: { initialUrl: string; refreshPhoto: SavedReportProps['refreshPhoto'] }) {
  const [state, setState] = useState<PhotoState>(() => ({
    phase: 'display', attempt: { url: initialUrl, number: 0 }, loaded: false,
  }));
  const current = useRef(state);
  const attemptNumber = useRef(0);
  const autoRefreshUsed = useRef(false);

  const update = useCallback((next: PhotoState) => {
    current.current = next;
    setState(next);
  }, []);

  const refresh = useCallback(async () => {
    if (current.current.phase === 'refreshing') return;
    update({ phase: 'refreshing' });
    try {
      const url = await refreshPhoto();
      // The detail request stopped belonging to the active order or session.
      if (url === undefined) return;
      update(url === null ? { phase: 'unavailable' }
        : { phase: 'display', attempt: { url, number: ++attemptNumber.current }, loaded: false });
    } catch {
      update({ phase: 'failed' });
    }
  }, [refreshPhoto, update]);

  const handleError = useCallback((attempt: PhotoAttempt) => {
    const active = current.current;
    if (active.phase !== 'display' || active.attempt !== attempt) return;
    if (autoRefreshUsed.current) {
      update({ phase: 'failed' });
    } else {
      autoRefreshUsed.current = true;
      void refresh();
    }
  }, [refresh, update]);

  const handleLoad = useCallback((attempt: PhotoAttempt) => {
    const active = current.current;
    if (active.phase === 'display' && active.attempt === attempt && !active.loaded) update({ ...active, loaded: true });
  }, [update]);

  const attempt = state.phase === 'display' ? state.attempt : null;
  // Keep the native image stable when its load event exposes the Maestro marker.
  const image = useMemo(() => attempt && (
    <Image
      key={attempt.number}
      source={{ uri: attempt.url }}
      cachePolicy="none"
      contentFit="contain"
      accessible
      accessibilityLabel="Saved work photo"
      onLoad={() => handleLoad(attempt)}
      onError={() => handleError(attempt)}
      style={styles.photo}
    />
  ), [attempt, handleError, handleLoad]);

  switch (state.phase) {
    case 'display':
      return (
        <View collapsable={false} testID={state.loaded ? 'report-saved-photo-loaded' : undefined} style={styles.photo}>
          {image}
        </View>
      );
    case 'refreshing':
      return <ActivityIndicator accessibilityLabel="Refreshing photo" color={colors.action} />;
    case 'failed':
      return (
        <>
          <Text accessibilityRole="alert" style={styles.error}>Could not load the saved photo.</Text>
          <Pressable accessibilityRole="button" onPress={() => { void refresh(); }} style={styles.secondaryButton}>
            <Text style={styles.secondaryText}>Reload photo</Text>
          </Pressable>
        </>
      );
    case 'unavailable':
      return null;
  }
}

const styles = StyleSheet.create({
  section: { gap: 12, padding: 17, backgroundColor: colors.surface, borderRadius: 17, borderWidth: 1, borderColor: colors.border },
  heading: { color: colors.ink, fontSize: 19, fontWeight: '800', letterSpacing: -0.25 },
  label: { color: colors.ink, fontWeight: '600' },
  input: {
    minHeight: 100, padding: 12, color: colors.ink, fontSize: 16, lineHeight: 22,
    textAlignVertical: 'top', borderColor: colors.border, borderWidth: 1, borderRadius: 10,
  },
  text: { color: colors.secondary, fontSize: 16, lineHeight: 23 },
  photo: { height: 220, borderRadius: 10, backgroundColor: colors.background },
  cameraButton: {
    minHeight: 48, justifyContent: 'center', alignItems: 'center', flexDirection: 'row',
    gap: 8, padding: 10, borderRadius: 12, backgroundColor: colors.mint,
  },
  secondaryButton: { minHeight: 44, justifyContent: 'center', alignItems: 'center', padding: 8 },
  secondaryText: { color: colors.action, fontWeight: '700' },
  disabled: { opacity: 0.6 },
  error: { color: colors.error, lineHeight: 20 },
});

import type { File } from 'expo-file-system';
import { Image } from 'expo-image';
import { useState } from 'react';
import { Pressable, StyleSheet, Text, TextInput, View } from 'react-native';
import { apiResourceUrl } from '../../shared/api';
import { colors } from '../../shared/colors';
import { Icon, PrimaryButton } from '../../shared/ui';
import { useReportPhoto } from './useReportPhoto';
import { formatDateTime, type WorkOrderDetail } from './work-orders';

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
  accessToken: string;
}

export function SavedWorkOrderReport({ report, accessToken }: SavedReportProps) {
  const [photoError, setPhotoError] = useState(false);
  const [photoAttempt, setPhotoAttempt] = useState(0);

  function retryPhoto() {
    setPhotoError(false);
    setPhotoAttempt((attempt) => attempt + 1);
  }

  return (
    <View style={styles.section}>
      <Text accessibilityRole="header" style={styles.heading}>Work report</Text>
      <Text style={styles.text}>{report.note}</Text>
      <Text style={styles.label}>Completed {formatDateTime(report.completedAt)}</Text>
      {photoError ? (
        <>
          <Text accessibilityRole="alert" style={styles.error}>Could not load the saved photo.</Text>
          <Pressable accessibilityRole="button" onPress={retryPhoto} style={styles.secondaryButton}>
            <Text style={styles.secondaryText}>Reload photo</Text>
          </Pressable>
        </>
      ) : (
        <Image
          key={photoAttempt}
          source={{ uri: apiResourceUrl(report.photoPath), headers: { Authorization: `Bearer ${accessToken}` } }}
          cachePolicy="none"
          contentFit="contain"
          accessible
          accessibilityLabel="Saved work photo"
          onError={() => setPhotoError(true)}
          style={styles.photo}
        />
      )}
    </View>
  );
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

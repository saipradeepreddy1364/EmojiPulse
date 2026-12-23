import React from 'react';
import {
  ActivityIndicator,
  Modal,
  Pressable,
  StyleSheet,
  Text,
  View,
} from 'react-native';
import { theme } from '../theme';

export type UpdateModalState =
  | { phase: 'hidden' }
  | { phase: 'available'; runtimeVersion?: string | null; channel?: string | null }
  | { phase: 'downloading' }
  | { phase: 'error'; message: string };

interface UpdateModalProps {
  state: UpdateModalState;
  onUpdateNow: () => void;
  onDismiss: () => void;
}

export function UpdateModal({ state, onUpdateNow, onDismiss }: UpdateModalProps) {
  const visible = state.phase !== 'hidden';

  return (
    <Modal
      visible={visible}
      transparent
      animationType="fade"
      statusBarTranslucent
      onRequestClose={() => {
        if (state.phase !== 'downloading') onDismiss();
      }}
    >
      <View style={styles.backdrop}>
        <View style={styles.card}>
          <View style={styles.iconCircle}>
            <Text style={styles.iconText}>
              {state.phase === 'error' ? '⚠️' : '🚀'}
            </Text>
          </View>

          {state.phase === 'available' ? (
            <>
              <Text style={styles.title}>Update Available</Text>
              <Text style={styles.desc}>
                A newer version of EmojiPulse is ready to download. Update now to get the latest improvements without reinstalling the APK.
              </Text>
              {state.channel || state.runtimeVersion ? (
                <Text style={styles.meta}>
                  {state.channel ? `Channel: ${state.channel}` : ''}
                  {state.channel && state.runtimeVersion ? '  •  ' : ''}
                  {state.runtimeVersion ? `Runtime: ${state.runtimeVersion}` : ''}
                </Text>
              ) : null}

              <View style={styles.actions}>
                <Pressable
                  onPress={onDismiss}
                  style={({ pressed }) => [styles.laterBtn, pressed && styles.pressed]}
                >
                  <Text style={styles.laterText}>Later</Text>
                </Pressable>
                <Pressable
                  onPress={onUpdateNow}
                  style={({ pressed }) => [styles.updateBtn, pressed && styles.pressed]}
                >
                  <Text style={styles.updateText}>Update Now</Text>
                </Pressable>
              </View>
            </>
          ) : null}

          {state.phase === 'downloading' ? (
            <>
              <Text style={styles.title}>Downloading Update…</Text>
              <Text style={styles.desc}>
                EmojiPulse will restart automatically as soon as the update finishes installing.
              </Text>
              <ActivityIndicator
                size="large"
                color={theme.primary}
                style={styles.spinner}
              />
            </>
          ) : null}

          {state.phase === 'error' ? (
            <>
              <Text style={styles.title}>Update Failed</Text>
              <Text style={styles.desc}>{state.message}</Text>
              <View style={styles.actions}>
                <Pressable
                  onPress={onDismiss}
                  style={({ pressed }) => [styles.laterBtn, pressed && styles.pressed]}
                >
                  <Text style={styles.laterText}>Close</Text>
                </Pressable>
                <Pressable
                  onPress={onUpdateNow}
                  style={({ pressed }) => [styles.updateBtn, pressed && styles.pressed]}
                >
                  <Text style={styles.updateText}>Retry</Text>
                </Pressable>
              </View>
            </>
          ) : null}
        </View>
      </View>
    </Modal>
  );
}

const styles = StyleSheet.create({
  backdrop: {
    flex: 1,
    backgroundColor: 'rgba(5, 8, 15, 0.78)',
    alignItems: 'center',
    justifyContent: 'center',
    padding: 24,
  },
  card: {
    width: '100%',
    maxWidth: 360,
    backgroundColor: theme.surface,
    borderRadius: 24,
    padding: 22,
    borderWidth: 1,
    borderColor: 'rgba(124, 92, 255, 0.5)',
    alignItems: 'center',
    gap: 10,
  },
  iconCircle: {
    width: 56,
    height: 56,
    borderRadius: 28,
    backgroundColor: theme.primarySoft,
    borderWidth: 1,
    borderColor: theme.primary,
    alignItems: 'center',
    justifyContent: 'center',
    marginBottom: 2,
  },
  iconText: {
    fontSize: 26,
  },
  title: {
    color: theme.text,
    fontSize: 19,
    fontWeight: '800',
    textAlign: 'center',
  },
  desc: {
    color: theme.textMuted,
    fontSize: 13.5,
    lineHeight: 20,
    textAlign: 'center',
  },
  meta: {
    color: theme.textDim,
    fontSize: 11.5,
    fontWeight: '600',
    marginTop: 2,
  },
  spinner: {
    marginVertical: 10,
  },
  actions: {
    flexDirection: 'row',
    gap: 10,
    marginTop: 8,
    width: '100%',
  },
  laterBtn: {
    flex: 1,
    backgroundColor: theme.surfaceElevated,
    borderRadius: 14,
    borderWidth: 1,
    borderColor: theme.border,
    paddingVertical: 12,
    alignItems: 'center',
  },
  laterText: {
    color: theme.textMuted,
    fontSize: 14,
    fontWeight: '700',
  },
  updateBtn: {
    flex: 1.3,
    backgroundColor: theme.primary,
    borderRadius: 14,
    paddingVertical: 12,
    alignItems: 'center',
  },
  updateText: {
    color: '#FFFFFF',
    fontSize: 14,
    fontWeight: '700',
  },
  pressed: {
    opacity: 0.78,
    transform: [{ scale: 0.98 }],
  },
});

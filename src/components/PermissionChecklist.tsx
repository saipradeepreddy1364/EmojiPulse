import React from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { PermissionStatus } from '../types';
import { theme } from '../theme';

interface PermissionChecklistProps {
  status: PermissionStatus;
  restrictedAcknowledged: boolean;
  onAcknowledgeRestricted: () => void;
  onOpenOverlay: () => void;
  onOpenAppInfo: () => void;
  onOpenAccessibility: () => void;
  onOpenBattery: () => void;
  onRefresh: () => void;
}

interface StepItemProps {
  stepNumber: number;
  title: string;
  description: string;
  hint?: string;
  done: boolean;
  optional?: boolean;
  linkLabel: string;
  onPressLink: () => void;
  secondaryAction?: {
    label: string;
    onPress: () => void;
  };
}

function StepItem({
  stepNumber,
  title,
  description,
  hint,
  done,
  optional,
  linkLabel,
  onPressLink,
  secondaryAction,
}: StepItemProps) {
  return (
    <View style={[styles.stepCard, done && styles.stepCardDone]}>
      <View style={styles.stepHeader}>
        <View style={[styles.stepBadge, done && styles.stepBadgeDone]}>
          <Text style={[styles.stepBadgeText, done && styles.stepBadgeTextDone]}>
            {done ? '✓' : stepNumber}
          </Text>
        </View>
        <View style={styles.stepTitleWrap}>
          <View style={styles.titleRow}>
            <Text style={styles.stepTitle}>{title}</Text>
            {optional ? (
              <View style={styles.optionalPill}>
                <Text style={styles.optionalText}>Optional</Text>
              </View>
            ) : null}
          </View>
          <Text style={styles.stepDesc}>{description}</Text>
          {hint && !done ? <Text style={styles.stepHint}>{hint}</Text> : null}
        </View>
      </View>

      <View style={styles.stepActions}>
        <Pressable
          onPress={onPressLink}
          style={({ pressed }) => [
            styles.linkButton,
            done && styles.linkButtonDone,
            pressed && styles.pressed,
          ]}
        >
          <Text style={[styles.linkButtonText, done && styles.linkButtonTextDone]}>
            {done ? 'Open Setting Again ↗' : `${linkLabel} ↗`}
          </Text>
        </Pressable>

        {secondaryAction && !done ? (
          <Pressable
            onPress={secondaryAction.onPress}
            style={({ pressed }) => [styles.secondaryBtn, pressed && styles.pressed]}
          >
            <Text style={styles.secondaryBtnText}>{secondaryAction.label}</Text>
          </Pressable>
        ) : null}
      </View>
    </View>
  );
}

export function PermissionChecklist({
  status,
  restrictedAcknowledged,
  onAcknowledgeRestricted,
  onOpenOverlay,
  onOpenAppInfo,
  onOpenAccessibility,
  onOpenBattery,
  onRefresh,
}: PermissionChecklistProps) {
  const showRestricted = status.restrictedSettingsRequired;
  const restrictedDone = !showRestricted || restrictedAcknowledged || status.accessibilityEnabled;
  const requiredTotal = showRestricted ? 3 : 2;
  const requiredDone =
    (status.overlayGranted ? 1 : 0) +
    (showRestricted && restrictedDone ? 1 : 0) +
    (status.accessibilityEnabled ? 1 : 0);

  const allRequiredReady = status.overlayGranted && status.accessibilityEnabled;
  const progressPct = Math.round((requiredDone / requiredTotal) * 100);

  return (
    <View style={styles.container}>
      <View style={styles.headerRow}>
        <View style={styles.headerTextWrap}>
          <Text style={styles.sectionTitle}>
            {allRequiredReady ? 'Permissions Ready' : 'Quick Permission Setup'}
          </Text>
          <Text style={styles.sectionSubtitle}>
            {allRequiredReady
              ? 'All required settings are enabled — EmojiPulse is ready.'
              : 'Tap any link below to jump straight to that Android setting.'}
          </Text>
        </View>
        <Pressable
          onPress={onRefresh}
          style={({ pressed }) => [styles.refreshPill, pressed && styles.pressed]}
        >
          <Text style={styles.refreshText}>↻ Check</Text>
        </Pressable>
      </View>

      <View style={styles.progressTrack}>
        <View
          style={[
            styles.progressFill,
            {
              width: `${progressPct}%`,
              backgroundColor: allRequiredReady ? theme.success : theme.primary,
            },
          ]}
        />
      </View>
      <Text style={styles.progressLabel}>
        {requiredDone} / {requiredTotal} required steps complete
      </Text>

      <StepItem
        stepNumber={1}
        title="Display over other apps"
        description="Lets EmojiPulse float smooth, touch-passthrough animations over your chat screen."
        done={status.overlayGranted}
        linkLabel="Open Overlay Setting"
        onPressLink={onOpenOverlay}
      />

      {showRestricted ? (
        <StepItem
          stepNumber={2}
          title="Allow restricted settings"
          description="Required once on Android 13+ for sideloaded APKs before Accessibility can turn on."
          hint="Tip: On App Info, tap ⋮ (top-right) → Allow restricted settings."
          done={restrictedDone}
          linkLabel="Open App Info"
          onPressLink={onOpenAppInfo}
          secondaryAction={{
            label: 'Done',
            onPress: onAcknowledgeRestricted,
          }}
        />
      ) : null}

      <StepItem
        stepNumber={showRestricted ? 3 : 2}
        title="EmojiPulse Screen Reader"
        description="Reads Unicode emojis visible in your selected chat apps. Everything stays on your phone."
        hint="Find 'EmojiPulse Screen Reader' in Downloaded apps and toggle it ON."
        done={status.accessibilityEnabled}
        linkLabel="Open Accessibility Setting"
        onPressLink={onOpenAccessibility}
      />

      <StepItem
        stepNumber={showRestricted ? 4 : 3}
        title="Unrestricted battery"
        description="Stops Android from putting the animation engine to sleep in the background."
        done={status.batteryOptimizationIgnored}
        optional
        linkLabel="Open Battery Setting"
        onPressLink={onOpenBattery}
      />
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    backgroundColor: theme.surface,
    borderRadius: 20,
    padding: 16,
    borderWidth: 1,
    borderColor: theme.border,
    gap: 12,
  },
  headerRow: {
    flexDirection: 'row',
    alignItems: 'flex-start',
    justifyContent: 'space-between',
    gap: 10,
  },
  headerTextWrap: {
    flex: 1,
  },
  sectionTitle: {
    color: theme.text,
    fontSize: 17,
    fontWeight: '700',
  },
  sectionSubtitle: {
    color: theme.textMuted,
    fontSize: 13,
    marginTop: 3,
    lineHeight: 18,
  },
  refreshPill: {
    backgroundColor: theme.surfaceElevated,
    borderRadius: 12,
    paddingHorizontal: 10,
    paddingVertical: 6,
    borderWidth: 1,
    borderColor: theme.border,
  },
  refreshText: {
    color: theme.text,
    fontSize: 12,
    fontWeight: '600',
  },
  progressTrack: {
    height: 6,
    borderRadius: 99,
    backgroundColor: theme.surfaceElevated,
    overflow: 'hidden',
  },
  progressFill: {
    height: '100%',
    borderRadius: 99,
  },
  progressLabel: {
    color: theme.textDim,
    fontSize: 12,
    fontWeight: '600',
    marginTop: -6,
  },
  stepCard: {
    backgroundColor: theme.surfaceSoft,
    borderRadius: 16,
    padding: 13,
    borderWidth: 1,
    borderColor: theme.border,
    gap: 10,
  },
  stepCardDone: {
    borderColor: 'rgba(34, 197, 94, 0.35)',
    backgroundColor: 'rgba(34, 197, 94, 0.06)',
  },
  stepHeader: {
    flexDirection: 'row',
    alignItems: 'flex-start',
    gap: 11,
  },
  stepBadge: {
    width: 26,
    height: 26,
    borderRadius: 13,
    backgroundColor: theme.primarySoft,
    borderWidth: 1,
    borderColor: theme.primary,
    alignItems: 'center',
    justifyContent: 'center',
    marginTop: 1,
  },
  stepBadgeDone: {
    backgroundColor: theme.success,
    borderColor: theme.success,
  },
  stepBadgeText: {
    color: '#C7B8FF',
    fontSize: 13,
    fontWeight: '800',
  },
  stepBadgeTextDone: {
    color: '#07140C',
  },
  stepTitleWrap: {
    flex: 1,
  },
  titleRow: {
    flexDirection: 'row',
    alignItems: 'center',
    flexWrap: 'wrap',
    gap: 6,
  },
  stepTitle: {
    color: theme.text,
    fontSize: 14.5,
    fontWeight: '700',
  },
  optionalPill: {
    backgroundColor: theme.surfaceElevated,
    borderRadius: 6,
    paddingHorizontal: 6,
    paddingVertical: 2,
  },
  optionalText: {
    color: theme.textDim,
    fontSize: 10.5,
    fontWeight: '600',
  },
  stepDesc: {
    color: theme.textMuted,
    fontSize: 12.5,
    marginTop: 3,
    lineHeight: 17,
  },
  stepHint: {
    color: theme.warning,
    fontSize: 12,
    marginTop: 5,
    lineHeight: 16,
  },
  stepActions: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 8,
    marginLeft: 37,
  },
  linkButton: {
    backgroundColor: theme.primarySoft,
    borderWidth: 1,
    borderColor: 'rgba(124, 92, 255, 0.45)',
    borderRadius: 10,
    paddingHorizontal: 12,
    paddingVertical: 8,
  },
  linkButtonDone: {
    backgroundColor: 'rgba(34, 197, 94, 0.12)',
    borderColor: 'rgba(34, 197, 94, 0.35)',
  },
  linkButtonText: {
    color: theme.link,
    fontSize: 12.5,
    fontWeight: '700',
    textDecorationLine: 'underline',
  },
  linkButtonTextDone: {
    color: '#86EFAC',
    textDecorationLine: 'none',
  },
  secondaryBtn: {
    backgroundColor: theme.surfaceElevated,
    borderRadius: 10,
    borderWidth: 1,
    borderColor: theme.border,
    paddingHorizontal: 12,
    paddingVertical: 8,
  },
  secondaryBtnText: {
    color: theme.text,
    fontSize: 12.5,
    fontWeight: '600',
  },
  pressed: {
    opacity: 0.72,
    transform: [{ scale: 0.98 }],
  },
});

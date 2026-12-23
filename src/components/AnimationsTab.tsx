import React, { useState } from 'react';
import {
  Pressable,
  StyleSheet,
  Switch,
  Text,
  TextInput,
  View,
} from 'react-native';
import {
  ANIMATION_STYLES,
  AnimationIntensity,
  AnimationSize,
  AnimationStyle,
  EmojiPulseConfig,
} from '../types';
import { theme } from '../theme';

interface AnimationsTabProps {
  config: EmojiPulseConfig;
  onUpdateConfig: (updates: Partial<EmojiPulseConfig>) => void;
  onPreview: (emoji: string, style: AnimationStyle) => void;
}

const INTENSITY_OPTIONS: Array<{ id: AnimationIntensity; label: string }> = [
  { id: 'light', label: 'Light' },
  { id: 'normal', label: 'Normal' },
  { id: 'party', label: 'Party' },
];

const SIZE_OPTIONS: Array<{ id: AnimationSize; label: string }> = [
  { id: 'small', label: 'Small' },
  { id: 'medium', label: 'Medium' },
  { id: 'large', label: 'Large' },
];

const COOLDOWN_OPTIONS: Array<{ ms: number; label: string }> = [
  { ms: 500, label: '0.5s' },
  { ms: 1200, label: '1.2s' },
  { ms: 2500, label: '2.5s' },
  { ms: 5000, label: '5s' },
];

export function AnimationsTab({
  config,
  onUpdateConfig,
  onPreview,
}: AnimationsTabProps) {
  const [emojiInput, setEmojiInput] = useState('🔥');
  const [selectedStyle, setSelectedStyle] = useState<AnimationStyle>('burst');

  const ruleEntries = Object.entries(config.customRules);

  const handleAddRule = () => {
    const trimmed = emojiInput.trim();
    if (!trimmed) return;
    onUpdateConfig({
      customRules: {
        ...config.customRules,
        [trimmed]: selectedStyle,
      },
    });
    onPreview(trimmed, selectedStyle);
  };

  const handleRemoveRule = (emoji: string) => {
    const next = { ...config.customRules };
    delete next[emoji];
    onUpdateConfig({ customRules: next });
  };

  return (
    <View style={styles.container}>
      <View style={styles.card}>
        <Text style={styles.cardTitle}>Animation Feel</Text>
        <Text style={styles.cardSubtitle}>
          Tune how big, intense, and frequent chat reactions appear.
        </Text>

        <Text style={styles.fieldLabel}>Intensity</Text>
        <View style={styles.segmentRow}>
          {INTENSITY_OPTIONS.map((opt) => {
            const active = config.intensity === opt.id;
            return (
              <Pressable
                key={opt.id}
                onPress={() => onUpdateConfig({ intensity: opt.id })}
                style={[styles.segmentBtn, active && styles.segmentBtnActive]}
              >
                <Text style={[styles.segmentText, active && styles.segmentTextActive]}>
                  {opt.label}
                </Text>
              </Pressable>
            );
          })}
        </View>

        <Text style={styles.fieldLabel}>Emoji Size</Text>
        <View style={styles.segmentRow}>
          {SIZE_OPTIONS.map((opt) => {
            const active = config.sizeScale === opt.id;
            return (
              <Pressable
                key={opt.id}
                onPress={() => onUpdateConfig({ sizeScale: opt.id })}
                style={[styles.segmentBtn, active && styles.segmentBtnActive]}
              >
                <Text style={[styles.segmentText, active && styles.segmentTextActive]}>
                  {opt.label}
                </Text>
              </Pressable>
            );
          })}
        </View>

        <Text style={styles.fieldLabel}>Cooldown Between Triggers</Text>
        <View style={styles.segmentRow}>
          {COOLDOWN_OPTIONS.map((opt) => {
            const active = config.cooldownMs === opt.ms;
            return (
              <Pressable
                key={opt.ms}
                onPress={() => onUpdateConfig({ cooldownMs: opt.ms })}
                style={[styles.segmentBtn, active && styles.segmentBtnActive]}
              >
                <Text style={[styles.segmentText, active && styles.segmentTextActive]}>
                  {opt.label}
                </Text>
              </Pressable>
            );
          })}
        </View>

        <View style={styles.switchRow}>
          <View style={styles.switchTextWrap}>
            <Text style={styles.switchTitle}>Open chats only</Text>
            <Text style={styles.switchDesc}>
              Ignore the Chats list, Updates, Calls, and contact names in the header.
            </Text>
          </View>
          <Switch
            value={config.insideChatOnly}
            onValueChange={(v) => onUpdateConfig({ insideChatOnly: v })}
            trackColor={{ false: theme.surfaceElevated, true: theme.primary }}
            thumbColor="#FFFFFF"
          />
        </View>

        <View style={styles.switchRow}>
          <View style={styles.switchTextWrap}>
            <Text style={styles.switchTitle}>Reactions only</Text>
            <Text style={styles.switchDesc}>
              Only animate message reactions (ignore regular emojis inside text messages).
            </Text>
          </View>
          <Switch
            value={config.reactionsOnly}
            onValueChange={(v) => onUpdateConfig({ reactionsOnly: v })}
            trackColor={{ false: theme.surfaceElevated, true: theme.primary }}
            thumbColor="#FFFFFF"
          />
        </View>

        <View style={styles.switchRow}>
          <View style={styles.switchTextWrap}>
            <Text style={styles.switchTitle}>Skip typing box</Text>
            <Text style={styles.switchDesc}>
              Ignore emojis while you are still typing in the message bar.
            </Text>
          </View>
          <Switch
            value={config.skipEditable}
            onValueChange={(v) => onUpdateConfig({ skipEditable: v })}
            trackColor={{ false: theme.surfaceElevated, true: theme.primary }}
            thumbColor="#FFFFFF"
          />
        </View>
      </View>

      <View style={styles.card}>
        <Text style={styles.cardTitle}>Custom Emoji Rules</Text>
        <Text style={styles.cardSubtitle}>
          Override the default animation style for any specific emoji.
        </Text>

        <View style={styles.inputRow}>
          <TextInput
            value={emojiInput}
            onChangeText={setEmojiInput}
            placeholder="❤️"
            placeholderTextColor={theme.textDim}
            style={styles.emojiInput}
            maxLength={8}
          />
          <View style={styles.styleGrid}>
            {ANIMATION_STYLES.map((st) => {
              const active = selectedStyle === st.id;
              return (
                <Pressable
                  key={st.id}
                  onPress={() => setSelectedStyle(st.id)}
                  style={[styles.styleChip, active && styles.styleChipActive]}
                >
                  <Text style={styles.styleChipText}>
                    {st.icon} {st.label}
                  </Text>
                </Pressable>
              );
            })}
          </View>
        </View>

        <Pressable
          onPress={handleAddRule}
          style={({ pressed }) => [styles.primaryBtn, pressed && styles.pressed]}
        >
          <Text style={styles.primaryBtnText}>Save Rule & Preview</Text>
        </Pressable>

        {ruleEntries.length === 0 ? (
          <Text style={styles.emptyText}>
            No custom rules yet — built-in smart styles are active for all emojis.
          </Text>
        ) : (
          <View style={styles.ruleList}>
            {ruleEntries.map(([emoji, style]) => {
              const meta = ANIMATION_STYLES.find((s) => s.id === style);
              return (
                <View key={emoji} style={styles.ruleRow}>
                  <Pressable
                    onPress={() => onPreview(emoji, style)}
                    style={styles.ruleLeft}
                  >
                    <Text style={styles.ruleEmoji}>{emoji}</Text>
                    <View>
                      <Text style={styles.ruleStyleName}>
                        {meta ? `${meta.icon} ${meta.label}` : style}
                      </Text>
                      <Text style={styles.ruleHint}>Tap to preview</Text>
                    </View>
                  </Pressable>
                  <Pressable
                    onPress={() => handleRemoveRule(emoji)}
                    style={styles.deleteBtn}
                  >
                    <Text style={styles.deleteBtnText}>Remove</Text>
                  </Pressable>
                </View>
              );
            })}
          </View>
        )}
      </View>

      <View style={styles.card}>
        <Text style={styles.cardTitle}>Built-in Style Guide</Text>
        <View style={styles.guideGrid}>
          {ANIMATION_STYLES.map((st) => (
            <Pressable
              key={st.id}
              onPress={() =>
                onPreview(
                  st.id === 'rain' ? '❤️' : st.id === 'burst' ? '🎉' : st.id === 'bounce' ? '😂' : '🔥',
                  st.id
                )
              }
              style={({ pressed }) => [styles.guideCard, pressed && styles.pressed]}
            >
              <Text style={styles.guideIcon}>{st.icon}</Text>
              <Text style={styles.guideLabel}>{st.label}</Text>
              <Text style={styles.guideDesc}>{st.description}</Text>
            </Pressable>
          ))}
        </View>
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    gap: 14,
  },
  card: {
    backgroundColor: theme.surface,
    borderRadius: 20,
    padding: 16,
    borderWidth: 1,
    borderColor: theme.border,
    gap: 12,
  },
  cardTitle: {
    color: theme.text,
    fontSize: 17,
    fontWeight: '700',
  },
  cardSubtitle: {
    color: theme.textMuted,
    fontSize: 13,
    marginTop: -6,
    lineHeight: 18,
  },
  fieldLabel: {
    color: theme.textMuted,
    fontSize: 12,
    fontWeight: '700',
    textTransform: 'uppercase',
    letterSpacing: 0.6,
    marginTop: 2,
  },
  segmentRow: {
    flexDirection: 'row',
    gap: 8,
  },
  segmentBtn: {
    flex: 1,
    backgroundColor: theme.surfaceElevated,
    borderRadius: 12,
    paddingVertical: 10,
    alignItems: 'center',
    borderWidth: 1,
    borderColor: theme.border,
  },
  segmentBtnActive: {
    backgroundColor: theme.primarySoft,
    borderColor: theme.primary,
  },
  segmentText: {
    color: theme.textMuted,
    fontSize: 13,
    fontWeight: '600',
  },
  segmentTextActive: {
    color: '#D8CCFF',
    fontWeight: '700',
  },
  switchRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: 12,
    paddingTop: 6,
    borderTopWidth: 1,
    borderTopColor: theme.border,
  },
  switchTextWrap: {
    flex: 1,
  },
  switchTitle: {
    color: theme.text,
    fontSize: 14.5,
    fontWeight: '700',
  },
  switchDesc: {
    color: theme.textMuted,
    fontSize: 12.5,
    marginTop: 2,
  },
  inputRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 10,
  },
  emojiInput: {
    width: 64,
    height: 64,
    borderRadius: 16,
    backgroundColor: theme.surfaceElevated,
    borderWidth: 1,
    borderColor: theme.border,
    textAlign: 'center',
    fontSize: 28,
    color: theme.text,
  },
  styleGrid: {
    flex: 1,
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: 6,
  },
  styleChip: {
    backgroundColor: theme.surfaceElevated,
    borderRadius: 10,
    borderWidth: 1,
    borderColor: theme.border,
    paddingHorizontal: 10,
    paddingVertical: 7,
  },
  styleChipActive: {
    backgroundColor: theme.primarySoft,
    borderColor: theme.primary,
  },
  styleChipText: {
    color: theme.text,
    fontSize: 12.5,
    fontWeight: '600',
  },
  primaryBtn: {
    backgroundColor: theme.primary,
    borderRadius: 14,
    paddingVertical: 12,
    alignItems: 'center',
  },
  primaryBtnText: {
    color: '#FFFFFF',
    fontSize: 14,
    fontWeight: '700',
  },
  emptyText: {
    color: theme.textDim,
    fontSize: 12.5,
    textAlign: 'center',
    paddingVertical: 6,
  },
  ruleList: {
    gap: 8,
  },
  ruleRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    backgroundColor: theme.surfaceSoft,
    borderRadius: 14,
    paddingHorizontal: 12,
    paddingVertical: 10,
    borderWidth: 1,
    borderColor: theme.border,
  },
  ruleLeft: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 10,
  },
  ruleEmoji: {
    fontSize: 24,
  },
  ruleStyleName: {
    color: theme.text,
    fontSize: 13.5,
    fontWeight: '700',
  },
  ruleHint: {
    color: theme.textDim,
    fontSize: 11.5,
  },
  deleteBtn: {
    paddingHorizontal: 10,
    paddingVertical: 6,
    borderRadius: 8,
    backgroundColor: theme.accentSoft,
  },
  deleteBtnText: {
    color: '#FDA4AF',
    fontSize: 12,
    fontWeight: '700',
  },
  guideGrid: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: 8,
  },
  guideCard: {
    width: '48%',
    backgroundColor: theme.surfaceSoft,
    borderRadius: 14,
    padding: 12,
    borderWidth: 1,
    borderColor: theme.border,
    gap: 2,
  },
  guideIcon: {
    fontSize: 22,
  },
  guideLabel: {
    color: theme.text,
    fontSize: 14,
    fontWeight: '700',
    marginTop: 4,
  },
  guideDesc: {
    color: theme.textMuted,
    fontSize: 12,
  },
  pressed: {
    opacity: 0.78,
    transform: [{ scale: 0.98 }],
  },
});

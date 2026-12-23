import React, { useCallback, useEffect, useState } from 'react';
import {
  Alert,
  AppState,
  Platform,
  Pressable,
  ScrollView,
  StatusBar as RNStatusBar,
  StyleSheet,
  Switch,
  Text,
  View,
} from 'react-native';
import { StatusBar } from 'expo-status-bar';
import * as Updates from 'expo-updates';
import { AnimationsTab } from './src/components/AnimationsTab';
import { AppsTab } from './src/components/AppsTab';
import { PermissionChecklist } from './src/components/PermissionChecklist';
import { UpdateModal, UpdateModalState } from './src/components/UpdateModal';
import {
  clearDebugLogs,
  clearRecentEvents,
  getConfig,
  getDebugLogs,
  getPermissionStatus,
  getRecentEvents,
  isNativeEngineAvailable,
  openAccessibilitySettings,
  openAppInfoSettings,
  openBatterySettings,
  openOverlaySettings,
  triggerTestAnimation,
  updateConfig,
} from './src/native/emojiPulse';
import { theme } from './src/theme';
import {
  AnimationStyle,
  DEFAULT_CONFIG,
  DEFAULT_PERMISSIONS,
  EmojiPulseConfig,
  PermissionStatus,
  QUICK_TEST_EMOJIS,
  RecentEmojiEvent,
} from './src/types';

type TabKey = 'setup' | 'effects' | 'apps';

function formatRelativeTime(timestamp: number): string {
  if (!timestamp) return 'just now';
  const diffSec = Math.max(0, Math.floor((Date.now() - timestamp) / 1000));
  if (diffSec < 60) return `${diffSec}s ago`;
  const diffMin = Math.floor(diffSec / 60);
  if (diffMin < 60) return `${diffMin}m ago`;
  const diffHr = Math.floor(diffMin / 60);
  return `${diffHr}h ago`;
}

export default function App() {
  const [activeTab, setActiveTab] = useState<TabKey>('setup');
  const [permissions, setPermissions] = useState<PermissionStatus>(DEFAULT_PERMISSIONS);
  const [config, setConfig] = useState<EmojiPulseConfig>(DEFAULT_CONFIG);
  const [recentEvents, setRecentEvents] = useState<RecentEmojiEvent[]>([]);
  const [restrictedAcknowledged, setRestrictedAcknowledged] = useState(false);
  const [showChecklistWhenReady, setShowChecklistWhenReady] = useState(false);
  const [feedbackMessage, setFeedbackMessage] = useState<string | null>(null);
  const [updateState, setUpdateState] = useState<UpdateModalState>({ phase: 'hidden' });
  const [checkingUpdate, setCheckingUpdate] = useState(false);
  const [debugLogs, setDebugLogs] = useState<string[]>([]);
  const [showDebug, setShowDebug] = useState(false);

  const showToast = useCallback((message: string) => {
    setFeedbackMessage(message);
    setTimeout(() => {
      setFeedbackMessage((curr) => (curr === message ? null : curr));
    }, 2600);
  }, []);

  const checkForOtaUpdate = useCallback(
    async (manual: boolean) => {
      if (!Updates.isEnabled || __DEV__) {
        if (manual) {
          showToast('OTA checks run inside the installed release APK.');
        }
        return;
      }
      if (manual) setCheckingUpdate(true);
      try {
        const result = await Updates.checkForUpdateAsync();
        if (result.isAvailable) {
          setUpdateState({
            phase: 'available',
            channel: Updates.channel,
            runtimeVersion: Updates.runtimeVersion,
          });
        } else if (manual) {
          showToast("You're on the latest version!");
        }
      } catch {
        if (manual) {
          showToast('Could not check for updates right now.');
        }
      } finally {
        if (manual) setCheckingUpdate(false);
      }
    },
    [showToast]
  );

  const handleApplyOtaUpdate = useCallback(async () => {
    setUpdateState({ phase: 'downloading' });
    try {
      const fetched = await Updates.fetchUpdateAsync();
      if (fetched.isNew) {
        await Updates.reloadAsync();
      } else {
        setUpdateState({ phase: 'hidden' });
        showToast("You're already up to date.");
      }
    } catch {
      setUpdateState({
        phase: 'error',
        message: 'Could not download the update. Check your internet connection and try again.',
      });
    }
  }, [showToast]);

  const refreshAll = useCallback(async () => {
    try {
      const [status, cfg, events, logs] = await Promise.all([
        getPermissionStatus(),
        getConfig(),
        getRecentEvents(),
        getDebugLogs(),
      ]);
      setPermissions(status);
      setConfig(cfg);
      setRecentEvents(events);
      setDebugLogs(logs);
    } catch {
      // Keep previous state on transient native error
    }
  }, []);

  useEffect(() => {
    refreshAll();
    // Check for an OTA update once when the user freshly opens the app
    checkForOtaUpdate(false);
    const sub = AppState.addEventListener('change', (nextState) => {
      if (nextState === 'active') {
        refreshAll();
      }
    });
    return () => sub.remove();
  }, [refreshAll, checkForOtaUpdate]);

  const handleUpdateConfig = useCallback(async (updates: Partial<EmojiPulseConfig>) => {
    setConfig((prev) => ({ ...prev, ...updates }));
    try {
      const saved = await updateConfig(updates);
      setConfig(saved);
    } catch {
      showToast('Could not save setting');
    }
  }, [showToast]);

  const handlePreview = useCallback(
    async (emoji: string, style?: AnimationStyle) => {
      if (!isNativeEngineAvailable) {
        showToast('Preview needs the installed Android APK build.');
        return;
      }
      const res = await triggerTestAnimation(emoji, style);
      if (!res.played) {
        if (res.reason === 'overlay_missing') {
          Alert.alert(
            'Enable Overlay Permission',
            'Turn on "Display over other apps" first so EmojiPulse can draw animations on your screen.',
            [
              { text: 'Later', style: 'cancel' },
              {
                text: 'Open Setting',
                onPress: () => {
                  openOverlaySettings();
                },
              },
            ]
          );
        } else {
          showToast('Could not play animation right now.');
        }
        return;
      }
      showToast(`Playing ${emoji} (${res.style ?? style ?? 'auto'})`);
    },
    [showToast]
  );

  const handleOpenLink = useCallback(
    async (action: () => Promise<boolean>, label: string) => {
      if (!isNativeEngineAvailable) {
        Alert.alert(
          'Native Build Required',
          `"${label}" opens an Android Settings screen directly once you install the built APK.`
        );
        return;
      }
      const ok = await action();
      if (!ok) {
        showToast(`Could not open ${label}`);
      }
    },
    [showToast]
  );

  const handleClearRecent = useCallback(async () => {
    await clearRecentEvents();
    setRecentEvents([]);
    showToast('Recent activity cleared');
  }, [showToast]);

  const allRequiredReady =
    permissions.overlayGranted && permissions.accessibilityEnabled;

  const statusColor = !allRequiredReady
    ? theme.warning
    : config.enabled
    ? theme.success
    : theme.textDim;

  const statusText = !allRequiredReady
    ? 'Setup Needed'
    : config.enabled
    ? 'Active'
    : 'Paused';

  const topPad = Platform.OS === 'android' ? (RNStatusBar.currentHeight ?? 28) + 10 : 54;

  return (
    <View style={styles.root}>
      <StatusBar style="light" />

      <View style={[styles.header, { paddingTop: topPad }]}>
        <View style={styles.brandRow}>
          <View style={styles.logoCircle}>
            <Text style={styles.logoEmoji}>✨</Text>
          </View>
          <View>
            <Text style={styles.appName}>EmojiPulse</Text>
            <Text style={styles.appTagline}>Live chat emoji animations</Text>
          </View>
        </View>

        <View style={[styles.statusPill, { borderColor: statusColor }]}>
          <View style={[styles.statusDot, { backgroundColor: statusColor }]} />
          <Text style={[styles.statusText, { color: statusColor }]}>{statusText}</Text>
        </View>
      </View>

      {feedbackMessage ? (
        <View style={styles.toast}>
          <Text style={styles.toastText}>{feedbackMessage}</Text>
        </View>
      ) : null}

      <ScrollView
        style={styles.scroll}
        contentContainerStyle={styles.scrollContent}
        showsVerticalScrollIndicator={false}
      >
        {!isNativeEngineAvailable ? (
          <View style={styles.noticeBanner}>
            <Text style={styles.noticeTitle}>Preview Mode (Native APK Needed)</Text>
            <Text style={styles.noticeDesc}>
              The Kotlin Accessibility & Overlay engine runs inside the installed Android APK. Build with{' '}
              <Text style={styles.codeInline}>eas build -p android --profile preview</Text> to enable live screen reading and direct settings links.
            </Text>
          </View>
        ) : null}

        {activeTab === 'setup' ? (
          <View style={styles.tabGap}>
            {/* Master Control Card */}
            <View style={styles.heroCard}>
              <View style={styles.heroRow}>
                <View style={styles.heroText}>
                  <Text style={styles.heroTitle}>
                    {config.enabled ? 'Animations Enabled' : 'Animations Paused'}
                  </Text>
                  <Text style={styles.heroDesc}>
                    {config.allApps
                      ? 'Watching all apps'
                      : `Watching ${config.allowedPackages.length} chat apps`}{' '}
                    • {config.intensity} intensity
                  </Text>
                </View>
                <Switch
                  value={config.enabled}
                  onValueChange={(v) => handleUpdateConfig({ enabled: v })}
                  trackColor={{ false: theme.surfaceElevated, true: theme.primary }}
                  thumbColor="#FFFFFF"
                />
              </View>
            </View>

            {/* Permission Setup Checklist — always visible until ready, collapsible afterward */}
            {!allRequiredReady || showChecklistWhenReady ? (
              <View style={styles.tabGap}>
                <PermissionChecklist
                  status={permissions}
                  restrictedAcknowledged={restrictedAcknowledged}
                  onAcknowledgeRestricted={() => setRestrictedAcknowledged(true)}
                  onOpenOverlay={() => handleOpenLink(openOverlaySettings, 'Overlay Settings')}
                  onOpenAppInfo={() => handleOpenLink(openAppInfoSettings, 'App Info')}
                  onOpenAccessibility={() =>
                    handleOpenLink(openAccessibilitySettings, 'Accessibility Settings')
                  }
                  onOpenBattery={() => handleOpenLink(openBatterySettings, 'Battery Settings')}
                  onRefresh={refreshAll}
                />
                {allRequiredReady ? (
                  <Pressable
                    onPress={() => setShowChecklistWhenReady(false)}
                    style={styles.collapseBtn}
                  >
                    <Text style={styles.collapseBtnText}>Hide Permission Checklist</Text>
                  </Pressable>
                ) : null}
              </View>
            ) : (
              <Pressable
                onPress={() => setShowChecklistWhenReady(true)}
                style={styles.readyBar}
              >
                <Text style={styles.readyBarText}>✓ All required permissions active</Text>
                <Text style={styles.readyBarLink}>Manage ↗</Text>
              </Pressable>
            )}

            {/* Quick Test Bar */}
            <View style={styles.card}>
              <Text style={styles.cardTitle}>Test Live Overlay</Text>
              <Text style={styles.cardSubtitle}>
                Tap any emoji to fire the real floating animation on your screen.
              </Text>
              <View style={styles.testGrid}>
                {QUICK_TEST_EMOJIS.map((item) => (
                  <Pressable
                    key={item.emoji + item.style}
                    onPress={() => handlePreview(item.emoji, item.style)}
                    style={({ pressed }) => [styles.testChip, pressed && styles.pressed]}
                  >
                    <Text style={styles.testEmoji}>{item.emoji}</Text>
                    <Text style={styles.testLabel}>{item.label}</Text>
                  </Pressable>
                ))}
              </View>
            </View>

            {/* Recent Local Activity */}
            <View style={styles.card}>
              <View style={styles.recentHeader}>
                <View>
                  <Text style={styles.cardTitle}>Recent Reactions</Text>
                  <Text style={styles.cardSubtitle}>Stored locally on this device only.</Text>
                </View>
                {recentEvents.length > 0 ? (
                  <Pressable onPress={handleClearRecent} style={styles.clearPill}>
                    <Text style={styles.clearPillText}>Clear</Text>
                  </Pressable>
                ) : null}
              </View>

              {recentEvents.length === 0 ? (
                <Text style={styles.emptyText}>
                  No emojis detected yet. Open a chat app after enabling permissions and watch the magic happen!
                </Text>
              ) : (
                <View style={styles.recentList}>
                  {recentEvents.slice(0, 8).map((ev, idx) => (
                    <View key={`${ev.timestamp}-${idx}`} style={styles.recentRow}>
                      <Text style={styles.recentEmoji}>{ev.emoji}</Text>
                      <View style={styles.recentMeta}>
                        <Text style={styles.recentApp}>{ev.appLabel}</Text>
                        <Text style={styles.recentStyle}>{ev.style} animation</Text>
                      </View>
                      <Text style={styles.recentTime}>
                        {formatRelativeTime(ev.timestamp)}
                      </Text>
                    </View>
                  ))}
                </View>
              )}
            </View>
            {/* App Version & OTA Updates */}
            <View style={styles.updateCard}>
              <View style={styles.updateInfo}>
                <Text style={styles.updateTitle}>EmojiPulse v1.4.0</Text>
                <Text style={styles.updateSub}>
                  Over-the-air updates {Updates.channel ? `(${Updates.channel})` : '(auto on launch)'}
                </Text>
              </View>
              <Pressable
                onPress={() => checkForOtaUpdate(true)}
                disabled={checkingUpdate}
                style={({ pressed }) => [styles.updateCheckBtn, pressed && styles.pressed]}
              >
                <Text style={styles.updateCheckText}>
                  {checkingUpdate ? 'Checking…' : 'Check Updates'}
                </Text>
              </Pressable>
            </View>

            {/* On-device Debug Inspector */}
            <View style={styles.card}>
              <Pressable
                onPress={() => setShowDebug((v) => !v)}
                style={styles.recentHeader}
              >
                <View>
                  <Text style={styles.cardTitle}>Live Diagnostics</Text>
                  <Text style={styles.cardSubtitle}>
                    Service: {permissions.accessibilityConnected ? 'Connected ✓' : 'Not connected'}
                  </Text>
                </View>
                <Text style={styles.readyBarLink}>{showDebug ? 'Hide' : 'View'}</Text>
              </Pressable>
              {showDebug ? (
                <View style={styles.debugWrap}>
                  {debugLogs.length === 0 ? (
                    <Text style={styles.emptyText}>
                      No diagnostic events yet — open a chat and return here.
                    </Text>
                  ) : (
                    debugLogs.map((line, i) => (
                      <Text key={`${i}-${line}`} style={styles.debugLine}>
                        {line}
                      </Text>
                    ))
                  )}
                  <View style={styles.debugActions}>
                    <Pressable onPress={refreshAll} style={styles.clearPill}>
                      <Text style={styles.clearPillText}>Refresh</Text>
                    </Pressable>
                    <Pressable
                      onPress={async () => {
                        await clearDebugLogs();
                        setDebugLogs([]);
                      }}
                      style={styles.clearPill}
                    >
                      <Text style={styles.clearPillText}>Clear</Text>
                    </Pressable>
                  </View>
                </View>
              ) : null}
            </View>
          </View>
        ) : null}

        {activeTab === 'effects' ? (
          <AnimationsTab
            config={config}
            onUpdateConfig={handleUpdateConfig}
            onPreview={handlePreview}
          />
        ) : null}

        {activeTab === 'apps' ? (
          <AppsTab config={config} onUpdateConfig={handleUpdateConfig} />
        ) : null}
      </ScrollView>

      {/* Bottom Tab Bar */}
      <View style={styles.tabBarWrap}>
        <View style={styles.tabBar}>
          {(
            [
              { key: 'setup', icon: '⚡', label: 'Setup' },
              { key: 'effects', icon: '✨', label: 'Effects' },
              { key: 'apps', icon: '💬', label: 'Apps' },
            ] as const
          ).map((tab) => {
            const active = activeTab === tab.key;
            return (
              <Pressable
                key={tab.key}
                onPress={() => setActiveTab(tab.key)}
                style={[styles.tabItem, active && styles.tabItemActive]}
              >
                <Text style={styles.tabIcon}>{tab.icon}</Text>
                <Text style={[styles.tabLabel, active && styles.tabLabelActive]}>
                  {tab.label}
                </Text>
              </Pressable>
            );
          })}
        </View>
      </View>
      <UpdateModal
        state={updateState}
        onUpdateNow={handleApplyOtaUpdate}
        onDismiss={() => setUpdateState({ phase: 'hidden' })}
      />
    </View>
  );
}

const styles = StyleSheet.create({
  root: {
    flex: 1,
    backgroundColor: theme.bg,
  },
  header: {
    paddingHorizontal: 18,
    paddingBottom: 14,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    borderBottomWidth: 1,
    borderBottomColor: 'rgba(37, 48, 74, 0.7)',
  },
  brandRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 11,
  },
  logoCircle: {
    width: 40,
    height: 40,
    borderRadius: 14,
    backgroundColor: theme.primarySoft,
    borderWidth: 1,
    borderColor: theme.primary,
    alignItems: 'center',
    justifyContent: 'center',
  },
  logoEmoji: {
    fontSize: 20,
  },
  appName: {
    color: theme.text,
    fontSize: 20,
    fontWeight: '800',
    letterSpacing: -0.3,
  },
  appTagline: {
    color: theme.textDim,
    fontSize: 12,
    marginTop: -1,
  },
  statusPill: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 6,
    borderWidth: 1,
    borderRadius: 999,
    paddingHorizontal: 10,
    paddingVertical: 5,
    backgroundColor: theme.surface,
  },
  statusDot: {
    width: 7,
    height: 7,
    borderRadius: 4,
  },
  statusText: {
    fontSize: 11.5,
    fontWeight: '700',
  },
  toast: {
    marginHorizontal: 16,
    marginTop: 10,
    backgroundColor: theme.surfaceElevated,
    borderRadius: 12,
    paddingVertical: 8,
    paddingHorizontal: 12,
    borderWidth: 1,
    borderColor: theme.primary,
    alignItems: 'center',
  },
  toastText: {
    color: theme.text,
    fontSize: 12.5,
    fontWeight: '600',
  },
  scroll: {
    flex: 1,
  },
  scrollContent: {
    padding: 16,
    paddingBottom: 110,
    gap: 14,
  },
  tabGap: {
    gap: 14,
  },
  noticeBanner: {
    backgroundColor: 'rgba(245, 158, 11, 0.12)',
    borderRadius: 16,
    borderWidth: 1,
    borderColor: 'rgba(245, 158, 11, 0.38)',
    padding: 13,
    gap: 4,
  },
  noticeTitle: {
    color: '#FCD34D',
    fontSize: 13.5,
    fontWeight: '700',
  },
  noticeDesc: {
    color: '#FDE68A',
    fontSize: 12,
    lineHeight: 17,
  },
  codeInline: {
    fontWeight: '700',
    color: '#FFFFFF',
  },
  heroCard: {
    backgroundColor: theme.surface,
    borderRadius: 20,
    padding: 16,
    borderWidth: 1,
    borderColor: 'rgba(124, 92, 255, 0.45)',
  },
  heroRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: 12,
  },
  heroText: {
    flex: 1,
  },
  heroTitle: {
    color: theme.text,
    fontSize: 17,
    fontWeight: '800',
  },
  heroDesc: {
    color: theme.textMuted,
    fontSize: 13,
    marginTop: 2,
  },
  readyBar: {
    backgroundColor: theme.successSoft,
    borderRadius: 14,
    borderWidth: 1,
    borderColor: 'rgba(34, 197, 94, 0.35)',
    paddingHorizontal: 14,
    paddingVertical: 12,
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
  },
  readyBarText: {
    color: '#86EFAC',
    fontSize: 13.5,
    fontWeight: '700',
  },
  readyBarLink: {
    color: theme.link,
    fontSize: 12.5,
    fontWeight: '700',
    textDecorationLine: 'underline',
  },
  collapseBtn: {
    alignSelf: 'center',
    paddingVertical: 6,
    paddingHorizontal: 14,
  },
  collapseBtnText: {
    color: theme.textMuted,
    fontSize: 12.5,
    fontWeight: '600',
  },
  card: {
    backgroundColor: theme.surface,
    borderRadius: 20,
    padding: 16,
    borderWidth: 1,
    borderColor: theme.border,
    gap: 10,
  },
  cardTitle: {
    color: theme.text,
    fontSize: 17,
    fontWeight: '700',
  },
  cardSubtitle: {
    color: theme.textMuted,
    fontSize: 13,
    marginTop: -4,
    lineHeight: 18,
  },
  testGrid: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: 8,
    marginTop: 4,
  },
  testChip: {
    width: '31%',
    backgroundColor: theme.surfaceSoft,
    borderRadius: 14,
    borderWidth: 1,
    borderColor: theme.border,
    paddingVertical: 12,
    paddingHorizontal: 6,
    alignItems: 'center',
    gap: 4,
  },
  testEmoji: {
    fontSize: 26,
  },
  testLabel: {
    color: theme.textMuted,
    fontSize: 11,
    fontWeight: '600',
    textAlign: 'center',
  },
  recentHeader: {
    flexDirection: 'row',
    alignItems: 'flex-start',
    justifyContent: 'space-between',
    gap: 10,
  },
  clearPill: {
    backgroundColor: theme.surfaceElevated,
    borderRadius: 10,
    paddingHorizontal: 10,
    paddingVertical: 5,
    borderWidth: 1,
    borderColor: theme.border,
  },
  clearPillText: {
    color: theme.textMuted,
    fontSize: 12,
    fontWeight: '600',
  },
  emptyText: {
    color: theme.textDim,
    fontSize: 12.5,
    lineHeight: 18,
    paddingVertical: 8,
  },
  recentList: {
    gap: 8,
  },
  recentRow: {
    flexDirection: 'row',
    alignItems: 'center',
    backgroundColor: theme.surfaceSoft,
    borderRadius: 13,
    paddingHorizontal: 12,
    paddingVertical: 9,
    borderWidth: 1,
    borderColor: theme.border,
    gap: 10,
  },
  recentEmoji: {
    fontSize: 22,
  },
  recentMeta: {
    flex: 1,
  },
  recentApp: {
    color: theme.text,
    fontSize: 13.5,
    fontWeight: '700',
  },
  recentStyle: {
    color: theme.textDim,
    fontSize: 11.5,
    textTransform: 'capitalize',
  },
  recentTime: {
    color: theme.textDim,
    fontSize: 11.5,
    fontWeight: '600',
  },
  updateCard: {
    backgroundColor: theme.surface,
    borderRadius: 18,
    padding: 14,
    borderWidth: 1,
    borderColor: theme.border,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: 10,
  },
  updateInfo: {
    flex: 1,
  },
  updateTitle: {
    color: theme.text,
    fontSize: 14,
    fontWeight: '700',
  },
  updateSub: {
    color: theme.textDim,
    fontSize: 12,
    marginTop: 2,
  },
  updateCheckBtn: {
    backgroundColor: theme.surfaceElevated,
    borderRadius: 10,
    borderWidth: 1,
    borderColor: theme.border,
    paddingHorizontal: 11,
    paddingVertical: 8,
  },
  updateCheckText: {
    color: theme.link,
    fontSize: 12,
    fontWeight: '700',
  },
  debugWrap: {
    marginTop: 6,
    gap: 4,
  },
  debugLine: {
    color: theme.textMuted,
    fontSize: 11,
    fontFamily: Platform.OS === 'android' ? 'monospace' : 'Menlo',
    lineHeight: 15,
  },
  debugActions: {
    flexDirection: 'row',
    gap: 8,
    marginTop: 6,
  },
  tabBarWrap: {
    position: 'absolute',
    left: 16,
    right: 16,
    bottom: Platform.OS === 'android' ? 18 : 26,
  },
  tabBar: {
    flexDirection: 'row',
    backgroundColor: 'rgba(18, 24, 39, 0.96)',
    borderRadius: 22,
    borderWidth: 1,
    borderColor: theme.border,
    padding: 6,
    gap: 6,
  },
  tabItem: {
    flex: 1,
    borderRadius: 16,
    paddingVertical: 10,
    alignItems: 'center',
    justifyContent: 'center',
    gap: 2,
  },
  tabItemActive: {
    backgroundColor: theme.primarySoft,
    borderWidth: 1,
    borderColor: 'rgba(124, 92, 255, 0.4)',
  },
  tabIcon: {
    fontSize: 16,
  },
  tabLabel: {
    color: theme.textDim,
    fontSize: 11.5,
    fontWeight: '600',
  },
  tabLabelActive: {
    color: theme.text,
    fontWeight: '700',
  },
  pressed: {
    opacity: 0.72,
    transform: [{ scale: 0.96 }],
  },
});

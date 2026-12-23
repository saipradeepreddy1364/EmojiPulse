import React from 'react';
import { StyleSheet, Switch, Text, View } from 'react-native';
import { EmojiPulseConfig, POPULAR_CHAT_APPS } from '../types';
import { theme } from '../theme';

interface AppsTabProps {
  config: EmojiPulseConfig;
  onUpdateConfig: (updates: Partial<EmojiPulseConfig>) => void;
}

export function AppsTab({ config, onUpdateConfig }: AppsTabProps) {
  const togglePackage = (pkg: string, nextValue: boolean) => {
    const set = new Set(config.allowedPackages);
    if (nextValue) {
      set.add(pkg);
    } else {
      set.delete(pkg);
    }
    onUpdateConfig({ allowedPackages: Array.from(set) });
  };

  return (
    <View style={styles.container}>
      <View style={styles.card}>
        <View style={styles.allAppsRow}>
          <View style={styles.allAppsText}>
            <Text style={styles.cardTitle}>Watch All Apps</Text>
            <Text style={styles.cardSubtitle}>
              Play emoji animations in any app on your phone (except EmojiPulse itself).
            </Text>
          </View>
          <Switch
            value={config.allApps}
            onValueChange={(v) => onUpdateConfig({ allApps: v })}
            trackColor={{ false: theme.surfaceElevated, true: theme.primary }}
            thumbColor="#FFFFFF"
          />
        </View>
      </View>

      <View style={[styles.card, config.allApps && styles.dimmed]}>
        <Text style={styles.cardTitle}>Selected Chat Apps</Text>
        <Text style={styles.cardSubtitle}>
          {config.allApps
            ? 'Turn off "Watch All Apps" above to pick specific chat apps.'
            : `${config.allowedPackages.length} apps enabled`}
        </Text>

        <View style={styles.list}>
          {POPULAR_CHAT_APPS.map((app) => {
            const enabled = config.allowedPackages.includes(app.packageName);
            return (
              <View key={app.packageName} style={styles.appRow}>
                <View style={styles.appIconWrap}>
                  <Text style={styles.appIcon}>{app.icon}</Text>
                </View>
                <View style={styles.appInfo}>
                  <Text style={styles.appName}>{app.name}</Text>
                  <Text style={styles.appSub}>{app.subtitle}</Text>
                </View>
                <Switch
                  value={config.allApps || enabled}
                  disabled={config.allApps}
                  onValueChange={(v) => togglePackage(app.packageName, v)}
                  trackColor={{ false: theme.surfaceElevated, true: theme.primary }}
                  thumbColor="#FFFFFF"
                />
              </View>
            );
          })}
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
    gap: 10,
  },
  dimmed: {
    opacity: 0.65,
  },
  allAppsRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: 12,
  },
  allAppsText: {
    flex: 1,
  },
  cardTitle: {
    color: theme.text,
    fontSize: 17,
    fontWeight: '700',
  },
  cardSubtitle: {
    color: theme.textMuted,
    fontSize: 13,
    lineHeight: 18,
  },
  list: {
    marginTop: 4,
    gap: 8,
  },
  appRow: {
    flexDirection: 'row',
    alignItems: 'center',
    backgroundColor: theme.surfaceSoft,
    borderRadius: 14,
    paddingHorizontal: 12,
    paddingVertical: 10,
    borderWidth: 1,
    borderColor: theme.border,
    gap: 11,
  },
  appIconWrap: {
    width: 38,
    height: 38,
    borderRadius: 12,
    backgroundColor: theme.surfaceElevated,
    alignItems: 'center',
    justifyContent: 'center',
  },
  appIcon: {
    fontSize: 19,
  },
  appInfo: {
    flex: 1,
  },
  appName: {
    color: theme.text,
    fontSize: 14.5,
    fontWeight: '700',
  },
  appSub: {
    color: theme.textDim,
    fontSize: 12,
    marginTop: 1,
  },
});

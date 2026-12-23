import { NativeModules, Platform } from 'react-native';
import {
  AnimationStyle,
  DEFAULT_CONFIG,
  DEFAULT_PERMISSIONS,
  EmojiPulseConfig,
  PermissionStatus,
  RecentEmojiEvent,
} from '../types';

interface NativeEmojiPulseModule {
  getPermissionStatus(): Promise<PermissionStatus>;
  openOverlaySettings(): Promise<boolean>;
  openAppInfoSettings(): Promise<boolean>;
  openAccessibilitySettings(): Promise<boolean>;
  openBatterySettings(): Promise<boolean>;
  getConfig(): Promise<EmojiPulseConfig>;
  updateConfig(updates: Partial<EmojiPulseConfig>): Promise<EmojiPulseConfig>;
  triggerTestAnimation(
    emoji: string,
    styleOverride: string | null
  ): Promise<{ played: boolean; style?: AnimationStyle; reason?: string }>;
  getRecentEvents(): Promise<RecentEmojiEvent[]>;
  clearRecentEvents(): Promise<boolean>;
  getDebugLogs(): Promise<string[]>;
  clearDebugLogs(): Promise<boolean>;
}

const nativeModule: NativeEmojiPulseModule | undefined =
  Platform.OS === 'android' ? NativeModules.EmojiPulseModule : undefined;

export const isNativeEngineAvailable = Boolean(nativeModule);

export async function getPermissionStatus(): Promise<PermissionStatus> {
  if (!nativeModule) return DEFAULT_PERMISSIONS;
  return nativeModule.getPermissionStatus();
}

export async function openOverlaySettings(): Promise<boolean> {
  if (!nativeModule) return false;
  return nativeModule.openOverlaySettings();
}

export async function openAppInfoSettings(): Promise<boolean> {
  if (!nativeModule) return false;
  return nativeModule.openAppInfoSettings();
}

export async function openAccessibilitySettings(): Promise<boolean> {
  if (!nativeModule) return false;
  return nativeModule.openAccessibilitySettings();
}

export async function openBatterySettings(): Promise<boolean> {
  if (!nativeModule) return false;
  return nativeModule.openBatterySettings();
}

export async function getConfig(): Promise<EmojiPulseConfig> {
  if (!nativeModule) return DEFAULT_CONFIG;
  return nativeModule.getConfig();
}

export async function updateConfig(
  updates: Partial<EmojiPulseConfig>
): Promise<EmojiPulseConfig> {
  if (!nativeModule) {
    return { ...DEFAULT_CONFIG, ...updates };
  }
  return nativeModule.updateConfig(updates);
}

export async function triggerTestAnimation(
  emoji: string,
  styleOverride?: AnimationStyle
): Promise<{ played: boolean; style?: AnimationStyle; reason?: string }> {
  if (!nativeModule) {
    return { played: false, reason: 'native_unavailable' };
  }
  return nativeModule.triggerTestAnimation(emoji, styleOverride ?? null);
}

export async function getRecentEvents(): Promise<RecentEmojiEvent[]> {
  if (!nativeModule) return [];
  return nativeModule.getRecentEvents();
}

export async function clearRecentEvents(): Promise<boolean> {
  if (!nativeModule) return false;
  return nativeModule.clearRecentEvents();
}

export async function getDebugLogs(): Promise<string[]> {
  if (!nativeModule) return [];
  return nativeModule.getDebugLogs();
}

export async function clearDebugLogs(): Promise<boolean> {
  if (!nativeModule) return false;
  return nativeModule.clearDebugLogs();
}

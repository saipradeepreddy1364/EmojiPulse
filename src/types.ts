export type AnimationStyle = 'rain' | 'burst' | 'bounce' | 'rise';

export type AnimationIntensity = 'light' | 'normal' | 'party';

export type AnimationSize = 'small' | 'medium' | 'large';

export interface PermissionStatus {
  overlayGranted: boolean;
  accessibilityEnabled: boolean;
  accessibilityConnected: boolean;
  batteryOptimizationIgnored: boolean;
  androidSdk: number;
  restrictedSettingsRequired: boolean;
  packageName: string;
}

export interface EmojiPulseConfig {
  enabled: boolean;
  allApps: boolean;
  allowedPackages: string[];
  skipEditable: boolean;
  insideChatOnly: boolean;
  reactionsOnly: boolean;
  intensity: AnimationIntensity;
  sizeScale: AnimationSize;
  cooldownMs: number;
  customRules: Record<string, AnimationStyle>;
}

export interface RecentEmojiEvent {
  emoji: string;
  packageName: string;
  appLabel: string;
  style: AnimationStyle;
  timestamp: number;
}

export interface ChatAppOption {
  packageName: string;
  name: string;
  icon: string;
  subtitle: string;
}

export const ANIMATION_STYLES: Array<{
  id: AnimationStyle;
  label: string;
  icon: string;
  description: string;
}> = [
  { id: 'rain', label: 'Rain', icon: '🌧️', description: 'Soft falling shower' },
  { id: 'burst', label: 'Burst', icon: '💥', description: 'Confetti explosion' },
  { id: 'bounce', label: 'Bounce', icon: '🎯', description: 'Hero pop + orbit' },
  { id: 'rise', label: 'Rise', icon: '🚀', description: 'Floating upward drift' },
];

export const QUICK_TEST_EMOJIS: Array<{ emoji: string; style: AnimationStyle; label: string }> = [
  { emoji: '❤️', style: 'rain', label: 'Hearts Rain' },
  { emoji: '🎉', style: 'burst', label: 'Confetti Burst' },
  { emoji: '😂', style: 'bounce', label: 'Laugh Pop' },
  { emoji: '🔥', style: 'rise', label: 'Fire Rise' },
  { emoji: '🥳', style: 'burst', label: 'Party Pop' },
  { emoji: '👏', style: 'bounce', label: 'Clap Bounce' },
];

export const POPULAR_CHAT_APPS: ChatAppOption[] = [
  { packageName: 'com.whatsapp', name: 'WhatsApp', icon: '💬', subtitle: 'Chats & groups' },
  { packageName: 'com.whatsapp.w4b', name: 'WhatsApp Business', icon: '💼', subtitle: 'Business messages' },
  { packageName: 'org.telegram.messenger', name: 'Telegram', icon: '✈️', subtitle: 'Personal & channels' },
  { packageName: 'org.telegram.plus', name: 'Telegram Plus', icon: '🛫', subtitle: 'Plus Messenger' },
  { packageName: 'com.instagram.android', name: 'Instagram', icon: '📸', subtitle: 'Direct messages' },
  { packageName: 'com.facebook.orca', name: 'Messenger', icon: '💙', subtitle: 'Facebook chats' },
  { packageName: 'com.snapchat.android', name: 'Snapchat', icon: '👻', subtitle: 'Chat messages' },
  { packageName: 'com.discord', name: 'Discord', icon: '🎮', subtitle: 'DMs & servers' },
  { packageName: 'org.thoughtcrime.securesms', name: 'Signal', icon: '🔐', subtitle: 'Private chats' },
  { packageName: 'com.google.android.apps.messaging', name: 'Messages', icon: '💭', subtitle: 'SMS / RCS' },
  { packageName: 'com.Slack', name: 'Slack', icon: '🧩', subtitle: 'Workspace DMs' },
  { packageName: 'com.microsoft.teams', name: 'Teams', icon: '👥', subtitle: 'Work chats' },
  { packageName: 'com.twitter.android', name: 'X', icon: '𝕏', subtitle: 'Direct messages' },
];

export const DEFAULT_CONFIG: EmojiPulseConfig = {
  enabled: true,
  allApps: false,
  allowedPackages: POPULAR_CHAT_APPS.map((a) => a.packageName),
  skipEditable: true,
  insideChatOnly: true,
  reactionsOnly: false,
  intensity: 'normal',
  sizeScale: 'medium',
  cooldownMs: 1200,
  customRules: {},
};

export const DEFAULT_PERMISSIONS: PermissionStatus = {
  overlayGranted: false,
  accessibilityEnabled: false,
  accessibilityConnected: false,
  batteryOptimizationIgnored: false,
  androidSdk: 34,
  restrictedSettingsRequired: true,
  packageName: 'com.emojipulse.app',
};

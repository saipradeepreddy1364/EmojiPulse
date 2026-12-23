const fs = require('fs');
const path = require('path');
const {
  withAndroidManifest,
  withStringsXml,
  withMainApplication,
  withDangerousMod,
  AndroidConfig,
} = require('expo/config-plugins');

const DEFAULT_PACKAGE = 'com.emojipulse.app';

const CHAT_QUERY_PACKAGES = [
  'com.whatsapp',
  'com.whatsapp.w4b',
  'org.telegram.messenger',
  'org.telegram.plus',
  'com.instagram.android',
  'com.facebook.orca',
  'com.snapchat.android',
  'com.discord',
  'org.thoughtcrime.securesms',
  'com.google.android.apps.messaging',
  'com.Slack',
  'com.microsoft.teams',
  'com.twitter.android',
];

const ACCESSIBILITY_SERVICE_XML = `<?xml version="1.0" encoding="utf-8"?>
<accessibility-service xmlns:android="http://schemas.android.com/apk/res/android"
    android:accessibilityEventTypes="typeWindowStateChanged|typeWindowContentChanged|typeViewTextChanged|typeViewClicked|typeViewScrolled"
    android:accessibilityFeedbackType="feedbackGeneric"
    android:accessibilityFlags="flagReportViewIds|flagRetrieveInteractiveWindows"
    android:canRetrieveWindowContent="true"
    android:description="@string/emoji_accessibility_service_description"
    android:notificationTimeout="120"
    android:settingsActivity="com.emojipulse.app.MainActivity" />
`;

function ensurePermission(manifest, permissionName) {
  if (!manifest['uses-permission']) {
    manifest['uses-permission'] = [];
  }
  const exists = manifest['uses-permission'].some(
    (entry) => entry.$ && entry.$['android:name'] === permissionName
  );
  if (!exists) {
    manifest['uses-permission'].push({ $: { 'android:name': permissionName } });
  }
}

function withEmojiPulseManifest(config) {
  return withAndroidManifest(config, (cfg) => {
    const manifest = cfg.modResults.manifest;

    ensurePermission(manifest, 'android.permission.SYSTEM_ALERT_WINDOW');
    ensurePermission(manifest, 'android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS');

    // Declare known chat apps in <queries> so Android 11+ can resolve their labels safely
    if (!manifest.queries) {
      manifest.queries = [{}];
    }
    const queriesBlock = manifest.queries[0];
    if (!queriesBlock.package) {
      queriesBlock.package = [];
    }
    for (const pkgName of CHAT_QUERY_PACKAGES) {
      const exists = queriesBlock.package.some(
        (entry) => entry.$ && entry.$['android:name'] === pkgName
      );
      if (!exists) {
        queriesBlock.package.push({ $: { 'android:name': pkgName } });
      }
    }

    const mainApp = AndroidConfig.Manifest.getMainApplicationOrThrow(cfg.modResults);
    if (!mainApp.service) {
      mainApp.service = [];
    }

    const serviceName = '.emojipulse.EmojiAccessibilityService';
    const hasService = mainApp.service.some(
      (s) => s.$ && s.$['android:name'] === serviceName
    );
    if (!hasService) {
      mainApp.service.push({
        $: {
          'android:name': serviceName,
          'android:label': '@string/emoji_accessibility_service_label',
          'android:permission': 'android.permission.BIND_ACCESSIBILITY_SERVICE',
          'android:exported': 'false',
        },
        'intent-filter': [
          {
            action: [
              { $: { 'android:name': 'android.accessibilityservice.AccessibilityService' } },
            ],
          },
        ],
        'meta-data': [
          {
            $: {
              'android:name': 'android.accessibilityservice',
              'android:resource': '@xml/emoji_accessibility_service',
            },
          },
        ],
      });
    }

    return cfg;
  });
}

function withEmojiPulseStrings(config) {
  return withStringsXml(config, (cfg) => {
    cfg.modResults = AndroidConfig.Strings.setStringItem(
      [
        {
          $: { name: 'emoji_accessibility_service_label', translatable: 'false' },
          _: 'EmojiPulse Screen Reader',
        },
        {
          $: { name: 'emoji_accessibility_service_description', translatable: 'false' },
          _: 'Reads emojis shown inside your selected chat apps to play floating screen animations. Processing stays 100% on your device.',
        },
      ],
      cfg.modResults
    );
    return cfg;
  });
}

function withEmojiPulseMainApplication(config) {
  return withMainApplication(config, (cfg) => {
    const appPackage = (cfg.android && cfg.android.package) || DEFAULT_PACKAGE;
    const importLine = `import ${appPackage}.emojipulse.EmojiPulsePackage`;
    let contents = cfg.modResults.contents;

    if (cfg.modResults.language === 'kt') {
      if (!contents.includes(importLine)) {
        contents = contents.replace(
          /^(package\s+[^\r\n]+[\r\n]+)/,
          `$1\n${importLine}\n`
        );
      }

      if (!contents.includes('EmojiPulsePackage()')) {
        const applyPattern = /(PackageList\(this\)\.packages\.apply\s*\{)/;
        if (applyPattern.test(contents)) {
          contents = contents.replace(
            applyPattern,
            `$1\n              add(EmojiPulsePackage())`
          );
        } else {
          const returnPattern = /(val packages = PackageList\(this\)\.packages)/;
          if (returnPattern.test(contents)) {
            contents = contents.replace(
              returnPattern,
              `$1\n            packages.add(EmojiPulsePackage())`
            );
          } else {
            throw new Error(
              '[withEmojiPulse] Could not find PackageList(this).packages in MainApplication.kt'
            );
          }
        }
      }
    } else {
      const javaImport = `${importLine};`;
      if (!contents.includes(javaImport)) {
        contents = contents.replace(
          /^(package\s+[^\r\n]+;[\r\n]+)/,
          `$1\n${javaImport}\n`
        );
      }
      if (!contents.includes('new EmojiPulsePackage()')) {
        contents = contents.replace(
          /(List<ReactPackage>\s+packages\s*=\s*new\s+PackageList\(this\)\.getPackages\(\);)/,
          `$1\n      packages.add(new EmojiPulsePackage());`
        );
      }
    }

    cfg.modResults.contents = contents;
    return cfg;
  });
}

function withEmojiPulseNativeFiles(config) {
  return withDangerousMod(config, [
    'android',
    async (cfg) => {
      const projectRoot = cfg.modRequest.projectRoot;
      const appPackage = (cfg.android && cfg.android.package) || DEFAULT_PACKAGE;
      const packagePath = appPackage.replace(/\./g, path.sep);

      const srcDir = path.join(projectRoot, 'native', 'android', 'emojipulse');
      const dstDir = path.join(
        cfg.modRequest.platformProjectRoot,
        'app',
        'src',
        'main',
        'java',
        packagePath,
        'emojipulse'
      );
      fs.mkdirSync(dstDir, { recursive: true });

      const ktFiles = fs.readdirSync(srcDir).filter((f) => f.endsWith('.kt'));
      for (const file of ktFiles) {
        let code = fs.readFileSync(path.join(srcDir, file), 'utf8');
        code = code.replace(
          /^package\s+com\.emojipulse\.app\.emojipulse/m,
          `package ${appPackage}.emojipulse`
        );
        fs.writeFileSync(path.join(dstDir, file), code, 'utf8');
      }

      const xmlDir = path.join(
        cfg.modRequest.platformProjectRoot,
        'app',
        'src',
        'main',
        'res',
        'xml'
      );
      fs.mkdirSync(xmlDir, { recursive: true });
      const xmlContent = ACCESSIBILITY_SERVICE_XML.replace(
        'com.emojipulse.app.MainActivity',
        `${appPackage}.MainActivity`
      );
      fs.writeFileSync(
        path.join(xmlDir, 'emoji_accessibility_service.xml'),
        xmlContent,
        'utf8'
      );

      return cfg;
    },
  ]);
}

function withEmojiPulse(config) {
  config = withEmojiPulseManifest(config);
  config = withEmojiPulseStrings(config);
  config = withEmojiPulseMainApplication(config);
  config = withEmojiPulseNativeFiles(config);
  return config;
}

module.exports = withEmojiPulse;

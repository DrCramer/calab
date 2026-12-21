// Only sideloaded packages opt in. The trusted repository is compiled into the
// native activity, never supplied by a WebView, deep link or downloaded document.
const fs = require('node:fs/promises');
const path = require('node:path');
const { AndroidConfig, withAndroidManifest, withMainActivity, withDangerousMod } = require('expo/config-plugins');

module.exports = (config, { repo }) => {
  if (!/^[a-zA-Z0-9][a-zA-Z0-9-]*\/[a-zA-Z0-9][a-zA-Z0-9_.-]*$/.test(repo)) {
    throw new Error('CALAB_ANDROID_UPDATE_REPO must be owner/repository');
  }
  config = withDangerousMod(config, ['android', async (mod) => {
    const main = path.join(mod.modRequest.platformProjectRoot, 'app/src/main');
    for (const file of ['java/io/calab/host/CalabUpdates.kt', 'res/xml/calab_updates.xml']) {
      const destination = path.join(main, file);
      await fs.mkdir(path.dirname(destination), { recursive: true });
      await fs.copyFile(path.join(mod.modRequest.projectRoot, 'plugins', 'selfhost', path.basename(file)), destination);
    }
    return mod;
  }]);
  config = withAndroidManifest(config, (mod) => {
    const manifest = mod.modResults;
    for (const name of ['REQUEST_INSTALL_PACKAGES', 'ACCESS_NETWORK_STATE']) {
      AndroidConfig.Permissions.addPermission(manifest, 'android.permission.' + name);
    }
    const app = AndroidConfig.Manifest.getMainApplicationOrThrow(manifest);
    const provider = 'io.calab.host.CalabUpdateProvider';
    app.provider = (app.provider ?? []).filter((p) => p.$['android:name'] !== provider);
    app.provider.push({
      $: {
        'android:name': provider,
        'android:authorities': '${applicationId}.updates',
        'android:exported': 'false',
        'android:grantUriPermissions': 'true',
      },
      'meta-data': [{ $: { 'android:name': 'android.support.FILE_PROVIDER_PATHS', 'android:resource': '@xml/calab_updates' } }],
    });
    return mod;
  });
  return withMainActivity(config, (mod) => {
    const { language, contents } = mod.modResults;
    const marker = '// Calab self-hosted updates';
    if (contents.includes(marker)) return mod;
    if (language !== 'kt' || !contents.trimEnd().endsWith('}') || /fun on(Resume|Pause)\(/.test(contents)) {
      throw new Error('Review Android lifecycle hooks before adding APK updates');
    }
    mod.modResults.contents = contents.slice(0, contents.lastIndexOf('}')) + `
  ${marker}
  private val updates = io.calab.host.CalabUpdates(this, "${repo}")

  override fun onResume() {
    super.onResume()
    updates.resume()
  }

  override fun onPause() {
    updates.pause()
    super.onPause()
  }
}
`;
    return mod;
  });
};

const assert = require('node:assert/strict');
const { test } = require('node:test');
const { execFileSync } = require('node:child_process');
const path = require('node:path');
const plugin = require('./withAndroidUpdates');
const versionCode = require('../../../infra/ci/android-version');

test('stable codes increase across releases and reject ambiguous or invalid inputs', () => {
  assert.equal(versionCode('4.47.1'), 4047001);
  assert.ok(versionCode('4.999.999') < versionCode('5.0.0'));
  assert.ok(versionCode('4.47.999') < versionCode('4.48.0'));
  for (const bad of ['0.0.0', '04.1.1', '1.0.1000', '1.1000.0', '4.47.1-beta', '2100.0.1']) {
    assert.throws(() => versionCode(bad));
  }
});

test('rejects untrusted repo paths and Kotlin interpolation', () => {
  for (const repo of ['https://example.test/x', '../x', 'org/..', 'a/b/c', 'a/$x', 'a/b"']) {
    assert.throws(() => plugin({}, { repo }));
  }
});

test('opt-in update activity is idempotent and uses a restricted file provider', async () => {
  const config = plugin({ name: 'Calab', slug: 'calab' }, { repo: 'org/repo' });
  const template = path.join(path.dirname(require.resolve('expo/package.json')), 'template.tgz');
  const contents = execFileSync('tar', ['-xOzf', template, 'package/android/app/src/main/java/com/helloworld/MainActivity.kt'], { encoding: 'utf8' });
  const apply = async (name, modResults) => (await config.mods.android[name]({
    ...config, modResults, modRequest: { platform: 'android', modName: name },
  })).modResults;
  const activity = await apply('mainActivity', { language: 'kt', contents });
  assert.match(activity.contents, /CalabUpdates\(this, "org\/repo"\)/);
  assert.equal((await apply('mainActivity', activity)).contents, activity.contents);
  const original = { manifest: { $: {}, application: [{ $: { 'android:name': '.MainApplication' } }] } };
  const manifest = (await apply('manifest', await apply('manifest', original))).manifest;
  const providers = manifest.application[0].provider;
  assert.equal(providers.length, 1);
  assert.equal(providers[0].$['android:exported'], 'false');
  assert.equal(providers[0].$['android:authorities'], '${applicationId}.updates');
  assert.ok(manifest['uses-permission'].some((p) => p.$['android:name'] === 'android.permission.REQUEST_INSTALL_PACKAGES'));
});

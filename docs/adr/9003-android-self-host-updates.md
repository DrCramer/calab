# ADR-9003. Signed Android releases for the self-hosted fork

Accepted 2026-12-21. Extends ADR-0067 and ADR-9002. The owner wants the Android
client in the fork's releases, with automatic updates. Keep the existing web
origin guard, account storage, server policy, media capabilities and licenses.
No changes to protocols, permissions on the server, plans, SQL or other apps.

## Distribution

Use a distinct Android application ID, ru.cramerstation.calab. Build from the
same source and X.Y.Z as desktop. Encode versionCode as X*1000000+Y*1000+Z,
with components Y and Z below 1000 and a positive result up to 2100000000.
The first APK is a backfill for desktop 4.47.1 from the Android integration
commit. Preserve all existing assets and tags. Record the APK source SHA.
CI compiles without signing credentials. Only the isolated release signing job
can access the persistent PKCS12 via the fork's restricted GitHub environment.
PR checks use a disposable key. Keep a private offline-capable backup. Losing
the key makes in-place upgrades impossible. A compromised key requires stopping
distribution and migrating users to a new trusted package.

## Update contract

Only opt-in Android builds declare installer permission and run native checks.
Read latest-android.json from the pinned public GitHub release on startup and
when returning after six hours. Expect package, version, versionCode, size
and sha256. Derive a versioned APK URL from the pinned repository and validated
version. No arbitrary download URLs, credentials or WebView bridge. Reject
downgrades, wrong package, version, size, hash or signer. Android checks the
signature again at installation. Keep one APK in private cache and expose only
that directory read-only to the system installer. Automatically download on
unmetered Wi-Fi, ask first on other networks. Let users defer. The user must
approve the Android installation, including per-source permission when needed.
Errors must leave the existing app usable. Retry on later checks. Publish the
feed after the package. Roll forward with a higher version for corrections.

## Acceptance

Test version bounds, opt-in config, generated native project, mobile typecheck,
lint and tests. Verify APK identity, signature and release metadata. Smoke-test
launch and in-place reinstall on Android. Confirm public downloads and unchanged
Windows/Linux assets. No Play Store upload, FCM provisioning or server upgrade.

## Release operations

Run the standard fork desktop workflow on the stable tag. Its Android job signs
and tests the universal APK before draft creation. For the first backfill only,
dispatch android-selfhost-build.yml on the reviewed integration commit. Verify
the SHA in latest-android.json and SHA256SUMS-android.txt. Add the APK and sums
to v4.47.1 first, then latest-android.json. Do not replace previous assets.
The public signing fingerprint in the site's .well-known/assetlinks.json
associates the web host with the fork's Android application for verified links.

# Yomifold release foundation

Upstream baseline: Mihon 0.21.3, commit 6770b880c8097c897ed051b7155287a0562bd3f0. The Android application ID is app.yomifold; internal Kotlin namespaces are deliberately unchanged. Main is the production branch. upstream/mihon is a clean mirror. Create feature/* branches and sync/mihon-* integration PRs, never merge upstream directly into main.

## Signing (owner action)

Use a local JDK keytool to create a permanent independent signing keystore. Never share the passwords in chat or commit the keystore.

```powershell
keytool -genkeypair -v -keystore yomifold-release.jks -alias yomifold -keyalg RSA -keysize 4096 -validity 10000
[Convert]::ToBase64String([IO.File]::ReadAllBytes((Resolve-Path .\yomifold-release.jks))) | Set-Clipboard
```

In GitHub Settings > Secrets and variables > Actions, create repository secrets SIGNING_KEY (paste the base64), KEY_STORE_PASSWORD, ALIAS (yomifold), KEY_PASSWORD. Keep an encrypted offline backup of the keystore and credentials. Clear the clipboard after saving. Enable GitHub Actions if disabled on the fork. Review the workflow and approve the first build. No signing credentials are needed for PR CI.

## Releases

The first planned tag is v0.1.0-beta.1 with Android versionCode 1. Increase versionCode monotonically for every published APK version. Set versionName to match the tag exactly. Tag only a reviewed main commit. The release workflow tests, signs, produces universal and ABI APKs and checksums, and creates a draft. Review assets and signing certificate, then manually publish the draft. Beta builds can update to later beta/rc/stable versions; stable builds ignore prereleases. Debug, FOSS and nightly variants are not distributed or updated in this initial release. No automatic publishing or server integration is included.

## Required verification before public beta

- Verify Gradle build, Spotless and SQLDelight migrations; inspect the final APK package ID, manifest and resources.
- Install alongside Mihon on a real device. Test separate storage folders, library, reader, local archives, extension install/discovery, backup restore and tracker authentication. Upstream tracker OAuth schemes/client registrations and extension compatibility need a dedicated audit before any claim of parity; retain legacy links for now, and avoid authenticating both apps simultaneously until verified.
- Verify no upstream telemetry or website deployment runs. Check all visible help, donation, support and tracker links for accurate upstream attribution; localizations and store artwork need final review.
- Publish a signed test update with a higher versionCode, test beta/stable selection, architecture matching, certificate and data preservation, and confirm Mihon APKs are not offered. An Android release cannot be upgraded with a different signing key.
- Server branding will be a separate PR using branding/yomifold.svg.

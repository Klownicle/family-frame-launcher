# Build, signing and release maintenance

The source is plain Java/XML; no Gradle project or network dependency is required. On Windows
install PowerShell 7, JDK 21, Android SDK platform 33 and build-tools 36.0.0. Add the JDK bin to
PATH or pass `-JavaBin`. Run from the repository root:

```powershell
pwsh -File .\scripts\Build-Launcher.ps1 -SdkRoot 'C:\DevTools\android-sdk' -JavaBin '<JDK-bin>'
```

The script compiles/runs FirewallPolicyTest and LaunchReturnStateTest, compiles resources/Java,
converts to API27 DEX, aligns, signs and verifies the APK, rejects declared permissions, and
writes a source/hash build receipt under ignored `build/`. The script's historical output filename
`Frame-Launcher-test.apk` can be renamed for release without changing its bytes.

## Legacy pilot signer

The pilot build script retains its original **local test signing** convention:
`local/launcher-test-signing/test-only.jks`, alias `frame-launcher-test`, password `android`.
This password is a public convention, not an embedded private key. The actual keystore is never
published. Back up the original pilot keystore privately and place that same keystore at the
ignored path when building an update for an already installed pilot. If missing, the script
creates a new key, which cannot update the existing signed installation. Stop before building
if your goal is an update and the original key is unavailable. A new production signing policy
requires an explicit migration; this release does not pretend the pilot signer is production-grade.

Changing package ID or signing key creates a different/incompatible install identity. Increment
manifest versionCode and versionName for future releases. Verify `apksigner verify --print-certs`,
source receipt, alignment and no-permission manifest, then install/reboot a test unit before tagging.
Publish only the verified latest APK, SHA256SUMS and sanitized source provenance. Do not attach
keystores, password files, diagnostics or firmware. See release-manifest.json for this snapshot.

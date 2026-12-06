# Install and use the chooser

First follow the setup repository's offline backup and update-protection steps. Install Family
Frame before choosing this launcher as Home. Keep Frameo installed and enabled.

```powershell
$adb = 'C:\DevTools\android-sdk\platform-tools\adb.exe'
& $adb -s '<FRAME_SERIAL>' install -r '.\Frame-Launcher-0.5.0.apk'
& $adb -s '<FRAME_SERIAL>' shell am start -n com.klownicle.framechooser/.MainActivity
pwsh -File .\scripts\Set-Launcher.ps1 -Serial '<FRAME_SERIAL>' -Launcher Chooser -OpenHome
```

Use the preview to test Family Frame and Frameo before changing Home. The guarded script requires
the recognized firmware, Android user 0, installed/enabled components and an exact USB serial.
It verifies the resolved Home and attempts rollback on error. Inspect its private diagnostics.

Restore stock Home with working Android and authorized USB:

```powershell
pwsh -File .\scripts\Set-Launcher.ps1 -Serial '<FRAME_SERIAL>' -Launcher Frameo -OpenHome
```

The Family Frame destination is `com.klownicle.familyframe/.MainActivity`; stock Frameo is
`net.frameo.frame/.ui.activities.AWaitForDeferredInitCompleted`. Launch failures are visible;
there is no package search that opens arbitrary apps.

## Countdown and return behavior

The ten-second countdown runs only while the chooser is visible and focused. Stay here / Back
pauses it; Restart countdown starts a new ten seconds. Backgrounding pauses the timer. Returning
after Family Frame or an installer flow arms a fresh countdown rather than unexpectedly losing
the fallback. Returning from a deliberate Frameo selection stays manual. Saved state preserves
an explicitly paused choice. Reboot tests confirmed the chooser appears then Family Frame opens.

## Frameo network option

Select Frameo with network **blocked** for normal fallback use. Allow is a separate explicit
administrator action and can enable stock self-updates; it persists across app/reboot until Block.
The guard checks package UID ownership, pinned Rethink state and always-on lockdown. Unsupported
state fails closed. It reads policy and requests Rethink-owned root actions instead of writing
the firewall database. Read the setup guide before altering this integration.

Launcher updates currently use USB ADB and the same signing key. The manager's Family Frame
update protocol does not manage the chooser or Rethink. Neither Home switching nor this app
can restore a frame whose Android firmware will not boot.

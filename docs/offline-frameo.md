# Launcher 0.5.1 / build6 — offline Frameo fallback

The launcher no longer offers Allow/Block Frameo network access. It inspects the pinned firewall and displays the saved blocked rule, with Check again and Network controls for owner diagnostics. Opening Frameo does not alter network permissions; it remains an offline fallback. Family Frame remains the automatic default.

Removed the mutation method and root Allow/Deny broadcasts, not only the visible button. A saved Allow rule is now reported as unverified blocking rather than presented as working internet access. The launcher does not silently modify or repair Rethink settings; the common firewall profile must be provisioned separately.

The no-permissions manifest, package and original pilot signer are retained. Firewall guard tests (41 assertions), launch/return lifecycle tests (16 assertions), APK build, alignment and signer checks passed. On the connected pilot, an in-place USB update accepted the original signer; the actual dark launcher displayed no Allow button and showed the verified blocked state. Home selection, full firewall policy and Family Frame connection configuration were unchanged. Returned to Family Frame after inspection. No firmware, server or main-app update is involved.

Launcher updates use USB ADB; the manager's Family Frame APK approval/catalog does not deploy launcher packages. Other frames keep their existing launcher until separately updated. The legacy0.5.0 Allow control should be left unused on those frames.

package com.klownicle.framechooser;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.SystemClock;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** Pinned private Rethink integration. Every method must run away from the UI thread. */
final class FirewallController {
    private static final String SU = "/system/xbin/su";
    private static final String RECEIVER = "com.celzero.bravedns/.receiver.NotificationActionReceiver";
    private static final int COMMAND_TIMEOUT_MS = 4500;
    private final Context context;

    FirewallController(Context context) { this.context = context.getApplicationContext(); }

    FirewallPolicy.State inspect() {
        try { return inspectChecked(); }
        catch (Exception e) { return failure(e); }
    }

    FirewallPolicy.State setAllowed(boolean allow) {
        try {
            // Recheck all assumptions at the moment of mutation, even if the visible state was verified.
            FirewallPolicy.State before = inspectChecked();
            if (!before.verified()) return before;
            int uid = verifiedFrameoUid();
            if ((before.access == FirewallPolicy.Access.ALLOWED) == allow) return before;
            run(SU, "0", "/system/bin/am", "broadcast", "--user", "0", "-n", RECEIVER,
                    "--es", "NOTIFICATION_VALUE", allow ? "NEW_APP_ALLOW" : "NEW_APP_DENY",
                    "--ei", "NEW_APP_UID", Integer.toString(uid));
            // An am result or toast is not an acknowledgement. Poll the live WAL-aware rule and guards.
            long until = SystemClock.elapsedRealtime() + 15000L;
            for (int attempt = 0; attempt < 5 && SystemClock.elapsedRealtime() < until; attempt++) {
                FirewallPolicy.State after = inspectChecked();
                if (!after.verified()) return after;
                if (after.access == (allow ? FirewallPolicy.Access.ALLOWED : FirewallPolicy.Access.BLOCKED)) return after;
                Thread.sleep(250L);
            }
            return FirewallPolicy.State.unknown("The requested change was not confirmed. Check Frameo's rule in Network controls.");
        } catch (Exception e) { return failure(e); }
    }

    private FirewallPolicy.State inspectChecked() throws Exception {
        verifyPinnedFirewall();
        int uid = verifiedFrameoUid();
        String root = run(SU, "0", "/system/bin/id", "-u");
        if (!"0".equals(root)) throw new GuardFailure("Root access could not be verified. Ask the owner to check Network controls.");
        verifyLockdown();
        String apk = context.getApplicationInfo().sourceDir;
        if (apk == null || !apk.matches("/data/app/[A-Za-z0-9_./+=-]+/base\\.apk")
                || !new File(apk).getCanonicalPath().equals(apk) || !new File(apk).isFile())
            throw new GuardFailure("The launcher installation path could not be verified.");
        String row = run(SU, "0", "/system/bin/env", "CLASSPATH=" + apk,
                "/system/bin/app_process", "/system/bin", RootPolicyQuery.class.getName(), Integer.toString(uid));
        // Refuse a claim if the app, UID association or VPN protection changed during the read.
        verifyPinnedFirewall();
        if (verifiedFrameoUid() != uid) throw new GuardFailure("Frameo's identity changed. Check again before changing its rule.");
        verifyLockdown();
        return FirewallPolicy.parseRow(row, uid);
    }

    @SuppressWarnings("deprecation")
    private void verifyPinnedFirewall() throws Exception {
        PackageManager pm = context.getPackageManager();
        PackageInfo info;
        try { info = pm.getPackageInfo(FirewallPolicy.FIREWALL_PACKAGE, PackageManager.GET_SIGNATURES); }
        catch (PackageManager.NameNotFoundException e) {
            throw new GuardFailure("Rethink is not installed. Frameo's network status is unknown.");
        }
        Signature[] signatures = info.signatures;
        int count = signatures == null ? 0 : signatures.length;
        String digest = count == 1 ? hex(MessageDigest.getInstance("SHA-256").digest(signatures[0].toByteArray())) : "";
        int enabled = pm.getApplicationEnabledSetting(FirewallPolicy.FIREWALL_PACKAGE);
        boolean appEnabled = info.applicationInfo != null && (enabled == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                || (enabled == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && info.applicationInfo.enabled));
        if (!appEnabled || !FirewallPolicy.pinned(info.versionCode, count, digest))
            throw new GuardFailure("This Rethink installation is not the verified version. Ask the owner to check Network controls.");
    }

    private int verifiedFrameoUid() throws Exception {
        PackageManager pm = context.getPackageManager();
        ApplicationInfo info;
        try { info = pm.getApplicationInfo(FirewallPolicy.FRAMEO_PACKAGE, 0); }
        catch (PackageManager.NameNotFoundException e) { throw new GuardFailure("Frameo is not available to verify."); }
        if (!FirewallPolicy.exclusiveFrameoUid(info.uid, pm.getPackagesForUid(info.uid)))
            throw new GuardFailure("Frameo shares its network identity or is outside the owner profile. Automatic control is unavailable.");
        return info.uid;
    }

    private void verifyLockdown() throws Exception {
        String app = run(SU, "0", "/system/bin/settings", "--user", "0", "get", "secure", "always_on_vpn_app");
        String lockdown = run(SU, "0", "/system/bin/settings", "--user", "0", "get", "secure", "always_on_vpn_lockdown");
        if (!FirewallPolicy.lockdown(app, lockdown))
            throw new GuardFailure("Always-on Rethink protection and VPN lockdown must both be enabled. Ask the owner to check Network controls.");
    }

    private static FirewallPolicy.State failure(Exception error) {
        if (error instanceof InterruptedException) Thread.currentThread().interrupt();
        return FirewallPolicy.State.unknown(error instanceof GuardFailure ? error.getMessage()
                : "The firewall check did not finish successfully. Network status is unknown; check Network controls and try again.");
    }

    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder();
        for (byte value : bytes) result.append(String.format(Locale.US, "%02x", value & 255));
        return result.toString();
    }

    private static String run(String... fixedArguments) throws Exception {
        java.lang.Process process = new ProcessBuilder(fixedArguments).redirectErrorStream(true).start();
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        final boolean[] failed = { false };
        Thread reader = new Thread(() -> {
            try (InputStream input = process.getInputStream()) {
                byte[] buffer = new byte[1024];
                int size;
                while ((size = input.read(buffer)) != -1) {
                    if (captured.size() + size > 16384) { failed[0] = true; process.destroyForcibly(); return; }
                    captured.write(buffer, 0, size);
                }
            } catch (Exception e) { failed[0] = true; }
        }, "frame-firewall-output");
        reader.setDaemon(true);
        reader.start();
        try {
            if (!process.waitFor(COMMAND_TIMEOUT_MS, TimeUnit.MILLISECONDS)) throw new Exception("Command timeout");
            reader.join(250L);
            if (reader.isAlive() || failed[0] || process.exitValue() != 0) throw new Exception("Command failed");
            return new String(captured.toByteArray(), StandardCharsets.UTF_8).trim();
        } finally {
            process.destroyForcibly();
            try { process.getInputStream().close(); } catch (Exception ignored) { }
            try { process.getOutputStream().close(); } catch (Exception ignored) { }
            try { process.getErrorStream().close(); } catch (Exception ignored) { }
        }
    }

    private static final class GuardFailure extends Exception {
        GuardFailure(String message) { super(message); }
    }
}

package com.klownicle.framechooser;

/** Pure policy checks shared by the Android integration and host-side tests. */
final class FirewallPolicy {
    static final String FRAMEO_PACKAGE = "net.frameo.frame";
    static final String FIREWALL_PACKAGE = "com.celzero.bravedns";
    static final int FIREWALL_VERSION = 20000070;
    static final String FIREWALL_SIGNER = "1f32d432e81a1dc5c00aafeb0c6636cd7819965d174420e59db9675dff7a88e9";
    static final String ROW_PREFIX = "FRAME_POLICY_V2";

    enum Access { BLOCKED, ALLOWED, UNKNOWN }

    static final class State {
        final Access access;
        final String explanation;
        State(Access access, String explanation) { this.access = access; this.explanation = explanation; }
        boolean verified() { return access != Access.UNKNOWN; }
        static State unknown(String explanation) { return new State(Access.UNKNOWN, explanation); }
    }

    static boolean pinned(int version, int signerCount, String digest) {
        return version == FIREWALL_VERSION && signerCount == 1 && FIREWALL_SIGNER.equals(digest);
    }

    static boolean exclusiveFrameoUid(int uid, String[] packages) {
        // This integration and its fixed database path apply only to Android's owner user.
        return uid >= 10000 && uid < 100000 && packages != null && packages.length == 1
                && FRAMEO_PACKAGE.equals(packages[0]);
    }

    static boolean lockdown(String vpnPackage, String enabled) {
        return FIREWALL_PACKAGE.equals(vpnPackage) && "1".equals(enabled);
    }

    static State parseRow(String output, int expectedUid) {
        String[] fields = output.trim().split("\\|", -1);
        if (fields.length != 9 || !ROW_PREFIX.equals(fields[0]) || !FRAMEO_PACKAGE.equals(fields[2]))
            return State.unknown("The firewall rule could not be read. Open Network controls to check it.");
        try {
            int uid = Integer.parseInt(fields[1]);
            int firewall = Integer.parseInt(fields[3]);
            int connection = Integer.parseInt(fields[4]);
            int temporary = Integer.parseInt(fields[5]);
            long expiry = Long.parseLong(fields[6]);
            long tombstone = Long.parseLong(fields[7]);
            int mode = Integer.parseInt(fields[8]);
            if (mode != 1 && mode != 2)
                return State.unknown("Rethink's firewall mode is not verified. Select DNS + Firewall in Network controls, then check again.");
            if (uid != expectedUid || uid < 10000 || uid >= 100000 || tombstone != 0 || expiry < 0)
                return State.unknown("The active Frameo rule could not be verified. Open Network controls to check it.");
            if (temporary != 0)
                return State.unknown("A temporary allowance is set in Rethink. Clear it in Network controls, then check again.");
            if (firewall != 5 || (connection != 0 && connection != 3))
                return State.unknown("Frameo has an unsupported firewall rule. Ask the owner to restore its blocked rule.");
            return connection == 0
                    ? new State(Access.BLOCKED, "Verified saved rule: Frameo network access is blocked. Frameo remains available to open.")
                    : new State(Access.ALLOWED, "Verified saved rule: Frameo network access is allowed. It may install its own updates. Access stays allowed until you block it again.");
        } catch (NumberFormatException e) {
            return State.unknown("The firewall returned an unreadable rule. Open Network controls to check it.");
        }
    }

    private FirewallPolicy() { }
}

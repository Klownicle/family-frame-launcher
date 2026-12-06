package com.klownicle.framechooser;

/** Run by Build-LauncherTest.ps1 before APK packaging; no device access. */
public final class FirewallPolicyTest {
    private static int checks;
    public static void main(String[] args) {
        require(FirewallPolicy.pinned(20000070, 1, FirewallPolicy.FIREWALL_SIGNER), "Pinned release accepted");
        require(!FirewallPolicy.pinned(20000071, 1, FirewallPolicy.FIREWALL_SIGNER), "Newer private API rejected");
        require(!FirewallPolicy.pinned(20000069, 1, FirewallPolicy.FIREWALL_SIGNER), "Older private API rejected");
        require(!FirewallPolicy.pinned(20000070, 2, FirewallPolicy.FIREWALL_SIGNER), "Additional signer rejected");
        require(!FirewallPolicy.pinned(20000070, 1, "unknown"), "Wrong signer rejected");
        require(FirewallPolicy.exclusiveFrameoUid(10007, new String[]{"net.frameo.frame"}), "Dedicated owner UID accepted");
        require(!FirewallPolicy.exclusiveFrameoUid(1000, new String[]{"net.frameo.frame"}), "System UID rejected");
        require(!FirewallPolicy.exclusiveFrameoUid(110007, new String[]{"net.frameo.frame"}), "Other user UID rejected");
        require(!FirewallPolicy.exclusiveFrameoUid(10007, new String[]{"net.frameo.frame", "another.app"}), "Shared UID rejected");
        require(!FirewallPolicy.exclusiveFrameoUid(10007, new String[]{"another.app"}), "Different package rejected");
        require(!FirewallPolicy.exclusiveFrameoUid(10007, null), "Missing UID mapping rejected");
        require(FirewallPolicy.lockdown("com.celzero.bravedns", "1"), "Expected protection accepted");
        require(!FirewallPolicy.lockdown("com.celzero.bravedns", "0"), "Missing lockdown rejected");
        require(!FirewallPolicy.lockdown("another.vpn", "1"), "Other VPN rejected");
        require(!FirewallPolicy.lockdown("null", "null"), "Unset VPN rejected");
        row("FRAME_POLICY_V2|10007|net.frameo.frame|5|0|0|0|0", FirewallPolicy.Access.BLOCKED);
        row("FRAME_POLICY_V2|10007|net.frameo.frame|5|3|0|0|0", FirewallPolicy.Access.ALLOWED);
        // A disabled temporary allowance can retain a past expiry without overriding the base rule.
        row("FRAME_POLICY_V2|10007|net.frameo.frame|5|0|0|123|0", FirewallPolicy.Access.BLOCKED);
        row("FRAME_POLICY_V2|10007|net.frameo.frame|5|0|1|9999999999999|0", FirewallPolicy.Access.UNKNOWN);
        row("FRAME_POLICY_V2|10007|net.frameo.frame|5|0|1|1|0", FirewallPolicy.Access.UNKNOWN);
        row("FRAME_POLICY_V2|10007|net.frameo.frame|5|3|1|0|0", FirewallPolicy.Access.UNKNOWN);
        row("FRAME_POLICY_V2|10007|net.frameo.frame|5|0|0|0|1", FirewallPolicy.Access.UNKNOWN);
        row("FRAME_POLICY_V2|10008|net.frameo.frame|5|0|0|0|0", FirewallPolicy.Access.UNKNOWN);
        row("FRAME_POLICY_V2|10007|another.app|5|0|0|0|0", FirewallPolicy.Access.UNKNOWN);
        row("FRAME_POLICY_V2|10007|net.frameo.frame|2|0|0|0|0", FirewallPolicy.Access.UNKNOWN);
        row("FRAME_POLICY_V2|10007|net.frameo.frame|5|1|0|0|0", FirewallPolicy.Access.UNKNOWN);
        row("FRAME_POLICY_V2|10007|net.frameo.frame|5|2|0|0|0", FirewallPolicy.Access.UNKNOWN);
        row("FRAME_POLICY_V2|10007|net.frameo.frame|5|0|0|-1|0", FirewallPolicy.Access.UNKNOWN);
        row("FRAME_POLICY_V2|10007|net.frameo.frame|5|0|0|bad|0", FirewallPolicy.Access.UNKNOWN);
        row("FRAME_POLICY_V2|10007|net.frameo.frame|5|0|0|0|0\nFRAME_POLICY_V2|10007|net.frameo.frame|5|0|0|0|0", FirewallPolicy.Access.UNKNOWN);
        row("FRAME_POLICY_ERROR|ROW_COUNT", FirewallPolicy.Access.UNKNOWN);
        row("", FirewallPolicy.Access.UNKNOWN);
        row("FRAME_POLICY_V2|10007|net.frameo.frame|5|0|0|0|0|extra", FirewallPolicy.Access.UNKNOWN);
        mode("1", FirewallPolicy.Access.BLOCKED);
        mode("2", FirewallPolicy.Access.BLOCKED);
        mode("0", FirewallPolicy.Access.UNKNOWN);
        mode("-1", FirewallPolicy.Access.UNKNOWN);
        mode("3", FirewallPolicy.Access.UNKNOWN);
        mode("invalid", FirewallPolicy.Access.UNKNOWN);
        require(FirewallPolicy.parseRow("FRAME_POLICY_V2|10007|net.frameo.frame|5|0|0|0|0", 10007).access
                == FirewallPolicy.Access.UNKNOWN, "Mode proof is mandatory");
        require(FirewallPolicy.parseRow("FRAME_POLICY_V1|10007|net.frameo.frame|5|0|0|0|0|2", 10007).access
                == FirewallPolicy.Access.UNKNOWN, "Old helper protocol rejected");
        System.out.println("Firewall policy guards passed: " + checks + " checks.");
    }
    private static void row(String row, FirewallPolicy.Access expected) {
        // The row cases above use the verified DNS + Firewall mode.
        require(FirewallPolicy.parseRow(row + "|2", 10007).access == expected, "Unexpected policy classification");
    }
    private static void mode(String mode, FirewallPolicy.Access expected) {
        require(FirewallPolicy.parseRow("FRAME_POLICY_V2|10007|net.frameo.frame|5|0|0|0|0|" + mode, 10007).access
                == expected, "Unexpected firewall mode classification");
    }
    private static void require(boolean value, String description) {
        checks++;
        if (!value) throw new AssertionError(description);
    }
}

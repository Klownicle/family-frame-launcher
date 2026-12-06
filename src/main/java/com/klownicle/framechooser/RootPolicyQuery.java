package com.klownicle.framechooser;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Process;
import android.util.Xml;

import java.io.File;
import java.io.FileInputStream;
import org.xmlpull.v1.XmlPullParser;

/** Root app_process entry point. Reads one fixed rule; never writes or opens the database writable. */
public final class RootPolicyQuery {
    private static final String DATABASE = "/data/user/0/com.celzero.bravedns/databases/bravedns.db";
    private static final String PREFERENCES = "/data/user/0/com.celzero.bravedns/shared_prefs/com.celzero.bravedns_preferences.xml";
    private static final String QUERY = "SELECT uid,packageName,firewallStatus,connectionStatus,"
            + "tempAllowEnabled,tempAllowExpiryTime,tombstoneTs FROM AppInfo "
            + "WHERE uid=? AND packageName='net.frameo.frame'";

    public static void main(String[] args) {
        if (Process.myUid() != 0) { fail("ROOT_REQUIRED"); return; }
        if (args == null || args.length != 1 || !args[0].matches("[0-9]{5}")) { fail("BAD_UID"); return; }
        int uid;
        try { uid = Integer.parseInt(args[0]); }
        catch (NumberFormatException e) { fail("BAD_UID"); return; }
        if (uid < 10000 || uid >= 100000) { fail("BAD_UID"); return; }
        // Android SQLite handles the live WAL. Never copy db files or ignore their WAL.
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(DATABASE, null,
                     SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS);
             Cursor row = db.rawQuery(QUERY, new String[] { Integer.toString(uid) })) {
            if (row.getCount() != 1 || !row.moveToFirst()) { fail("ROW_COUNT"); return; }
            for (int column = 0; column < 7; column++) {
                if (row.isNull(column)) { fail("NULL_FIELD"); return; }
                if (row.getType(column) != (column == 1 ? Cursor.FIELD_TYPE_STRING : Cursor.FIELD_TYPE_INTEGER)) {
                    fail("FIELD_TYPE"); return;
                }
            }
            if (row.getInt(0) != uid || !FirewallPolicy.FRAMEO_PACKAGE.equals(row.getString(1))) {
                fail("WRONG_ROW"); return;
            }
            String result = FirewallPolicy.ROW_PREFIX + "|" + row.getInt(0) + "|" + row.getString(1)
                    + "|" + row.getInt(2) + "|" + row.getInt(3) + "|" + row.getInt(4)
                    + "|" + row.getLong(5) + "|" + row.getLong(6) + "|" + readFirewallMode();
            System.out.println(result);
        } catch (Exception e) { fail("READ_FAILED"); }
    }

    private static int readFirewallMode() throws Exception {
        File file = new File(PREFERENCES);
        if (!file.isFile() || file.length() > 1048576L) return -1;
        try (FileInputStream input = new FileInputStream(file)) {
            XmlPullParser parser = Xml.newPullParser();
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false);
            parser.setInput(input, "UTF-8");
            int mode = -1;
            int matches = 0;
            int event;
            while ((event = parser.next()) != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && "brave_mode".equals(parser.getAttributeValue(null, "name"))) {
                    if (++matches != 1 || !"int".equals(parser.getName()) || parser.getDepth() != 2) return -1;
                    String value = parser.getAttributeValue(null, "value");
                    if (value == null || !value.matches("[0-9]+")) return -1;
                    mode = Integer.parseInt(value);
                }
            }
            return matches == 1 ? mode : -1;
        }
    }

    private static void fail(String code) {
        System.out.println("FRAME_POLICY_ERROR|" + code);
        System.exit(2);
    }

    private RootPolicyQuery() { }
}

package com.qinggan.systemservice;

import android.content.ContentProvider;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.UriMatcher;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.net.Uri;

import com.qinggan.canbus.DFVehicleState;
import com.qinggan.canbus.VehicleStateStore;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Qinggan system settings provider — the key/value store the Forced EV agent
 * observes.
 *
 * <p>Contract mirrored from {@code ForcedEvAgent} (see the Forced EV design
 * doc): the agent queries {@code content://qinggan.settings/system} with
 * projection {@code ["value"]}, selection {@code name=?}, and argument
 * {@code "IVI_SOC_MODESET"}, then reads the {@code value} column of the single
 * returned row. Each setting is a ROW; {@code IVI_SOC_MODESET} is the value of
 * the {@code name} column, NOT a column name.
 *
 * <p>The provider fires {@link #notifyChange(Uri, android.database.ContentObserver)}
 * on every {@code insert}/{@code update}/{@code delete} so a registered
 * {@code ContentObserver} sees any energy-mode switch (from the vehiclesetting
 * UI, voice, another app, or a CanBusService callback) — exactly the contract
 * the agent relies on to catch every transition into Electric.
 *
 * <p>The provider is seeded with {@code IVI_SOC_MODESET = 1} at first access
 * (the systemservice default before the user picks a mode). To make the Forced
 * EV {@code 2 -> 5} result observable end-to-end, this provider and
 * {@link com.qinggan.canbus.CanBusManager} share the same in-memory
 * {@link VehicleStateStore}: when the manager commits Forced EV it writes
 * {@code 5} into the store, and the next provider read for
 * {@code IVI_SOC_MODESET} returns {@code 5}.
 *
 * <p>Authority {@code qinggan.settings}, path {@code system}.
 */
public class QingganSettingsProvider extends ContentProvider {

    /** Authority the Forced EV agent queries. */
    public static final String AUTHORITY = "qinggan.settings";

    /** Path segment the Forced EV agent queries ({@code content://qinggan.settings/system}). */
    public static final String PATH_SYSTEM = "system";

    /** Base URI the Forced EV agent observes. */
    public static final Uri SYSTEM_SETTINGS_URI =
            Uri.parse("content://" + AUTHORITY + "/" + PATH_SYSTEM);

    /** The name column (the Forced EV agent's selection is {@code name=?}). */
    public static final String COLUMN_ID = "_id";

    /** The name column (the Forced EV agent's selection is {@code name=?}). */
    public static final String COLUMN_NAME = "name";

    /** The value column (the Forced EV agent's projection is {@code ["value"]}). */
    public static final String COLUMN_VALUE = "value";

    private static final int CODE_SYSTEM_DIR = 1;

    private static final UriMatcher URI_MATCHER = new UriMatcher(UriMatcher.NO_MATCH);

    static {
        URI_MATCHER.addURI(AUTHORITY, PATH_SYSTEM, CODE_SYSTEM_DIR);
    }

    private static final String TABLE_SYSTEM = "system";

    private DbHelper dbHelper;

    /** Shared in-memory store backing both this provider and CanBusManager. */
    private static final ConcurrentHashMap<String, Integer> STORE = new ConcurrentHashMap<>();

    private static final AtomicInteger STORE_ID = new AtomicInteger(0);

    /**
     * Test hook: set the value of a setting by name. Also exercised by the
     * provider's own {@code insert}/{@code update}; exposed statically so a
     * Robolectric test can seed {@code IVI_SOC_MODESET = 2} (Electric) without
     * going through SQL.
     */
    public static void putSetting(String name, int value) {
        STORE.put(name, value);
    }

    /** Test hook: read the current value of a setting by name (0 if unset). */
    public static int getSetting(String name) {
        Integer v = STORE.get(name);
        return v == null ? 0 : v;
    }

    /** Test hook: clear all in-memory settings. */
    public static void clearSettings() {
        STORE.clear();
        STORE_ID.set(0);
    }

    /**
     * Returns the shared in-memory store as a {@link VehicleStateStore} keyed by
     * the numeric state id. Attached to {@link com.qinggan.canbus.CanBusManager}
     * so manager writes are observable through subsequent provider reads.
     */
    public static VehicleStateStore asVehicleStateStore() {
        return new VehicleStateStore() {
            @Override
            public int get(int stateId) {
                // The store is keyed by the SETTING NAME, but the manager only
                // ever reads/writes IVI_SOC_MODESET (the lone energy-mode slot),
                // so we map the numeric state id back to that name here.
                return getSetting(nameForStateId(stateId));
            }

            @Override
            public void put(int stateId, int value) {
                putSetting(nameForStateId(stateId), value);
            }
        };
    }

    /**
     * Map a numeric CAN state id to its setting name. The Forced EV contract
     * only ever uses {@link DFVehicleState#IVI_SOC_MODESET} on the
     * {@code setVehicleState} path, so this is a 1:1 mapping for that slot.
     */
    private static String nameForStateId(int stateId) {
        if (stateId == DFVehicleState.IVI_SOC_MODESET.getValue()) {
            return ForcedEvKeys.IVI_SOC_MODESET;
        }
        if (stateId == DFVehicleState.FORCE_EV_MODE_SET.getValue()) {
            return ForcedEvKeys.FORCE_EV_MODE_SET;
        }
        return "STATE_" + stateId;
    }

    /** Keys the Forced EV agent queries by name. */
    public static final class ForcedEvKeys {
        /** The IVI_SOC_MODESET setting name the Forced EV agent selects on. */
        public static final String IVI_SOC_MODESET = "IVI_SOC_MODESET";
        public static final String FORCE_EV_MODE_SET = "FORCE_EV_MODE_SET";

        private ForcedEvKeys() {
        }
    }

    @Override
    public boolean onCreate() {
        dbHelper = new DbHelper();
        // Seed the systemservice default once. The provider is created lazily;
        // seeding here means a cold read before any user action returns 1
        // (non-Electric), matching the real default before a mode is picked.
        if (!STORE.containsKey(ForcedEvKeys.IVI_SOC_MODESET)) {
            putSetting(ForcedEvKeys.IVI_SOC_MODESET, 1);
        }
        // Wire the shared store so CanBusManager writes land here too.
        com.qinggan.canbus.CanBusManager.setVehicleStateStore(asVehicleStateStore());
        return true;
    }

    @Override
    public Cursor query(
            Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        if (URI_MATCHER.match(uri) != CODE_SYSTEM_DIR) {
            throw new IllegalArgumentException("Unsupported query URI: " + uri);
        }
        // The Forced EV agent projects ["value"] and selects name=?.
        String[] cols = projection != null ? projection : new String[]{COLUMN_ID, COLUMN_NAME, COLUMN_VALUE};
        MatrixCursor cursor = new MatrixCursor(cols);
        if (selection != null && selection.contains("name=?") && selectionArgs != null && selectionArgs.length > 0) {
            String name = selectionArgs[0];
            if (STORE.containsKey(name)) {
                appendRow(cursor, cols, name, STORE.get(name));
            }
        } else {
            // No selection: return every row (used by ad-hoc fixture inspection).
            STORE.forEach((name, value) -> appendRow(cursor, cols, name, value));
        }
        return cursor;
    }

    private void appendRow(MatrixCursor cursor, String[] cols, String name, int value) {
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            switch (cols[i]) {
                case COLUMN_ID:
                    row[i] = STORE_ID.incrementAndGet();
                    break;
                case COLUMN_NAME:
                    row[i] = name;
                    break;
                case COLUMN_VALUE:
                    row[i] = value;
                    break;
                default:
                    row[i] = null;
                    break;
            }
        }
        cursor.addRow(row);
    }

    @Override
    public String getType(Uri uri) {
        if (URI_MATCHER.match(uri) == CODE_SYSTEM_DIR) {
            return "vnd.android.cursor.dir/vnd.qinggan.system";
        }
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        if (URI_MATCHER.match(uri) != CODE_SYSTEM_DIR) {
            throw new IllegalArgumentException("Unsupported insert URI: " + uri);
        }
        String name = values.getAsString(COLUMN_NAME);
        Integer value = values.getAsInteger(COLUMN_VALUE);
        if (name == null || value == null) {
            throw new IllegalArgumentException("insert requires name + value");
        }
        putSetting(name, value);
        if (dbHelper != null) {
            SQLiteDatabase db = dbHelper.getWritableDatabase();
            db.replace(TABLE_SYSTEM, null, values);
        }
        getContext().getContentResolver().notifyChange(uri, null);
        return ContentUris.withAppendedId(uri, STORE_ID.incrementAndGet());
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        if (URI_MATCHER.match(uri) != CODE_SYSTEM_DIR) {
            throw new IllegalArgumentException("Unsupported update URI: " + uri);
        }
        int changed = 0;
        if (selection != null && selection.contains("name=?") && selectionArgs != null && selectionArgs.length > 0) {
            String name = selectionArgs[0];
            if (STORE.containsKey(name)) {
                Integer value = values.getAsInteger(COLUMN_VALUE);
                if (value != null) {
                    putSetting(name, value);
                    changed = 1;
                }
            }
        }
        if (changed > 0) {
            getContext().getContentResolver().notifyChange(uri, null);
        }
        return changed;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        if (URI_MATCHER.match(uri) != CODE_SYSTEM_DIR) {
            throw new IllegalArgumentException("Unsupported delete URI: " + uri);
        }
        int changed = 0;
        if (selection != null && selection.contains("name=?") && selectionArgs != null && selectionArgs.length > 0) {
            String name = selectionArgs[0];
            if (STORE.remove(name) != null) {
                changed = 1;
            }
        }
        if (changed > 0) {
            getContext().getContentResolver().notifyChange(uri, null);
        }
        return changed;
    }

    /** Trivial SQLite open helper; the in-memory STORE is the source of truth. */
    private static final class DbHelper extends SQLiteOpenHelper {
        DbHelper() {
            super(null, null, null, 1);
        }

        @Override
        public void onCreate(SQLiteDatabase db) {
            db.execSQL(
                    "CREATE TABLE IF NOT EXISTS "
                            + TABLE_SYSTEM
                            + " (_id INTEGER PRIMARY KEY, name TEXT UNIQUE, value INTEGER)");
        }

        @Override
        public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
            db.execSQL("DROP TABLE IF EXISTS " + TABLE_SYSTEM);
            onCreate(db);
        }
    }
}

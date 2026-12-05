import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import org.json.JSONArray;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/** Run under the app UID with app_process; updates one column without replacing the DB. */
public final class MemoryProfileUpdate {
    public static void main(String[] args) throws Exception {
        if (args.length != 2) throw new IllegalArgumentException("Expected database and report paths");
        JSONObject report = new JSONObject(new String(Files.readAllBytes(Paths.get(args[1])), StandardCharsets.UTF_8));
        JSONArray entries = report.getJSONArray("classifications");
        SQLiteDatabase db = SQLiteDatabase.openDatabase(args[0], null,
            SQLiteDatabase.OPEN_READWRITE | SQLiteDatabase.NO_LOCALIZED_COLLATORS);
        int changed = 0;
        try {
            db.beginTransaction();
            try {
                try (Cursor c = db.rawQuery("SELECT COUNT(*) FROM atomic_claims", null)) {
                    c.moveToFirst();
                    if (c.getInt(0) != report.getJSONObject("summary").getInt("total"))
                        throw new IllegalStateException("Memory count changed since backup");
                }
                for (int i = 0; i < entries.length(); i++) {
                    JSONObject entry = entries.getJSONObject(i);
                    String value = entry.getString("after");
                    if (!(value.equals("current") || value.equals("preference") || value.equals("none")))
                        throw new IllegalArgumentException("Invalid profile type");
                    String[] expected = {entry.getString("id"), entry.getString("expression"),
                        entry.getString("reason"), entry.getString("before")};
                    String where = "id=? AND expression=? AND reason=? AND profile_type=?";
                    try (Cursor c = db.rawQuery("SELECT id FROM atomic_claims WHERE " + where, expected)) {
                        if (c.getCount() != 1) throw new IllegalStateException("Memory changed since backup");
                    }
                    if (value.equals(entry.getString("before"))) continue;
                    ContentValues update = new ContentValues();
                    update.put("profile_type", value);
                    if (db.update("atomic_claims", update, where, expected) != 1)
                        throw new IllegalStateException("Update failed");
                    changed++;
                }
                db.setTransactionSuccessful();
            } finally { db.endTransaction(); }
            System.out.println("profile_type_updated=" + changed);
        } finally { db.close(); }
    }
}

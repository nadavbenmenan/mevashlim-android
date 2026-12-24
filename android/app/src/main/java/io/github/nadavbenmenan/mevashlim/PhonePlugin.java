package io.github.nadavbenmenan.mevashlim;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import androidx.core.content.FileProvider;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * האפליקציה העצמאית: הנתונים נשמרים בקבצים בטלפון (files/data),
 * והגיבוי ב-files/backup (נכנס לגיבוי האוטומטי של גוגל) ובתיקיית ההורדות (20 האחרונים).
 */
@CapacitorPlugin(name = "Phone")
public class PhonePlugin extends Plugin {

    File dir(String sub) { File d = new File(getContext().getFilesDir(), sub); d.mkdirs(); return d; }

    static String readAll(File f) throws Exception {
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] b = new byte[(int) f.length()]; int n = 0;
            while (n < b.length) { int r = in.read(b, n, b.length - n); if (r < 0) break; n += r; }
            return new String(b, 0, n, StandardCharsets.UTF_8);
        }
    }

    static void writeAtomic(File f, byte[] data) throws Exception {
        File tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) { out.write(data); out.getFD().sync(); }
        if (!tmp.renameTo(f)) { f.delete(); if (!tmp.renameTo(f)) throw new Exception("שמירה נכשלה"); }
    }

    File docFile(String path) throws Exception {
        if (path == null || path.contains("..")) throw new Exception("נתיב לא תקין");
        File f = new File(dir("docs"), path);
        f.getParentFile().mkdirs();
        return f;
    }

    /** פתיחת קישור בדפדפן של הטלפון (ולא בתוך האפליקציה). קישור ההתקנה הוא באותה כתובת כמו האפליקציה, ובלי זה הוא נפתח בפנים ולא יורד. */
    @PluginMethod
    public void openUrl(PluginCall call) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(call.getString("url", ""))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(i);
            call.resolve();
        } catch (Exception e) { call.reject(e.getMessage()); }
    }

    /** עדכון מתוך האפליקציה: מוריד את קובץ ההתקנה ל-cache/update ופותח את מסך ההתקנה של אנדרואיד (אותה חתימה, הנתונים נשמרים).
     *  בפעם הראשונה אנדרואיד מבקש לאשר "התקנת אפליקציות לא מוכרות": פותחים את המסך הזה ומחזירים needPermission. */
    @PluginMethod
    public void installApk(PluginCall call) {
        Context c = getContext();
        String url = call.getString("url", "");
        if (!url.startsWith("https://nadavbenmenan.github.io/")) { call.reject("bad url"); return; }
        if (!c.getPackageManager().canRequestPackageInstalls()) {
            try {
                c.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + c.getPackageName())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception e) { /* אין מסך כזה: ננסה בכל זאת */ }
            JSObject r = new JSObject(); r.put("needPermission", true); call.resolve(r); return;
        }
        new Thread(() -> {
            try {
                File d = new File(c.getCacheDir(), "update"); d.mkdirs();
                File f = new File(d, "update.apk"), tmp = new File(d, "update.part");
                HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
                h.setConnectTimeout(20000); h.setReadTimeout(60000); h.setUseCaches(false);
                if (h.getResponseCode() != 200) throw new Exception("HTTP " + h.getResponseCode());
                try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(tmp)) {
                    byte[] b = new byte[65536]; int n; while ((n = in.read(b)) > 0) out.write(b, 0, n);
                } finally { h.disconnect(); }
                if (tmp.length() < 1000000) throw new Exception("short file");
                f.delete(); if (!tmp.renameTo(f)) throw new Exception("rename");
                Uri u = FileProvider.getUriForFile(c, c.getPackageName() + ".fileprovider", f);
                c.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK));
                call.resolve();
            } catch (Exception e) { call.reject(e.getMessage()); }
        }).start();
    }

    @PluginMethod
    public void read(PluginCall call) {
        try {
            File f = new File(dir("data"), call.getString("name", "mirror") + ".json");
            JSObject r = new JSObject(); r.put("text", f.exists() ? readAll(f) : null); call.resolve(r);
        } catch (Exception e) { call.reject(e.getMessage()); }
    }

    @PluginMethod
    public void write(PluginCall call) {
        try {
            writeAtomic(new File(dir("data"), call.getString("name", "mirror") + ".json"), call.getString("text", "").getBytes(StandardCharsets.UTF_8));
            call.resolve();
        } catch (Exception e) { call.reject(e.getMessage()); }
    }

    @PluginMethod
    public void writeFile(PluginCall call) {
        try { writeAtomic(docFile(call.getString("path")), Base64.decode(call.getString("b64", ""), Base64.DEFAULT)); call.resolve(); }
        catch (Exception e) { call.reject(e.getMessage()); }
    }

    @PluginMethod
    public void readFile(PluginCall call) {
        try {
            File f = docFile(call.getString("path"));
            JSObject r = new JSObject();
            if (f.exists()) {
                byte[] b = new byte[(int) f.length()];
                try (FileInputStream in = new FileInputStream(f)) { int n = 0; while (n < b.length) { int x = in.read(b, n, b.length - n); if (x < 0) break; n += x; } }
                r.put("b64", Base64.encodeToString(b, Base64.NO_WRAP));
            } else r.put("b64", null);
            call.resolve(r);
        } catch (Exception e) { call.reject(e.getMessage()); }
    }

    @PluginMethod
    public void deleteFile(PluginCall call) {
        try { docFile(call.getString("path")).delete(); call.resolve(); } catch (Exception e) { call.reject(e.getMessage()); }
    }

    /** פתיחת קובץ שמור באפליקציה המתאימה בטלפון: עותק זמני ב-cache/open עם השם המקורי. */
    @PluginMethod
    public void openFile(PluginCall call) {
        try {
            File src = docFile(call.getString("path"));
            if (!src.exists()) throw new Exception("הקובץ לא נמצא בטלפון");
            String name = call.getString("name", src.getName()).replaceAll("[\\\\/:*?\"<>|]", "_");
            File d = new File(getContext().getCacheDir(), "open"); d.mkdirs();
            File[] old = d.listFiles(); if (old != null) for (File x : old) x.delete();
            File out = new File(d, name);
            try (FileInputStream in = new FileInputStream(src); OutputStream o = new FileOutputStream(out)) {
                byte[] b = new byte[65536]; int n; while ((n = in.read(b)) > 0) o.write(b, 0, n);
            }
            Context c = getContext();
            Uri u = FileProvider.getUriForFile(c, c.getPackageName() + ".fileprovider", out);
            Intent v = new Intent(Intent.ACTION_VIEW).setDataAndType(u, call.getString("mime", "application/octet-stream"))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(Intent.createChooser(v, name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            call.resolve();
        } catch (Exception e) { call.reject(e.getMessage()); }
    }

    /** שליחת קובץ שמור בוואטסאפ, במייל וכו': עותק זמני ב-cache/open עם השם המקורי. */
    @PluginMethod
    public void shareFile(PluginCall call) {
        try {
            File src = docFile(call.getString("path"));
            if (!src.exists()) throw new Exception("הקובץ לא נמצא בטלפון");
            String name = call.getString("name", src.getName()).replaceAll("[\\\\/:*?\"<>|]", "_");
            File d = new File(getContext().getCacheDir(), "open"); d.mkdirs();
            File out = new File(d, name);
            try (FileInputStream in = new FileInputStream(src); OutputStream o = new FileOutputStream(out)) {
                byte[] b = new byte[65536]; int n; while ((n = in.read(b)) > 0) o.write(b, 0, n);
            }
            Context c = getContext();
            Uri u = FileProvider.getUriForFile(c, c.getPackageName() + ".fileprovider", out);
            Intent snd = new Intent(Intent.ACTION_SEND).setType(call.getString("mime", "application/pdf")).putExtra(Intent.EXTRA_STREAM, u)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            c.startActivity(Intent.createChooser(snd, name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION));
            call.resolve();
        } catch (Exception e) { call.reject(e.getMessage()); }
    }

    /** גיבוי: files/backup/latest.json (נכנס לגיבוי של גוגל), ועותק בהורדות. */
    @PluginMethod
    public void backup(PluginCall call) {
        try {
            byte[] data = call.getString("text", "").getBytes(StandardCharsets.UTF_8);
            writeAtomic(new File(dir("backup"), "latest.json"), data);
            String where = "בטלפון";
            String name = call.getString("file");
            if (name != null && Build.VERSION.SDK_INT >= 29) {
                ContentResolver cr = getContext().getContentResolver();
                String rel = Environment.DIRECTORY_DOWNLOADS + "/" + getContext().getString(R.string.app_name) + "/";
                Uri coll = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
                // אותו שם כבר קיים (גיבוי שני באותו יום): מחליפים
                try (Cursor c = cr.query(coll, new String[]{MediaStore.MediaColumns._ID},
                        MediaStore.MediaColumns.DISPLAY_NAME + "=? AND " + MediaStore.MediaColumns.RELATIVE_PATH + "=?", new String[]{name, rel}, null)) {
                    if (c != null) while (c.moveToNext()) cr.delete(ContentUris.withAppendedId(coll, c.getLong(0)), null, null);
                } catch (Exception ignored) { }
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                v.put(MediaStore.MediaColumns.MIME_TYPE, "application/json");
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, rel);
                Uri u = cr.insert(coll, v);
                if (u != null) { try (OutputStream out = cr.openOutputStream(u)) { out.write(data); } where = "בטלפון ובהורדות"; }
                // שומרים רק את 20 הגיבויים האחרונים (השם מתחיל בתאריך, ולכן המיון לפי השם)
                try (Cursor c = cr.query(coll, new String[]{MediaStore.MediaColumns._ID}, MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ? AND " + MediaStore.MediaColumns.RELATIVE_PATH + "=?",
                        new String[]{"גיבוי-20%", rel}, MediaStore.MediaColumns.DISPLAY_NAME + " DESC")) {
                    int n = 0; if (c != null) while (c.moveToNext()) if (++n > 20) cr.delete(ContentUris.withAppendedId(coll, c.getLong(0)), null, null);
                } catch (Exception ignored) { }
            }
            JSObject r = new JSObject(); r.put("where", where); call.resolve(r);
        } catch (Exception e) { call.reject(e.getMessage()); }
    }


    /** ייצוא נתונים (אקסל): נשמר בהורדות, ונפתח "שיתוף" (דרייב, מייל, וואטסאפ, פתיחה באקסל). */
    @PluginMethod
    public void exportFile(PluginCall call) {
        try {
            String name = call.getString("name", "ייצוא.xlsx"), mime = call.getString("mime", "application/octet-stream");
            byte[] data = Base64.decode(call.getString("b64", ""), Base64.DEFAULT);
            File out = new File(dir("export"), name);
            writeAtomic(out, data);
            boolean saved = false;
            if (Build.VERSION.SDK_INT >= 29) {
                try {
                    ContentResolver cr = getContext().getContentResolver();
                    String rel = Environment.DIRECTORY_DOWNLOADS + "/" + getContext().getString(R.string.app_name) + "/";
                    Uri coll = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
                    try (Cursor c = cr.query(coll, new String[]{MediaStore.MediaColumns._ID},
                            MediaStore.MediaColumns.DISPLAY_NAME + "=? AND " + MediaStore.MediaColumns.RELATIVE_PATH + "=?", new String[]{name, rel}, null)) {
                        if (c != null) while (c.moveToNext()) cr.delete(ContentUris.withAppendedId(coll, c.getLong(0)), null, null);
                    } catch (Exception ignored) { }
                    ContentValues v = new ContentValues();
                    v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                    v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                    v.put(MediaStore.MediaColumns.RELATIVE_PATH, rel);
                    Uri u = cr.insert(coll, v);
                    if (u != null) { try (OutputStream o = cr.openOutputStream(u)) { o.write(data); } saved = true; }
                } catch (Exception ignored) { }
            }
            Uri u = FileProvider.getUriForFile(getContext(), getContext().getPackageName() + ".fileprovider", out);
            Intent s = new Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, u)
                    .putExtra(Intent.EXTRA_SUBJECT, name).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            getContext().startActivity(Intent.createChooser(s, name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            JSObject r = new JSObject(); r.put("downloads", saved); call.resolve(r);
        } catch (Exception e) { call.reject(e.getMessage()); }
    }

    private android.webkit.WebView printView;
    /** ספר מתכונים ל-PDF: הדף נפתח בהדפסה של הטלפון, ובוחרים "שמירה כ-PDF". */
    @PluginMethod
    public void printHtml(PluginCall call) {
        String html = call.getString("html", ""), name = call.getString("name", "ספר מתכונים");
        getActivity().runOnUiThread(() -> {
            try {
                android.webkit.WebView w = new android.webkit.WebView(getActivity());
                printView = w;
                w.setWebViewClient(new android.webkit.WebViewClient() {
                    boolean done = false;
                    @Override public void onPageFinished(android.webkit.WebView v, String url) {
                        if (done) return; done = true;
                        android.print.PrintManager pm = (android.print.PrintManager) getActivity().getSystemService(Context.PRINT_SERVICE);
                        pm.print(name, v.createPrintDocumentAdapter(name), new android.print.PrintAttributes.Builder().setMediaSize(android.print.PrintAttributes.MediaSize.ISO_A4).build());
                        call.resolve();
                    }
                });
                w.loadDataWithBaseURL("https://nadavbenmenan.github.io/mevashlim/", html, "text/html", "utf-8", null);
            } catch (Exception e) { call.reject(e.getMessage()); }
        });
    }

    /** שליחת קובץ הגיבוי (לדרייב, למייל, לוואטסאפ). */
    @PluginMethod
    public void shareBackup(PluginCall call) {
        try {
            File f = new File(dir("backup"), "latest.json");
            if (!f.exists()) { call.reject("אין עדיין גיבוי"); return; }
            File out = new File(dir("backup"), call.getString("file", "גיבוי.json"));
            writeAtomic(out, readAll(f).getBytes(StandardCharsets.UTF_8));
            Uri u = FileProvider.getUriForFile(getContext(), getContext().getPackageName() + ".fileprovider", out);
            Intent s = new Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM, u)
                    .putExtra(Intent.EXTRA_SUBJECT, "גיבוי " + getContext().getString(R.string.app_name)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            Intent ch = Intent.createChooser(s, "שמירת הגיבוי").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(ch);
            call.resolve();
        } catch (Exception e) { call.reject(e.getMessage()); }
    }

    /** מדליקים את המסך ורואים את האפליקציה לפני פתיחת הנעילה. הנעילה עצמה נשארת */
    @PluginMethod
    public void showOnLock(PluginCall call) {
        boolean on = Boolean.TRUE.equals(call.getBoolean("on", false));
        getActivity().runOnUiThread(() -> {
            if (Build.VERSION.SDK_INT >= 27) getActivity().setShowWhenLocked(on);
            else if (on) getActivity().getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
            else getActivity().getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
            call.resolve();
        });
    }
    /** המסך לא נכבה (מצב בישול) */
    @PluginMethod
    public void keepAwake(PluginCall call) {
        boolean on = call.getBoolean("on", false);
        getActivity().runOnUiThread(() -> {
            if (on) getActivity().getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else getActivity().getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        });
        call.resolve();
    }

    /** פרטי האפליקציה (שם: ⋮ ← "התרת הגדרות מוגבלות", באנדרואיד 13 ומעלה) */
    @PluginMethod
    public void appInfoOpen(PluginCall call) {
        try {
            Intent i = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getContext().getPackageName())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(i); call.resolve();
        } catch (Exception e) { call.reject(e.getMessage()); }
    }
}

package io.github.nadavbenmenan.mevashlim;

import android.content.SharedPreferences;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import org.json.JSONArray;

/** מהאפליקציה (JavaScript): Capacitor.Plugins.Alarm.schedule / cancel / takeEvents. */
@CapacitorPlugin(name = "Alarm")
public class AlarmPlugin extends Plugin {
    @PluginMethod
    public void schedule(PluginCall call) {
        String id = call.getString("id");
        // הזמן מגיע מ-JavaScript כמספר שלם גדול (Long). getDouble מחזיר null למספר שלם, ולכן קוראים ישירות
        long at = (long) call.getData().optDouble("at", -1);
        if (id == null || at <= 0) { call.reject("id ו-at חובה"); return; }
        Alarms.setSound(getContext(), call.getString("sound"));
        Alarms.ensureChannel(getContext());
        Alarms.schedule(getContext(), id, at, call.getString("title", "טיימר"), call.getString("body", "הזמן עבר"));
        call.resolve();
    }

    @PluginMethod
    public void cancel(PluginCall call) {
        String id = call.getString("id");
        if (id != null) Alarms.cancel(getContext(), id);
        call.resolve();
    }

    /** מה קרה בזמן שהאפליקציה הייתה סגורה: אילו טיימרים נעצרו, ומאיזה טיימר היא נפתחה. מתרוקן אחרי הקריאה. */
    @PluginMethod
    public void takeEvents(PluginCall call) {
        SharedPreferences p = Alarms.prefs(getContext());
        JSObject r = new JSObject();
        try { r.put("stopped", new JSArray(new JSONArray(p.getString("stopped", "[]")).toString())); }
        catch (Exception e) { r.put("stopped", new JSArray()); }
        r.put("opened", p.getString("opened", null));
        try { r.put("extended", new JSObject(p.getString("extended", "{}"))); } catch (Exception e) { r.put("extended", new JSObject()); }
        r.put("hash", p.getString("openHash", null));
        try { String sh = p.getString("shared", null); r.put("shared", sh == null ? null : new JSObject(sh)); } catch (Exception e) { r.put("shared", null); }
        p.edit().remove("stopped").remove("opened").remove("extended").remove("openHash").remove("shared").apply();
        call.resolve(r);
    }

    /** פותח את מסך ההגדרות של האפליקציה (הרשאות, התראות, מסך מלא). */
    @PluginMethod
    public void openSettings(PluginCall call) {
        android.content.Intent i;
        if ("app".equals(call.getString("what")))
            i = new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + getContext().getPackageName()));
        else if (android.os.Build.VERSION.SDK_INT >= 31 && "exact".equals(call.getString("what")))
            i = new android.content.Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, android.net.Uri.parse("package:" + getContext().getPackageName()));
        else if (android.os.Build.VERSION.SDK_INT >= 34 && "fullscreen".equals(call.getString("what")))
            i = new android.content.Intent(android.provider.Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, android.net.Uri.parse("package:" + getContext().getPackageName()));
        else if (android.os.Build.VERSION.SDK_INT >= 26)
            i = new android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getContext().getPackageName());
        else
            i = new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + getContext().getPackageName()));
        i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
        try { getContext().startActivity(i); call.resolve(); } catch (Exception e) { call.reject(e.getMessage()); }
    }

    /** האם מותר מסך מלא כשהטלפון נעול (באנדרואיד 14 צריך אישור בהגדרות). */
    @PluginMethod
    public void status(PluginCall call) {
        JSObject r = new JSObject();
        boolean fs = true;
        if (android.os.Build.VERSION.SDK_INT >= 34)
            fs = getContext().getSystemService(android.app.NotificationManager.class).canUseFullScreenIntent();
        r.put("fullScreen", fs);
        android.app.NotificationManager nm = getContext().getSystemService(android.app.NotificationManager.class);
        r.put("notifications", nm.areNotificationsEnabled());
        boolean exact = true;
        if (android.os.Build.VERSION.SDK_INT >= 31)
            exact = ((android.app.AlarmManager) getContext().getSystemService(android.content.Context.ALARM_SERVICE)).canScheduleExactAlarms();
        r.put("exact", exact);
        r.put("sdk", android.os.Build.VERSION.SDK_INT);
        r.put("battery", ((android.os.PowerManager) getContext().getSystemService(android.content.Context.POWER_SERVICE)).isIgnoringBatteryOptimizations(getContext().getPackageName()));
        call.resolve(r);
    }

    /** יציאה מהאפליקציה (אחרי אישור בכפתור "הקודם"). */
    @PluginMethod
    public void exit(PluginCall call) {
        call.resolve();
        getActivity().runOnUiThread(() -> getActivity().finish());
    }
}

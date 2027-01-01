package com.rtrg1.ironlog;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Stores the reminder plan pushed from the web app and schedules it with AlarmManager. */
final class Reminders {
    static final String ACTION_REMINDER = "com.rtrg1.ironlog.REMINDER";
    static final String ACTION_REST = "com.rtrg1.ironlog.REST";
    static final String CH_WORKOUT = "workout";
    static final String CH_MEALS = "meals";
    static final String CH_REST = "rest";
    static final String CH_REST_COUNTDOWN = "rest_countdown";
    static final int REST_COUNTDOWN_ID = 1001;
    static final int REST_NOTIFICATION_ID = 1002;

    private static final String PREFS = "ironlog";
    private static final String KEY_CONFIG = "config";
    private static final String KEY_IDS = "scheduled_ids";

    private Reminders() {}

    static void createChannels(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        NotificationChannel workout = new NotificationChannel(CH_WORKOUT, "Workout reminders", NotificationManager.IMPORTANCE_HIGH);
        workout.setDescription("What to train today, with your weights");
        NotificationChannel meals = new NotificationChannel(CH_MEALS, "Meal reminders", NotificationManager.IMPORTANCE_DEFAULT);
        meals.setDescription("What and when to eat");
        NotificationChannel rest = new NotificationChannel(CH_REST, "Rest timer alerts", NotificationManager.IMPORTANCE_HIGH);
        rest.setDescription("Buzzes when it's time for your next set");
        rest.enableVibration(true);
        rest.setVibrationPattern(new long[]{0, 400, 200, 400, 200, 400});
        NotificationChannel countdown = new NotificationChannel(CH_REST_COUNTDOWN, "Rest timer countdown", NotificationManager.IMPORTANCE_LOW);
        countdown.setDescription("Silent countdown while you rest");
        nm.createNotificationChannel(workout);
        nm.createNotificationChannel(meals);
        nm.createNotificationChannel(rest);
        nm.createNotificationChannel(countdown);
    }

    static boolean canNotify(Context c) {
        if (Build.VERSION.SDK_INT >= 33
                && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        return c.getSystemService(NotificationManager.class).areNotificationsEnabled();
    }

    // ----- Scheduled reminders (workout + meals) -----

    static void sync(Context c, String json) {
        prefs(c).edit().putString(KEY_CONFIG, json).apply();
        rescheduleAll(c);
    }

    static JSONObject config(Context c) {
        try {
            return new JSONObject(prefs(c).getString(KEY_CONFIG, "{}"));
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    static JSONObject findReminder(Context c, String id) {
        JSONArray list = config(c).optJSONArray("reminders");
        if (list == null) return null;
        for (int i = 0; i < list.length(); i++) {
            JSONObject r = list.optJSONObject(i);
            if (r != null && id.equals(r.optString("id"))) return r;
        }
        return null;
    }

    static synchronized void rescheduleAll(Context c) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        SharedPreferences p = prefs(c);
        for (String id : p.getStringSet(KEY_IDS, new HashSet<>())) {
            am.cancel(reminderIntent(c, id));
        }
        Set<String> ids = new HashSet<>();
        JSONArray list = config(c).optJSONArray("reminders");
        if (list != null) {
            for (int i = 0; i < list.length(); i++) {
                JSONObject r = list.optJSONObject(i);
                if (r == null) continue;
                if (scheduleNext(c, r)) ids.add(r.optString("id"));
            }
        }
        p.edit().putStringSet(KEY_IDS, ids).apply();
    }

    static boolean scheduleNext(Context c, JSONObject r) {
        long at = nextTrigger(r, System.currentTimeMillis());
        if (at < 0) return false;
        setAlarm(c, at, reminderIntent(c, r.optString("id")));
        return true;
    }

    /** Next time (ms) strictly after {@code now} that matches the reminder's hour/minute and weekdays (0 = Sunday). */
    static long nextTrigger(JSONObject r, long now) {
        JSONArray days = r.optJSONArray("days");
        if (days == null || days.length() == 0) return -1;
        boolean[] onDay = new boolean[7];
        for (int i = 0; i < days.length(); i++) {
            int d = days.optInt(i, -1);
            if (d >= 0 && d < 7) onDay[d] = true;
        }
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(now);
        for (int i = 0; i < 8; i++) {
            cal.set(Calendar.HOUR_OF_DAY, r.optInt("hour"));
            cal.set(Calendar.MINUTE, r.optInt("minute"));
            cal.set(Calendar.SECOND, 0);
            cal.set(Calendar.MILLISECOND, 0);
            if (cal.getTimeInMillis() > now && onDay[cal.get(Calendar.DAY_OF_WEEK) - 1]) {
                return cal.getTimeInMillis();
            }
            cal.add(Calendar.DAY_OF_YEAR, 1);
        }
        return -1;
    }

    static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new java.util.Date());
    }

    private static PendingIntent reminderIntent(Context c, String id) {
        Intent i = new Intent(c, ReminderReceiver.class)
                .setAction(ACTION_REMINDER)
                .setData(Uri.parse("ironlog://reminder/" + Uri.encode(id)))
                .putExtra("id", id);
        return PendingIntent.getBroadcast(c, id.hashCode(), i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    // ----- Rest timer -----

    static void startRest(Context c, int seconds, String title, String body) {
        long endAt = System.currentTimeMillis() + seconds * 1000L;
        setAlarm(c, endAt, restIntent(c, title, body));
        if (!canNotify(c)) return;
        Notification n = new Notification.Builder(c, CH_REST_COUNTDOWN)
                .setSmallIcon(R.drawable.ic_stat_ironlog)
                .setContentTitle("Resting…")
                .setContentText("Next: " + body)
                .setWhen(endAt)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setColor(c.getColor(R.color.steel))
                .setContentIntent(openApp(c))
                .build();
        c.getSystemService(NotificationManager.class).notify(REST_COUNTDOWN_ID, n);
    }

    static void cancelRest(Context c) {
        c.getSystemService(AlarmManager.class).cancel(restIntent(c, "", ""));
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.cancel(REST_COUNTDOWN_ID);
        nm.cancel(REST_NOTIFICATION_ID);
    }

    private static PendingIntent restIntent(Context c, String title, String body) {
        Intent i = new Intent(c, ReminderReceiver.class)
                .setAction(ACTION_REST)
                .putExtra("title", title)
                .putExtra("body", body);
        return PendingIntent.getBroadcast(c, REST_NOTIFICATION_ID, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    // ----- Helpers -----

    private static void setAlarm(Context c, long at, PendingIntent pi) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        }
    }

    static void show(Context c, int id, String channel, String title, String body) {
        if (!canNotify(c)) return;
        String summary = body.replace("\n", " · ");
        Notification n = new Notification.Builder(c, channel)
                .setSmallIcon(R.drawable.ic_stat_ironlog)
                .setContentTitle(title)
                .setContentText(summary)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setColor(c.getColor(R.color.plate_red))
                .setCategory(CH_REST.equals(channel) ? Notification.CATEGORY_ALARM : Notification.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setContentIntent(openApp(c))
                .build();
        c.getSystemService(NotificationManager.class).notify(id, n);
    }

    private static PendingIntent openApp(Context c) {
        Intent i = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}

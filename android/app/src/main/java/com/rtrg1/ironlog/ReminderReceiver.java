package com.rtrg1.ironlog;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import org.json.JSONObject;

public class ReminderReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        String action = intent.getAction();
        if (Reminders.ACTION_REST.equals(action)) {
            c.getSystemService(android.app.NotificationManager.class).cancel(Reminders.REST_COUNTDOWN_ID);
            Reminders.show(c, Reminders.REST_NOTIFICATION_ID, Reminders.CH_REST,
                    intent.getStringExtra("title"), intent.getStringExtra("body"));
            return;
        }
        if (!Reminders.ACTION_REMINDER.equals(action)) return;

        String id = intent.getStringExtra("id");
        JSONObject r = id == null ? null : Reminders.findReminder(c, id);
        if (r == null) return;

        String lastSession = Reminders.config(c).optString("lastSessionDate", "");
        boolean alreadyTrained = r.optBoolean("skipIfLoggedToday") && Reminders.today().equals(lastSession);
        if (!alreadyTrained) {
            Reminders.show(c, id.hashCode(), r.optString("channel", Reminders.CH_WORKOUT),
                    r.optString("title"), r.optString("body"));
        }
        Reminders.scheduleNext(c, r);
    }
}

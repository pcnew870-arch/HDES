package com.pcnew870.hadeeth;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Calendar;

final class ReminderScheduler {
    private static final String TAG = "ReminderScheduler";
    private static final String PREFERENCES = "hadeeth_reminders";
    private static final String REMINDERS_KEY = "reminders";

    private ReminderScheduler() { }

    static void replaceReminders(Context context, JSONArray reminders) throws JSONException {
        SharedPreferences preferences =
                context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
        String oldReminders = preferences.getString(REMINDERS_KEY, "[]");
        if (!preferences.edit().putString(REMINDERS_KEY, reminders.toString()).commit()) {
            throw new IllegalStateException("Could not persist the reminder schedule.");
        }
        cancelReminders(context, oldReminders);
        scheduleReminders(context, reminders);
    }

    static void scheduleSavedReminders(Context context) {
        SharedPreferences preferences =
                context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
        String remindersJson = preferences.getString(REMINDERS_KEY, "[]");
        try {
            scheduleReminders(context, new JSONArray(remindersJson));
        } catch (JSONException exception) {
            Log.e(TAG, "Saved reminders are invalid and could not be scheduled.", exception);
        }
    }

    private static void scheduleReminders(Context context, JSONArray reminders) {
        AlarmManager alarmManager =
                (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        for (int i = 0; i < reminders.length(); i++) {
            JSONObject reminder = reminders.optJSONObject(i);
            if (reminder == null) {
                continue;
            }
            String message = reminder.optString("message", "").trim();
            String id = reminder.optString("id", "");
            String time = reminder.optString("time", "");
            if (id.isEmpty() || message.isEmpty() || !time.matches("\\d{2}:\\d{2}")) {
                continue;
            }

            PendingIntent pendingIntent = createPendingIntent(
                    context, id, time, message, PendingIntent.FLAG_UPDATE_CURRENT);
            long triggerAtMillis = nextTriggerTime(time);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    && !alarmManager.canScheduleExactAlarms()) {
                alarmManager.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent);
                continue;
            }
            try {
                alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent);
            } catch (SecurityException exception) {
                Log.e(TAG, "Exact reminder alarm was denied; scheduling an inexact alarm.",
                        exception);
                alarmManager.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent);
            }
        }
    }

    private static void cancelReminders(Context context, String remindersJson) {
        try {
            JSONArray reminders = new JSONArray(remindersJson);
            AlarmManager alarmManager =
                    (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
            for (int i = 0; i < reminders.length(); i++) {
                JSONObject reminder = reminders.optJSONObject(i);
                if (reminder == null) {
                    continue;
                }
                String id = reminder.optString("id", "");
                if (!id.isEmpty()) {
                    PendingIntent pendingIntent = createPendingIntent(
                            context, id, "", "", PendingIntent.FLAG_NO_CREATE);
                    if (pendingIntent != null) {
                        alarmManager.cancel(pendingIntent);
                        pendingIntent.cancel();
                    }
                }
            }
        } catch (JSONException exception) {
            Log.e(TAG, "Could not cancel the previous reminder schedule.", exception);
        }
    }

    private static PendingIntent createPendingIntent(
            Context context, String id, String time, String message, int flag) {
        Intent intent = new Intent(context, ReminderReceiver.class)
                .setAction("com.pcnew870.hadeeth.REMINDER")
                .setData(Uri.parse("hadeeth-reminder:" + Uri.encode(id)))
                .putExtra("reminder_id", id)
                .putExtra("reminder_time", time)
                .putExtra("reminder_message", message);
        return PendingIntent.getBroadcast(
                context,
                0,
                intent,
                flag | PendingIntent.FLAG_IMMUTABLE);
    }

    private static long nextTriggerTime(String time) {
        int hour = Integer.parseInt(time.substring(0, 2));
        int minute = Integer.parseInt(time.substring(3, 5));
        Calendar trigger = Calendar.getInstance();
        trigger.set(Calendar.HOUR_OF_DAY, hour);
        trigger.set(Calendar.MINUTE, minute);
        trigger.set(Calendar.SECOND, 0);
        trigger.set(Calendar.MILLISECOND, 0);
        if (trigger.getTimeInMillis() <= System.currentTimeMillis()) {
            trigger.add(Calendar.DAY_OF_YEAR, 1);
        }
        return trigger.getTimeInMillis();
    }
}

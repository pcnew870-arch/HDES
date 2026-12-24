package com.pcnew870.hadeeth;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.NotificationManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;
import android.webkit.JavascriptInterface;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.Set;

public final class NativeNotifications {
    public static final int NOTIFICATION_PERMISSION_REQUEST = 4102;
    private static final String TAG = "NativeNotifications";
    private static final String ACHIEVEMENT_CHANNEL_ID = "hadeeth_achievements";

    private final Activity activity;

    NativeNotifications(Activity activity) {
        this.activity = activity;
    }

    @JavascriptInterface
    public String saveReminders(String remindersJson) {
        try {
            JSONArray reminders = new JSONArray(remindersJson);
            JSONArray validatedReminders = validateReminders(reminders);
            ReminderScheduler.replaceReminders(activity, validatedReminders);
            return "saved";
        } catch (JSONException | IllegalArgumentException | IllegalStateException exception) {
            Log.e(TAG, "Could not save invalid reminders from the settings page.", exception);
            return "error";
        }
    }

    @JavascriptInterface
    public String getNotificationStatus() {
        return getNotificationStatus(activity);
    }

    @JavascriptInterface
    public String showAchievementNotification(String message) {
        if (message == null || message.trim().isEmpty()) {
            return "error";
        }
        if (!notificationsEnabled(activity)) {
            return "notification_permission";
        }

        NotificationManager notificationManager =
                (NotificationManager) activity.getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    ACHIEVEMENT_CHANNEL_ID,
                    "إنجازات حديث",
                    NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("إشعارات إكمال الدروس والتمارين والإنجازات");
            notificationManager.createNotificationChannel(channel);
        }

        Intent openApp = new Intent(activity, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentIntent = PendingIntent.getActivity(
                activity,
                0,
                openApp,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(activity, ACHIEVEMENT_CHANNEL_ID)
                : new Notification.Builder(activity);
        Notification notification = builder
                .setSmallIcon(R.mipmap.ic_launcher_full)
                .setContentTitle("إنجاز جديد في تطبيق حديث")
                .setContentText(message)
                .setStyle(new Notification.BigTextStyle().bigText(message))
                .setContentIntent(contentIntent)
                .setAutoCancel(true)
                .build();

        notificationManager.notify(("achievement-" + message).hashCode(), notification);
        return "shown";
    }

    static String getNotificationStatus(Context context) {
        if (!notificationsEnabled(context)) {
            return "notification_permission";
        }
        AlarmManager alarmManager =
                (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && !alarmManager.canScheduleExactAlarms()) {
            return "exact_alarm_permission";
        }
        return "granted";
    }

    @JavascriptInterface
    public void requestNotificationPermissions() {
        activity.runOnUiThread(() -> {
            if (activity.isFinishing() || activity.isDestroyed()) {
                return;
            }
            if (Build.VERSION.SDK_INT >= 33
                    && activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                activity.requestPermissions(
                        new String[]{Manifest.permission.POST_NOTIFICATIONS},
                        NOTIFICATION_PERMISSION_REQUEST);
                return;
            }
            if (!notificationsEnabled(activity)) {
                openNotificationSettings(activity);
                return;
            }
            openExactAlarmSettings(activity);
        });
    }

    static void openExactAlarmSettings(Activity activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            ReminderScheduler.scheduleSavedReminders(activity);
            return;
        }

        AlarmManager alarmManager =
                (AlarmManager) activity.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager.canScheduleExactAlarms()) {
            ReminderScheduler.scheduleSavedReminders(activity);
            return;
        }

        Intent settingsIntent = new Intent(
                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                Uri.parse("package:" + activity.getPackageName()));
        try {
            activity.startActivity(settingsIntent);
        } catch (android.content.ActivityNotFoundException exception) {
            Log.e(TAG, "Could not open exact alarm settings.", exception);
            Toast.makeText(activity, R.string.notification_settings_unavailable,
                    Toast.LENGTH_LONG).show();
        }
    }

    private static boolean notificationsEnabled(Context context) {
        if (Build.VERSION.SDK_INT >= 33
                && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            NotificationManager notificationManager =
                    (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            return notificationManager.areNotificationsEnabled();
        }
        return true;
    }

    private static void openNotificationSettings(Activity activity) {
        Intent settingsIntent;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            settingsIntent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, activity.getPackageName());
        } else {
            settingsIntent = new Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + activity.getPackageName()));
        }
        try {
            activity.startActivity(settingsIntent);
        } catch (android.content.ActivityNotFoundException exception) {
            Log.e(TAG, "Could not open notification settings.", exception);
            Toast.makeText(activity, R.string.notification_settings_unavailable,
                    Toast.LENGTH_LONG).show();
        }
    }

    private JSONArray validateReminders(JSONArray reminders) throws JSONException {
        JSONArray validated = new JSONArray();
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < reminders.length(); i++) {
            JSONObject reminder = reminders.optJSONObject(i);
            if (reminder == null) {
                throw new IllegalArgumentException("A reminder must be an object.");
            }
            String id = reminder.optString("id", "");
            String time = reminder.optString("time", "");
            String message = reminder.optString("message", "");
            if (id.isEmpty() || id.length() > 100 || !ids.add(id)
                    || !time.matches("\\d{2}:\\d{2}")
                    || Integer.parseInt(time.substring(0, 2)) > 23
                    || Integer.parseInt(time.substring(3, 5)) > 59
                    || message.length() > 200) {
                throw new IllegalArgumentException("A reminder contains invalid values.");
            }
            JSONObject validatedReminder = new JSONObject();
            validatedReminder.put("id", id);
            validatedReminder.put("time", time);
            validatedReminder.put("message", message);
            validated.put(validatedReminder);
        }
        return validated;
    }
}

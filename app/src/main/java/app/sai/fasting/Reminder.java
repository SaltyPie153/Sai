package app.sai.fasting;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.service.notification.StatusBarNotification;
import android.text.format.DateUtils;
import java.util.Arrays;

public final class Reminder extends BroadcastReceiver {
    static final String OPEN_TIMER = "app.sai.fasting.OPEN_TIMER";
    static final String MEAL_STARTED = "app.sai.fasting.MEAL_STARTED";
    private static final String START_MEAL = "app.sai.fasting.START_MEAL";
    static final int COMPLETION_ID = 1;
    private static final int TIMER_ID = 2;
    private static final String COMPLETION_CHANNEL = "phase_end_vibration";
    private static final String TIMER_CHANNEL = "phase_timer";
    private static final String DUE = "app.sai.fasting.DUE";
    private static final String ARMED = "armedPhase";
    private static final String DELIVERED = "deliveredPhase";
    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("routine", Context.MODE_PRIVATE); }
    static boolean enabled(Context c) { return prefs(c).getBoolean("remind", true); }
    static boolean exactAvailable(Context c) {
        return Build.VERSION.SDK_INT < 31 || c.getSystemService(AlarmManager.class).canScheduleExactAlarms();
    }
    static void channel(Context c) {
        NotificationManager manager = c.getSystemService(NotificationManager.class);
        if (manager.getNotificationChannel(COMPLETION_CHANNEL) != null
                && manager.getNotificationChannel(TIMER_CHANNEL) != null) return;
        NotificationChannel old = manager.getNotificationChannel("phase_end");
        boolean previouslyBlocked = old != null && old.getImportance() == NotificationManager.IMPORTANCE_NONE;
        NotificationChannel end = new NotificationChannel(COMPLETION_CHANNEL, "목표 도달 진동",
                previouslyBlocked ? NotificationManager.IMPORTANCE_NONE : NotificationManager.IMPORTANCE_DEFAULT);
        end.setSound(null, Notification.AUDIO_ATTRIBUTES_DEFAULT);
        end.setVibrationPattern(new long[]{0, 350, 180, 350});
        end.enableVibration(true);
        NotificationChannel timer = new NotificationChannel(TIMER_CHANNEL, "진행 중인 타이머",
                previouslyBlocked ? NotificationManager.IMPORTANCE_NONE : NotificationManager.IMPORTANCE_LOW);
        timer.setSound(null, Notification.AUDIO_ATTRIBUTES_DEFAULT);
        timer.enableVibration(false);
        timer.setShowBadge(false);
        manager.createNotificationChannels(Arrays.asList(end, timer));
    }
    private static boolean channelOn(NotificationManager manager, String id) {
        NotificationChannel channel = manager.getNotificationChannel(id);
        return channel != null && channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
    }
    static boolean allowed(Context c) {
        NotificationManager manager = c.getSystemService(NotificationManager.class);
        return manager.areNotificationsEnabled()
                && (channelOn(manager, COMPLETION_CHANNEL) || channelOn(manager, TIMER_CHANNEL));
    }
    static void schedule(Context c, Cycle cycle) {
        AlarmManager manager = c.getSystemService(AlarmManager.class);
        NotificationManager notifications = c.getSystemService(NotificationManager.class);
        Intent intent = new Intent(c, Reminder.class).setAction(DUE);
        PendingIntent pending = PendingIntent.getBroadcast(c, 1, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        SharedPreferences settings = prefs(c);
        if (cycle == null || !enabled(c) || !allowed(c)) {
            manager.cancel(pending);
            notifications.cancel(TIMER_ID);
            notifications.cancel(COMPLETION_ID);
            settings.edit().remove(ARMED).apply();
            return;
        }
        String phase = cycle.id + (cycle.fasting() ? "/fast" : "/meal");
        if (phase.equals(settings.getString(DELIVERED, null))) {
            notifications.cancel(TIMER_ID);
            if (cycle.fasting()) addActionToOldNotification(c, notifications, cycle);
            return;
        }
        if (cycle.remaining(System.currentTimeMillis()) == 0) {
            notifications.cancel(TIMER_ID);
            if (phase.equals(settings.getString(ARMED, null))) {
                if (channelOn(notifications, COMPLETION_CHANNEL)) post(c, cycle);
                settings.edit().remove(ARMED).putString(DELIVERED, phase).apply();
            }
            return;
        }
        if (!phase.equals(settings.getString(ARMED, null))) notifications.cancel(COMPLETION_ID);
        if (channelOn(notifications, TIMER_CHANNEL)) {
            notifications.notify(TIMER_ID, countdown(c, cycle));
        } else {
            notifications.cancel(TIMER_ID);
        }
        settings.edit().putString(ARMED, phase).apply();
        if (exactAvailable(c)) {
            try {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cycle.deadline(), pending);
                return;
            } catch (SecurityException revoked) {
                // Exact alarm access can change between the check and the system call.
            }
        }
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cycle.deadline(), pending);
    }
    private static PendingIntent openTimer(Context c) {
        return PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class).setAction(OPEN_TIMER),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
    private static Notification countdown(Context c, Cycle cycle) {
        String endTime = DateUtils.formatDateTime(c, cycle.deadline(),
                DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH);
        // System UI runs the clock from this deadline, even if Android removes our process.
        return new Notification.Builder(c, TIMER_CHANNEL).setSmallIcon(R.drawable.ic_notice)
                .setContentTitle(cycle.fasting() ? "단식 중 · 남은 시간" : "식사 중 · 남은 시간")
                .setContentText((cycle.fasting() ? "단식 목표 " : "식사 종료 ") + endTime)
                .setWhen(cycle.deadline()).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
                .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(openTimer(c)).build();
    }
    private static void post(Context c, Cycle cycle) {
        Notification.Builder note = new Notification.Builder(c, COMPLETION_CHANNEL).setSmallIcon(R.drawable.ic_notice)
                .setContentTitle(cycle.fasting() ? "단식 목표 시간에 도달했어요" : "식사 시간이 끝났어요")
                .setContentText(cycle.fasting() ? "‘식사할게요’를 누르면 지금 시각이 식사 일지에 기록돼요." : "다음 단식을 시작할 때 타이머를 눌러 주세요.")
                .setCategory(Notification.CATEGORY_REMINDER).setWhen(cycle.deadline()).setShowWhen(true)
                .setAutoCancel(true).setOnlyAlertOnce(true).setContentIntent(openTimer(c));
        if (cycle.fasting()) {
            PendingIntent eat = PendingIntent.getBroadcast(c, 0, mealIntent(c, cycle), PendingIntent.FLAG_IMMUTABLE);
            note.addAction(new Notification.Action.Builder((android.graphics.drawable.Icon) null, "식사할게요", eat).build());
        }
        c.getSystemService(NotificationManager.class).notify(COMPLETION_ID, note.build());
    }
    private static Intent mealIntent(Context c, Cycle cycle) {
        Uri identity = new Uri.Builder().scheme("sai").authority("fast")
                .appendPath(Long.toString(cycle.id)).appendPath(Long.toString(cycle.start)).build();
        return new Intent(c, Reminder.class).setAction(START_MEAL).setData(identity);
    }
    private static void addActionToOldNotification(Context c, NotificationManager notifications, Cycle cycle) {
        for (StatusBarNotification entry : notifications.getActiveNotifications()) {
            Notification existing = entry.getNotification();
            if (entry.getId() == COMPLETION_ID && existing.when == cycle.deadline()
                    && (existing.actions == null || existing.actions.length == 0)) {
                post(c, cycle);
                return;
            }
        }
    }
    @Override public void onReceive(Context c, Intent intent) {
        channel(c);
        try (Journal journal = new Journal(c)) {
            if (START_MEAL.equals(intent.getAction())) {
                Cycle fast = journal.latest();
                if (fast == null || !mealIntent(c, fast).getData().equals(intent.getData())) return;
                boolean changed = fast.fasting() && journal.finish(fast, System.currentTimeMillis());
                schedule(c, journal.latest());
                if (changed) c.sendBroadcast(new Intent(MEAL_STARTED).setPackage(c.getPackageName()));
                return;
            }
            schedule(c, journal.latest());
        }
    }
}

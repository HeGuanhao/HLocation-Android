package io.github.heguanhao.hlocation;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

/** Started by a visible activity only. A new process never resumes a mock. */
public final class MockLocationService extends Service {
    private static final String CHANNEL = "simulation";
    private static final int NOTIFICATION = 1;
    private static final String APPLY = "apply", STOP = "stop";
    private static final long PERIOD_MS = 1500L;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private AndroidProviders driver;
    private MockSession session;

    // Activity and service live in the same process, always on the main looper.
    interface Listener { void onChanged(String message); }
    static Listener listener;
    static MockSession.Point current;
    static boolean starting;

    static boolean notificationsEnabled(NotificationManager manager) {
        NotificationChannel channel = manager.getNotificationChannel(CHANNEL);
        return manager.areNotificationsEnabled()
                && (channel == null || channel.getImportance() != NotificationManager.IMPORTANCE_NONE);
    }

    static void apply(Context context, MockSession.Point point) {
        starting = true;
        try {
            context.startForegroundService(new Intent(context, MockLocationService.class)
                    .setAction(APPLY).putExtra("lat", point.lat).putExtra("lon", point.lon));
        } catch (RuntimeException denied) {
            starting = false;
            throw denied;
        }
    }

    static void requestStop(Context context) {
        context.startService(new Intent(context, MockLocationService.class).setAction(STOP));
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        driver = new AndroidProviders(this);
        session = new MockSession(driver);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        handler.removeCallbacks(tick);
        if (intent == null || !APPLY.equals(intent.getAction())) {
            finishSimulation("已停止模拟，请在地图中核实真实位置。");
            return START_NOT_STICKY;
        }
        try {
            MockSession.Point next = new MockSession.Point(
                    intent.getDoubleExtra("lat", Double.NaN), intent.getDoubleExtra("lon", Double.NaN));
            startForeground(NOTIFICATION, notification());
            ensureReady();
            session.apply(next);
            boolean updated = current != null;
            current = next;
            starting = false;
            handler.postDelayed(tick, PERIOD_MS);
            notifyUi(updated ? "已更新模拟坐标" : "模拟已启动，请在地图中核实位置。");
        } catch (RuntimeException failure) {
            finishSimulation("无法启动模拟，请检查开发者选项、系统定位和位置权限。");
        }
        return START_NOT_STICKY;
    }

    private void ensureReady() {
        if (!driver.locationOn() || !driver.allowed() ||
                checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                        != PackageManager.PERMISSION_GRANTED) throw new SecurityException();
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            try {
                ensureReady();
                session.apply(session.active());
                handler.postDelayed(this, PERIOD_MS);
            } catch (RuntimeException failure) {
                finishSimulation("模拟已中断，请检查系统定位和模拟位置设置。");
            }
        }
    };

    private Notification notification() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL, "模拟位置",
                NotificationManager.IMPORTANCE_LOW));
        int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent open = PendingIntent.getActivity(this, 1, new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP), flags);
        PendingIntent stop = PendingIntent.getService(this, 2,
                new Intent(this, MockLocationService.class).setAction(STOP), flags);
        Notification.Builder builder = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_location)
                .setContentTitle("HLocation 正在模拟位置")
                .setContentText("点此返回应用，或展开通知停止模拟。")
                .setColor(getColor(R.color.jade))
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .addAction(new Notification.Action.Builder(null, "停止模拟", stop).build());
        if (Build.VERSION.SDK_INT >= 31) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        return builder.build();
    }

    private void notifyUi(String message) {
        if (listener != null) listener.onChanged(message);
    }

    private void finishSimulation(String message) {
        handler.removeCallbacks(tick);
        current = null;
        starting = false;
        boolean cleared;
        try {
            cleared = session.stop();
        } catch (RuntimeException failure) {
            cleared = false;
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
        notifyUi(cleared ? message : "未能确认恢复。请重新选择 HLocation，再重试清理。");
    }

    @Override public void onTaskRemoved(Intent rootIntent) {
        finishSimulation("已停止模拟，请在地图中核实真实位置。");
    }

    @Override public void onDestroy() {
        handler.removeCallbacks(tick);
        if (session.active() != null) {
            current = null;
            starting = false;
            try { session.stop(); } catch (RuntimeException ignored) { /* Retry on next launch. */ }
            notifyUi("服务已结束，请核实真实位置。");
        }
        super.onDestroy();
    }
}

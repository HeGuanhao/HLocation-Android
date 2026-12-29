package io.github.heguanhao.hlocation;

import android.app.AppOpsManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.location.Criteria;
import android.location.Location;
import android.location.LocationManager;
import android.location.provider.ProviderProperties;
import android.os.Build;
import android.os.Process;
import android.os.SystemClock;
import android.provider.Settings;

final class AndroidProviders implements MockSession.Driver {
    private final Context app;
    private final LocationManager manager;
    private final SharedPreferences journal;

    AndroidProviders(Context context) {
        app = context.getApplicationContext();
        manager = app.getSystemService(LocationManager.class);
        journal = app.getSharedPreferences("provider_cleanup", Context.MODE_PRIVATE);
    }

    public int pending() { return journal.getInt("mask", 0); }

    public void remember(int mask) {
        if (!journal.edit().putInt("mask", mask).commit()) {
            throw new IllegalStateException("无法保存恢复标记");
        }
    }

    @SuppressWarnings("deprecation")
    public boolean allowed() {
        try {
            AppOpsManager ops = app.getSystemService(AppOpsManager.class);
            return ops != null && ops.checkOpNoThrow(AppOpsManager.OPSTR_MOCK_LOCATION,
                    Process.myUid(), app.getPackageName()) == AppOpsManager.MODE_ALLOWED;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    @SuppressWarnings("deprecation")
    boolean locationOn() {
        if (manager == null) return false;
        if (Build.VERSION.SDK_INT >= 28) return manager.isLocationEnabled();
        return Settings.Secure.getInt(app.getContentResolver(), Settings.Secure.LOCATION_MODE,
                Settings.Secure.LOCATION_MODE_OFF) != Settings.Secure.LOCATION_MODE_OFF;
    }

    private static String name(int id) {
        return id == MockSession.GPS ? LocationManager.GPS_PROVIDER : LocationManager.NETWORK_PROVIDER;
    }

    public boolean hasNetwork() {
        return manager.getAllProviders().contains(LocationManager.NETWORK_PROVIDER);
    }

    @SuppressWarnings("deprecation")
    public void add(int id) {
        String provider = name(id);
        boolean gps = id == MockSession.GPS;
        if (Build.VERSION.SDK_INT >= 31) {
            manager.addTestProvider(provider, new ProviderProperties.Builder()
                    .setHasSatelliteRequirement(gps)
                    .setHasNetworkRequirement(!gps)
                    .setAccuracy(gps ? ProviderProperties.ACCURACY_FINE : ProviderProperties.ACCURACY_COARSE)
                    .setPowerUsage(gps ? ProviderProperties.POWER_USAGE_HIGH : ProviderProperties.POWER_USAGE_LOW)
                    .build());
        } else {
            manager.addTestProvider(provider, !gps, gps, false, false, false, false, false,
                    gps ? Criteria.POWER_HIGH : Criteria.POWER_LOW,
                    gps ? Criteria.ACCURACY_FINE : Criteria.ACCURACY_COARSE);
        }
        manager.setTestProviderEnabled(provider, true);
    }

    public void send(int id, double lat, double lon) {
        String provider = name(id);
        Location fix = new Location(provider);
        fix.setLatitude(lat);
        fix.setLongitude(lon);
        fix.setAccuracy(id == MockSession.GPS ? 5f : 30f);
        fix.setTime(System.currentTimeMillis());
        fix.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
        manager.setTestProviderLocation(provider, fix);
    }

    public void remove(int id) {
        try {
            manager.removeTestProvider(name(id));
        } catch (IllegalArgumentException alreadyRemoved) {
            // Some versions report that a test provider no longer exists after reboot.
            if (!allowed()) throw alreadyRemoved;
        }
    }
}

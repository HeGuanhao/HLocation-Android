package io.github.heguanhao.hlocation;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.webkit.WebMessage;
import android.webkit.WebMessagePort;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.Toast;
import android.window.OnBackInvokedDispatcher;

import org.json.JSONException;
import org.json.JSONObject;

public final class MainActivity extends Activity implements MockLocationService.Listener {
    private static final int LOCATION_REQUEST = 11, NOTIFICATION_REQUEST = 12;
    private static final String COORDINATES = "io.github.heguanhao.hlocation.COORDINATES";
    private FrameLayout container;
    private View loading;
    private CoordinateView coordinates;
    private WebView web;
    private WebMessagePort channel;
    private AndroidProviders driver;
    private MockSession.Point requested;
    private boolean visible;
    private boolean permissionDialog;
    private String deferredMessage = "";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        driver = new AndroidProviders(this);
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::back);
        }
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        if (Build.VERSION.SDK_INT == 26) getWindow().setNavigationBarColor(0xff192b2a);
        // Android 15+ enforces edge-to-edge. Keep map controls and the editor clear
        // of cutouts, gesture navigation and the on-screen keyboard.
        container = new FrameLayout(this);
        // Always clear the previous WebView frame when switching native screens.
        container.setBackgroundColor(0xffffffff);
        if (Build.VERSION.SDK_INT >= 30) {
            container.setOnApplyWindowInsetsListener((v, insets) -> {
                android.graphics.Insets edges = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(edges.left, edges.top, edges.right, edges.bottom);
                return WindowInsets.CONSUMED;
            });
        }
        setContentView(container);
        if (COORDINATES.equals(getIntent().getAction())) showCoordinates(false);
        else showMap();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (COORDINATES.equals(intent.getAction()) && coordinates == null) showCoordinates(false);
    }

    void showMap() {
        coordinates = null;
        container.removeAllViews();
        try {
            web = MapView.create(this);
            container.addView(web, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
            // Leave a way to use the phone even if the system renderer stalls
            // or an old WebView cannot execute the local map scripts.
            loading = getLayoutInflater().inflate(R.layout.map_loading, container, false);
            loading.findViewById(R.id.direct).setOnClickListener(v -> showCoordinates(false));
            container.addView(loading);
            web.loadUrl(MapView.HOME);
        } catch (RuntimeException unavailable) {
            showCoordinates(true);
        }
    }

    void mapUnavailable(WebView lost) {
        if (lost == web && !isFinishing() && !isDestroyed()) showCoordinates(true);
    }

    private void showCoordinates(boolean failed) {
        requested = null;
        releaseMap();
        coordinates = new CoordinateView(this, failed);
        container.addView(coordinates);
        publish(deferredMessage);
    }

    private void releaseMap() {
        closeChannel();
        finishLoading();
        if (web != null) {
            WebView old = web;
            web = null;
            if (old.getParent() instanceof ViewGroup) ((ViewGroup) old.getParent()).removeView(old);
            old.destroy();
        }
    }

    private void finishLoading() {
        if (loading != null) {
            container.removeView(loading);
            loading = null;
        }
    }

    void connect(WebView page) {
        if (page != web || !MapView.HOME.equals(page.getUrl())) return;
        closeChannel();
        WebMessagePort[] ports = page.createWebMessageChannel();
        channel = ports[0];
        channel.setWebMessageCallback(new WebMessagePort.WebMessageCallback() {
            @Override public void onMessage(WebMessagePort port, WebMessage message) {
                if (port != channel) return;
                finishLoading();
                if (visible) handle(message.getData());
            }
        });
        page.postWebMessage(new WebMessage("HLocation", new WebMessagePort[]{ports[1]}),
                Uri.parse(MapView.ORIGIN));
        publish(deferredMessage);
    }

    private void closeChannel() {
        if (channel != null) {
            channel.close();
            channel = null;
        }
    }

    private void handle(String incoming) {
        if (incoming == null || incoming.length() > 1024) return;
        try {
            JSONObject request = new JSONObject(incoming);
            switch (request.getString("action")) {
                case "refresh": publish(""); break;
                case "developer": settings(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS); break;
                case "location": settings(Settings.ACTION_LOCATION_SOURCE_SETTINGS); break;
                case "permissions": settings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS); break;
                case "coordinates": showCoordinates(false); break;
                case "apply":
                    applyPoint(new MockSession.Point(request.getDouble("lat"), request.getDouble("lon")));
                    break;
                case "stop":
                    stopSimulation();
                    break;
                case "copy":
                    String text = request.getString("text");
                    if (text.length() <= 64 && text.matches("[-+0-9.,， ]+")) {
                        getSystemService(ClipboardManager.class).setPrimaryClip(
                                ClipData.newPlainText("HLocation", text));
                        if (Build.VERSION.SDK_INT < 33) publish("已复制经纬度");
                    }
                    break;
                case "copyright":
                    startActivity(new Intent(Intent.ACTION_VIEW,
                            Uri.parse("https://www.openstreetmap.org/copyright")));
                    break;
            }
        } catch (JSONException | IllegalArgumentException invalid) {
            requested = null;
            publish("请核对坐标和经纬度顺序。");
        } catch (RuntimeException unavailable) {
            requested = null;
            publish("系统没有完成操作，请检查权限后重试。");
        }
    }

    void applyPoint(MockSession.Point next) {
        if (requested != null || MockLocationService.starting || !visible) return;
        requested = next;
        continueRequest();
    }

    void stopSimulation() {
        requested = null;
        if (MockLocationService.current != null || MockLocationService.starting) {
            MockLocationService.requestStop(this);
        } else {
            recover();
        }
    }

    void settings(String action) {
        Intent intent = new Intent(action);
        if (action.equals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)) {
            intent.setData(Uri.parse("package:" + getPackageName()));
        }
        try {
            startActivity(intent);
        } catch (RuntimeException unavailable) {
            Toast.makeText(this, "请在系统设置里搜索相应选项。", Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
    }

    private boolean coarseGranted() {
        return checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void continueRequest() {
        if (requested == null || permissionDialog || !visible || !hasWindowFocus()) return;
        if (!driver.allowed() || !driver.locationOn()) {
            requested = null;
            publish("请先完成模拟位置设置，并开启系统定位。");
            return;
        }
        if (!coarseGranted()) {
            if (getPreferences(MODE_PRIVATE).getBoolean("deniedLocation", false)
                    && !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION)) {
                requested = null;
                settings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                return;
            }
            permissionDialog = true;
            requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION}, LOCATION_REQUEST);
            return;
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                && !getPreferences(MODE_PRIVATE).getBoolean("askedNotification", false)) {
            getPreferences(MODE_PRIVATE).edit().putBoolean("askedNotification", true).apply();
            permissionDialog = true;
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIFICATION_REQUEST);
            return;
        }
        try {
            // The user must still have a visible activity when starting a location FGS.
            MockLocationService.apply(this, requested);
            publish("");
        } catch (RuntimeException denied) {
            publish("系统没有允许启动定位服务。请回到应用并检查位置权限。");
        } finally {
            requested = null;
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        permissionDialog = false;
        if (code == LOCATION_REQUEST) {
            getPreferences(MODE_PRIVATE).edit().putBoolean("deniedLocation", !coarseGranted()).apply();
            if (!coarseGranted()) {
                requested = null;
                publish("需要允许使用期间访问大致位置，才能运行定位前台服务。");
                return;
            }
        }
        continueRequest();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) continueRequest();
    }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        MockLocationService.listener = this;
        if (web != null) web.onResume();
        if (MockLocationService.current == null && !MockLocationService.starting && driver.pending() != 0) {
            recover();
        } else {
            publish("");
        }
        continueRequest();
    }

    private void recover() {
        boolean clean;
        try { clean = new MockSession(driver).stop(); }
        catch (RuntimeException failure) { clean = false; }
        publish(clean ? "已清理上次模拟，请核实真实位置。" : "请重新选择 HLocation 后重试恢复。");
    }

    @Override protected void onPause() {
        visible = false;
        if (MockLocationService.listener == this) MockLocationService.listener = null;
        if (web != null) web.onPause();
        super.onPause();
    }

    @Override protected void onStop() {
        super.onStop();
        if (!permissionDialog) requested = null;
    }

    @Override protected void onDestroy() {
        releaseMap();
        super.onDestroy();
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() { back(); }

    private void back() {
        if (channel == null) { moveTaskToBack(true); return; }
        web.evaluateJavascript("typeof closePanel === 'function' && closePanel()", result -> {
            if (!"true".equals(result)) moveTaskToBack(true);
        });
    }

    @Override public void onChanged(String message) { publish(message); }

    private void publish(String message) {
        if (channel == null && coordinates == null) {
            // Cleanup runs before the first WebView frame after a process death.
            if (!message.isEmpty()) deferredMessage = message;
            return;
        }
        MockSession.Point current = MockLocationService.current;
        boolean pending = current == null && !MockLocationService.starting && driver.pending() != 0;
        if (coordinates != null) {
            coordinates.render(current, pending, driver.allowed(), driver.locationOn(), message);
            deferredMessage = "";
            return;
        }
        try {
            JSONObject state = new JSONObject()
                    .put("allowed", driver.allowed())
                    .put("location", driver.locationOn())
                    .put("permission", coarseGranted())
                    .put("notifications", MockLocationService.notificationsEnabled(getSystemService(NotificationManager.class)))
                    .put("starting", MockLocationService.starting)
                    .put("pending", pending)
                    .put("message", message);
            if (current != null) state.put("lat", current.lat).put("lon", current.lon);
            channel.postMessage(new WebMessage(state.toString()));
            deferredMessage = "";
        } catch (JSONException | IllegalStateException ignored) {
            // A detached WebView is replaced by a fresh, origin-bound channel.
        }
    }
}

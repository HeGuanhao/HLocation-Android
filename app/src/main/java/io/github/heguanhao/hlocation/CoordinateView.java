package io.github.heguanhao.hlocation;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.text.InputFilter;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/** Native WGS-84 controls work without a network or a functioning WebView. */
final class CoordinateView extends ScrollView {
    private static final int JADE = 0xff096c5e, INK = 0xff142d29, MUTED = 0xff4b6560;
    private final MainActivity host;
    private final LinearLayout body;
    private final EditText input;
    private final Button apply, stop;
    private final TextView status, hint;

    CoordinateView(MainActivity host, boolean mapFailed) {
        super(host);
        this.host = host;
        setBackgroundColor(0xffffffff);
        body = new LinearLayout(host);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(22), dp(18), dp(22), dp(24));
        body.setFocusableInTouchMode(true);
        addView(body);
        label("HLocation", 22, JADE, true);
        label("坐标模式", 26, INK, true);
        label(mapFailed ? "地图组件暂时不可用。可以直接输入 GPS 坐标，或更新系统 WebView 后重试。"
                : "直接输入 GPS 坐标，无需加载地图。", 14, MUTED, false);
        status = label("", 15, JADE, true);
        status.setPadding(dp(14), dp(13), dp(14), dp(13));
        status.setBackground(round(0xffe6f5f1, 0));
        status.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        label("经度，纬度  ·  WGS-84", 15, INK, true);
        input = new EditText(host);
        input.setSingleLine();
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        input.setHint("例如 114.300062, 30.595218");
        input.setTextSize(16);
        input.setTextColor(INK);
        input.setHintTextColor(MUTED);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(80)});
        input.setImportantForAutofill(IMPORTANT_FOR_AUTOFILL_NO);
        input.setSaveEnabled(false);
        input.setBackground(round(0xffffffff, 0xffabc6bf));
        input.setPadding(dp(12), dp(14), dp(12), dp(14));
        input.setSelectAllOnFocus(true);
        body.addView(input, box(8));
        hint = label("", 14, MUTED, false);
        stop = button("停止模拟", 0xffa9362c, 0xffffede9);
        stop.setOnClickListener(v -> host.stopSimulation());
        apply = button("开始模拟", 0xffffffff, JADE);
        button("打开地图", JADE, 0xffe6f5f1).setOnClickListener(v -> host.showMap());
        label("首次使用请在开发者选项中将模拟位置应用设为 HLocation，开启系统定位，并允许使用期间访问大致位置。仅用于获授权的测试。", 14, MUTED, false);
        button("开发者选项", JADE, 0xfff0f5f4).setOnClickListener(v ->
                host.settings(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
        button("应用权限", JADE, 0xfff0f5f4).setOnClickListener(v ->
                host.settings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS));
    }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    private LinearLayout.LayoutParams box(int gap) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(gap);
        return params;
    }

    private GradientDrawable round(int fill, int stroke) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(fill);
        bg.setCornerRadius(dp(13));
        if (stroke != 0) bg.setStroke(dp(1), stroke);
        return bg;
    }

    private TextView label(String title, int size, int color, boolean bold) {
        TextView text = new TextView(host);
        text.setText(title);
        text.setTextSize(size);
        text.setTextColor(color);
        if (bold) text.setTypeface(Typeface.DEFAULT_BOLD);
        text.setLineSpacing(0, 1.12f);
        body.addView(text, box(10));
        return text;
    }

    private Button button(String title, int color, int fill) {
        Button b = new Button(host);
        b.setAllCaps(false);
        b.setText(title);
        b.setTextColor(color);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextSize(16);
        b.setMinHeight(dp(48));
        b.setBackground(round(fill, 0));
        b.setStateListAnimator(null);
        body.addView(b, box(12));
        return b;
    }

    void render(MockSession.Point current, boolean pending, boolean allowed, boolean location, String message) {
        boolean starting = MockLocationService.starting;
        String pair = current == null ? "" : String.format(Locale.US, "%.6f, %.6f", current.lon, current.lat);
        if (input.length() == 0 && current != null) input.setText(pair);
        status.setText(pending ? "待恢复" : starting ? "正在启动" : current != null ? "模拟中\n" + pair : "未模拟");
        hint.setText(pending ? (allowed ? "请重试恢复，仍未恢复时请重启手机并核实位置。" : "请在开发者选项中重新选择 HLocation。")
                : current != null ? "修改后点“应用新位置”才会更新。"
                : "请使用 GPS 坐标。高德坐标请在地图模式下输入。");
        stop.setVisibility(current != null || (pending && allowed) ? VISIBLE : GONE);
        stop.setText(pending ? "重试恢复" : "停止模拟");
        stop.setEnabled(!starting);
        apply.setVisibility(pending && allowed ? GONE : VISIBLE);
        apply.setText(starting ? "正在启动" : !allowed ? "设置模拟位置" : !location ? "开启系统定位"
                : current != null ? "应用新位置" : "开始模拟");
        apply.setEnabled(!starting);
        apply.setOnClickListener(v -> {
            if (!allowed) { host.settings(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS); return; }
            if (!location) { host.settings(Settings.ACTION_LOCATION_SOURCE_SETTINGS); return; }
            try {
                MockSession.Point next = MockSession.Point.parseGps(input.getText().toString());
                body.requestFocus();
                host.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(input.getWindowToken(), 0);
                host.applyPoint(next);
            } catch (IllegalArgumentException invalid) {
                input.setError("请检查经度（±180）、纬度（±90）和输入顺序。");
                input.requestFocus();
            }
        });
        if (!message.isEmpty()) Toast.makeText(host, message, Toast.LENGTH_LONG).show();
    }
}

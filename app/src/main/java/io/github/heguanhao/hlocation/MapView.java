package io.github.heguanhao.hlocation;

import android.annotation.SuppressLint;
import android.net.Uri;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Collections;

/** Only the local document receives a message channel. Remote content is image-only. */
final class MapView extends WebViewClient {
    static final String ORIGIN = "https://appassets.androidplatform.net";
    static final String HOME = ORIGIN + "/index.html";
    private final MainActivity host;

    private MapView(MainActivity activity) { host = activity; }

    @SuppressLint("SetJavaScriptEnabled")
    static WebView create(MainActivity activity) {
        WebView view = new WebView(activity);
        WebSettings settings = view.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setGeolocationEnabled(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setUserAgentString(settings.getUserAgentString()
                + " HLocationAndroid/1.0.1 (io.github.heguanhao.hlocation)");
        view.setWebViewClient(new MapView(activity));
        view.setVerticalScrollBarEnabled(false);
        return view;
    }

    @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
        return true;
    }

    @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
        Uri uri = request.getUrl();
        String path = uri.getPath();
        if ("GET".equals(request.getMethod()) && "https".equals(uri.getScheme()) && path != null) {
            if ("appassets.androidplatform.net".equals(uri.getAuthority())
                    && path.matches("/(leaflet/)?[a-zA-Z0-9_-]+\\.(html|js|css|svg)")) {
                String mime = path.endsWith(".html") ? "text/html" :
                        path.endsWith(".js") ? "application/javascript" :
                        path.endsWith(".css") ? "text/css" : "image/svg+xml";
                try {
                    return new WebResourceResponse(mime, "UTF-8", 200, "OK",
                            Collections.singletonMap("Cache-Control", "no-store"),
                            host.getAssets().open(path.substring(1)));
                } catch (IOException ignored) { /* Never fall back to the network for local resources. */ }
            } else if (!request.isForMainFrame() &&
                    (("wprd02.is.autonavi.com".equals(uri.getAuthority()) && path.equals("/appmaptile"))
                    || ("tile.openstreetmap.org".equals(uri.getAuthority())
                            && path.matches("/[0-9]+/[0-9]+/[0-9]+\\.png")))) {
                return null;
            }
        }
        return new WebResourceResponse("text/plain", "UTF-8", 403, "Blocked",
                Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
    }

    @Override public void onPageFinished(WebView view, String url) {
        if (HOME.equals(url)) host.connect(view);
    }

    @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
        // The renderer is gone. Android requires releasing this WebView, even if
        // a location service is still active and the user needs to stop it.
        host.mapUnavailable(view);
        return true;
    }
}

package cn.lagom.fubian;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.SystemClock;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Color;
import android.webkit.*;
import android.view.*;
import android.widget.Toast;
import java.io.*;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private WebView web;
    private HandbookUpdates updates;
    private final ExecutorService updateWorker = Executors.newSingleThreadExecutor();
    private boolean resumed;
    private boolean checking;
    private boolean updatePending;
    private long lastCheck = -60000;
    private static final String HOST = "appassets.androidplatform.net";
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        updates = new HandbookUpdates(this);
        getWindow().setStatusBarColor(Color.rgb(244,247,246));
        getWindow().setNavigationBarColor(Color.rgb(244,247,246));
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        web = new WebView(this);
        web.setBackgroundColor(Color.rgb(244,247,246));
        web.setFitsSystemWindows(true);
        // Android 15 enforces edge-to-edge. Apply system bars and keyboard insets.
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            web.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                return insets;
            });
        }
        setContentView(web);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        settings.setTextZoom(100);
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                Uri uri = req.getUrl();
                if ("https".equals(uri.getScheme()) && HOST.equals(uri.getHost())) {
                    String path = uri.getPath();
                    if (path != null && path.startsWith("/assets/") && !path.contains("..")) {
                        String name = path.substring(8);
                        String mime = name.endsWith(".html") ? "text/html" : name.endsWith(".png") ? "image/png" : "application/manifest+json";
                        try {
                            InputStream stream = "index.html".equals(name)
                                ? updates.openCurrent() : getAssets().open(name);
                            return new WebResourceResponse(mime, "UTF-8", stream);
                        }
                        catch (IOException ignored) { }
                    }
                }
                return new WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                return openNavigation(req.getUrl());
            }
            @SuppressWarnings("deprecation")
            @Override public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return openNavigation(Uri.parse(url));
            }
            private boolean openNavigation(Uri uri) {
                if ("https".equals(uri.getScheme()) && HOST.equals(uri.getHost())) return false;
                if ("https".equals(uri.getScheme()) || "http".equals(uri.getScheme())) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, uri)); }
                    catch (android.content.ActivityNotFoundException e) { Toast.makeText(MainActivity.this, "请先安装浏览器以打开资料链接", Toast.LENGTH_SHORT).show(); }
                }
                return true;
            }
        });
        if (state == null || web.restoreState(state) == null) web.loadUrl("https://" + HOST + "/assets/index.html");
    }
    @Override protected void onSaveInstanceState(Bundle out) { web.saveState(out); super.onSaveInstanceState(out); }
    @Override public void onBackPressed() { if (web.canGoBack()) web.goBack(); else super.onBackPressed(); }
    @Override protected void onPause() {
        resumed = false;
        web.onPause();
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        web.onResume();
        offerUpdate();
        long now = SystemClock.elapsedRealtime();
        if (checking || now - lastCheck < 60000) return;
        lastCheck = now;
        checking = true;
        updateWorker.execute(() -> {
            boolean changed = false;
            try {
                changed = updates.downloadIfChanged();
            } catch (IOException e) {
                android.util.Log.d("Fubian", "Using the offline handbook after update check failed", e);
            }
            boolean downloaded = changed;
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) return;
                checking = false;
                updatePending |= downloaded;
                offerUpdate();
            });
        });
    }

    private void offerUpdate() {
        if (!resumed || !updatePending) return;
        updatePending = false;
        new AlertDialog.Builder(this)
            .setTitle("复习内容已更新")
            .setMessage("现在可以刷新页面，也可以下次启动时再查看新版。")
            .setPositiveButton("现在刷新", (dialog, which) -> web.reload())
            .setNegativeButton("下次启动", null)
            .show();
    }

    @Override protected void onDestroy() {
        updateWorker.shutdownNow();
        web.destroy();
        super.onDestroy();
    }
}

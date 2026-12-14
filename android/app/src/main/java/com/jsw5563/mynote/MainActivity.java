package com.jsw5563.mynote;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.view.WindowInsetsController;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;

import java.io.InputStream;
import java.net.URLEncoder;

public class MainActivity extends Activity {

    private static final String APP_HOST = "mynote.local";
    private static final String BASE_URL = "https://" + APP_HOST + "/index.html";
    private static final int REQUEST_FILE_CHOOSER = 1001;

    private WebView webView;
    private ValueCallback<Uri[]> filePathCallback;

    @SuppressLint({"SetJavaScriptEnabled", "JavascriptInterface"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        webView = new WebView(this);
        setContentView(webView);

        WidgetStore.WidgetState initialState = WidgetStore.loadState(this);
        applySystemBars(initialState.isDark);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        settings.setMediaPlaybackRequiresUserGesture(false);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            settings.setAlgorithmicDarkeningAllowed(false);
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            @SuppressWarnings("deprecation")
            int forceDarkOff = WebSettings.FORCE_DARK_OFF;
            settings.setForceDark(forceDarkOff);
        }

        webView.addJavascriptInterface(new AndroidWidgetBridge(), "AndroidWidgetBridge");

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (uri != null && APP_HOST.equalsIgnoreCase(uri.getHost())) {
                    String path = uri.getPath();
                    if (path == null || path.isEmpty() || "/".equals(path)) {
                        path = "index.html";
                    } else if (path.startsWith("/")) {
                        path = path.substring(1);
                    }
                    try {
                        InputStream stream = getAssets().open("www/" + path);
                        return new WebResourceResponse(guessMimeType(path), "UTF-8", stream);
                    } catch (Exception ignored) {
                        return null;
                    }
                }
                return super.shouldInterceptRequest(view, request);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (uri != null && APP_HOST.equalsIgnoreCase(uri.getHost())) {
                    return false;
                }
                if (uri != null) {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, uri));
                        return true;
                    } catch (Exception ignored) {}
                }
                return false;
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(
                    WebView webView,
                    ValueCallback<Uri[]> callback,
                    FileChooserParams fileChooserParams) {
                if (filePathCallback != null) {
                    filePathCallback.onReceiveValue(null);
                }
                filePathCallback = callback;

                Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("image/*");
                intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);

                try {
                    startActivityForResult(Intent.createChooser(intent, "사진 선택"), REQUEST_FILE_CHOOSER);
                    return true;
                } catch (Exception e) {
                    filePathCallback = null;
                    return false;
                }
            }
        });

        webView.loadUrl(buildLaunchUrl(getIntent()));
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        dispatchWidgetActionIfPresent(intent);
    }

    private String buildLaunchUrl(Intent intent) {
        if (intent == null) return BASE_URL;
        String action = intent.getStringExtra(MyNoteWidgetProvider.EXTRA_WIDGET_ACTION);
        String memoId = intent.getStringExtra(MyNoteWidgetProvider.EXTRA_MEMO_ID);
        if (action == null || action.isEmpty()) {
            return BASE_URL;
        }
        try {
            StringBuilder url = new StringBuilder(BASE_URL);
            url.append("?action=").append(URLEncoder.encode(action, "UTF-8"));
            if (memoId != null && !memoId.isEmpty()) {
                url.append("&memoId=").append(URLEncoder.encode(memoId, "UTF-8"));
            }
            return url.toString();
        } catch (Exception e) {
            return BASE_URL;
        }
    }

    private void dispatchWidgetActionIfPresent(Intent intent) {
        if (intent == null || webView == null) return;
        String action = intent.getStringExtra(MyNoteWidgetProvider.EXTRA_WIDGET_ACTION);
        String memoId = intent.getStringExtra(MyNoteWidgetProvider.EXTRA_MEMO_ID);
        if (action == null || action.isEmpty()) return;

        String safeAction = JSONObject.quote(action);
        String safeMemoId = JSONObject.quote(memoId != null ? memoId : "");
        String js = "window.handleNativeAction && window.handleNativeAction(" + safeAction + "," + safeMemoId + ");";
        webView.post(() -> webView.evaluateJavascript(js, null));
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQUEST_FILE_CHOOSER) {
            ValueCallback<Uri[]> callback = filePathCallback;
            filePathCallback = null;
            if (callback == null) return;

            if (resultCode != RESULT_OK || data == null) {
                callback.onReceiveValue(null);
                return;
            }

            Uri[] results = null;
            ClipData clipData = data.getClipData();
            if (clipData != null && clipData.getItemCount() > 0) {
                results = new Uri[clipData.getItemCount()];
                for (int i = 0; i < clipData.getItemCount(); i++) {
                    results[i] = clipData.getItemAt(i).getUri();
                }
            } else if (data.getData() != null) {
                results = new Uri[]{data.getData()};
            }
            callback.onReceiveValue(results);
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (webView == null) {
            super.onBackPressed();
            return;
        }
        String checkJs =
                "(function(){"
                        + "var tp=document.getElementById('time-picker-modal');"
                        + "if(tp&&tp.classList.contains('open')){closeTimePicker();return 'handled';}"
                        + "var lb=document.getElementById('lightbox-modal');"
                        + "if(lb&&lb.classList.contains('open')){lb.classList.remove('open');return 'handled';}"
                        + "var cf=document.getElementById('confirm-modal');"
                        + "if(cf&&cf.classList.contains('open')){cf.classList.remove('open');return 'handled';}"
                        + "var ed=document.getElementById('editor-modal');"
                        + "if(ed&&ed.classList.contains('open')){closeEditor();return 'handled';}"
                        + "return 'exit';"
                        + "})()";
        webView.evaluateJavascript(checkJs, result -> {
            if (result == null || !result.contains("handled")) {
                finish();
            }
        });
    }

    @Override
    protected void onDestroy() {
        if (filePathCallback != null) {
            filePathCallback.onReceiveValue(null);
            filePathCallback = null;
        }
        if (webView != null) {
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }

    private void applySystemBars(boolean isDark) {
        Window window = getWindow();
        int bgColor = Color.parseColor(isDark ? "#101012" : "#F2F4F6");
        window.setStatusBarColor(bgColor);
        window.setNavigationBarColor(bgColor);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                int lightFlag = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(isDark ? 0 : lightFlag, lightFlag);
            }
        } else {
            View decor = window.getDecorView();
            @SuppressWarnings("deprecation")
            int flags = decor.getSystemUiVisibility();
            if (isDark) {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            } else {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            @SuppressWarnings("deprecation")
            int finalFlags = flags;
            decor.setSystemUiVisibility(finalFlags);
        }
    }

    private static String guessMimeType(String path) {
        String lower = path.toLowerCase();
        if (lower.endsWith(".html")) return "text/html";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".json")) return "application/json";
        if (lower.endsWith(".svg")) return "image/svg+xml";
        if (lower.endsWith(".js")) return "application/javascript";
        if (lower.endsWith(".css")) return "text/css";
        return "application/octet-stream";
    }

    private final class AndroidWidgetBridge {
        @JavascriptInterface
        public void syncState(String json) {
            WidgetStore.saveState(getApplicationContext(), json);
            MyNoteWidgetProvider.updateAllWidgets(getApplicationContext());
            try {
                boolean isDark = "dark".equals(new JSONObject(json).optString("theme", "light"));
                runOnUiThread(() -> applySystemBars(isDark));
            } catch (Exception ignored) {}
        }
    }
}

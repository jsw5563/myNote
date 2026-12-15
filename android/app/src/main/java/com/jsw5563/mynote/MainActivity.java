package com.jsw5563.mynote;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity {

    private static final String APP_HOST = "jsw5563.github.io";
    private static final String APP_PATH_PREFIX = "/myNote";
    private static final String BASE_URL = "https://" + APP_HOST + APP_PATH_PREFIX + "/index.html";
    private static final int REQUEST_FILE_CHOOSER = 1001;
    private static final int REQUEST_POST_NOTIFICATIONS = 1002;

    private WebView webView;
    private ValueCallback<Uri[]> filePathCallback;

    @SuppressLint({"SetJavaScriptEnabled", "JavascriptInterface"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        AlarmScheduler.ensureNotificationChannel(this);
        requestNotificationPermissionIfNeeded();

        webView = new WebView(this);
        webView.setVerticalScrollBarEnabled(false);
        webView.setHorizontalScrollBarEnabled(false);
        webView.setScrollBarStyle(View.SCROLLBARS_INSIDE_OVERLAY);
        webView.setOverScrollMode(View.OVER_SCROLL_NEVER);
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
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);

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
                if (request == null || !"GET".equalsIgnoreCase(request.getMethod())) {
                    return super.shouldInterceptRequest(view, request);
                }
                Uri uri = request.getUrl();
                if (uri == null || !APP_HOST.equalsIgnoreCase(uri.getHost())) {
                    return super.shouldInterceptRequest(view, request);
                }
                String path = uri.getPath();
                if (path == null || !path.startsWith(APP_PATH_PREFIX)) {
                    return super.shouldInterceptRequest(view, request);
                }

                String rel = path.substring(APP_PATH_PREFIX.length());
                if (rel.startsWith("/")) {
                    rel = rel.substring(1);
                }
                if (rel.isEmpty() || "index.html".equals(rel)) {
                    return loadIndexWithNetworkFirst();
                }

                if ("android-version.json".equals(rel)) {
                    return null;
                }

                // Serve bundled static assets (icons, manifest) immediately for 0ms offline-safe loading
                try {
                    InputStream assetStream = getAssets().open("www/" + rel);
                    return new WebResourceResponse(guessMimeType(rel), "UTF-8", assetStream);
                } catch (Exception ignored) {
                    return super.shouldInterceptRequest(view, request);
                }
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (uri != null
                        && APP_HOST.equalsIgnoreCase(uri.getHost())
                        && uri.getPath() != null
                        && uri.getPath().startsWith(APP_PATH_PREFIX)) {
                    return false;
                }
                if (uri != null) {
                    openExternal(uri.toString());
                    return true;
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

                boolean isJsonRequest = false;
                if (fileChooserParams != null) {
                    String[] acceptTypes = fileChooserParams.getAcceptTypes();
                    if (acceptTypes != null) {
                        for (String t : acceptTypes) {
                            if (t != null && (t.toLowerCase().contains("json") || t.toLowerCase().contains("text"))) {
                                isJsonRequest = true;
                                break;
                            }
                        }
                    }
                }

                String chooserTitle;
                if (isJsonRequest) {
                    intent.setType("*/*");
                    intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                            "application/json",
                            "text/plain",
                            "application/octet-stream"
                    });
                    intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, false);
                    chooserTitle = "백업 파일 선택";
                } else {
                    intent.setType("image/*");
                    intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                    chooserTitle = "사진 선택";
                }

                try {
                    startActivityForResult(Intent.createChooser(intent, chooserTitle), REQUEST_FILE_CHOOSER);
                    return true;
                } catch (Exception e) {
                    filePathCallback = null;
                    return false;
                }
            }
        });

        webView.loadUrl(buildLaunchUrl(getIntent()));
    }

    /**
     * Loads the latest index.html from GitHub Pages (auto-update) and caches it locally.
     * Falls back seamlessly to the cached copy or bundled asset under the exact same origin
     * when offline so IndexedDB/localStorage data is never split.
     */
    private WebResourceResponse loadIndexWithNetworkFirst() {
        File cacheDir = new File(getFilesDir(), "cached_www");
        File cachedIndex = new File(cacheDir, "index.html");

        byte[] remoteBytes = fetchRemoteIndexBytes();
        if (remoteBytes != null) {
            writeAtomically(cacheDir, cachedIndex, remoteBytes);
            return new WebResourceResponse("text/html", "UTF-8", new ByteArrayInputStream(remoteBytes));
        }

        if (cachedIndex.isFile() && cachedIndex.length() > 0) {
            try {
                return new WebResourceResponse("text/html", "UTF-8", new FileInputStream(cachedIndex));
            } catch (Exception ignored) {}
        }

        try {
            return new WebResourceResponse("text/html", "UTF-8", getAssets().open("www/index.html"));
        } catch (Exception ignored) {
            return null;
        }
    }

    private byte[] fetchRemoteIndexBytes() {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(BASE_URL + "?t=" + System.currentTimeMillis());
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setUseCaches(false);
            conn.setConnectTimeout(3500);
            conn.setReadTimeout(4500);
            conn.setRequestProperty("Cache-Control", "no-cache");
            conn.setRequestProperty("Pragma", "no-cache");

            if (conn.getResponseCode() != HttpURLConnection.HTTP_OK) {
                return null;
            }
            try (InputStream in = conn.getInputStream();
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                }
                byte[] bytes = out.toByteArray();
                String head = new String(bytes, 0, Math.min(bytes.length, 512), StandardCharsets.UTF_8);
                if (head.contains("<!DOCTYPE html>") || head.contains("<html")) {
                    return bytes;
                }
                return null;
            }
        } catch (Exception ignored) {
            return null;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static void writeAtomically(File dir, File target, byte[] bytes) {
        try {
            if (!dir.exists() && !dir.mkdirs()) return;
            File tmp = new File(dir, target.getName() + ".tmp");
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                fos.write(bytes);
                fos.flush();
            }
            if (!tmp.renameTo(target)) {
                try (FileOutputStream fos = new FileOutputStream(target)) {
                    fos.write(bytes);
                    fos.flush();
                }
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            }
        } catch (Exception ignored) {}
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(
                        new String[]{Manifest.permission.POST_NOTIFICATIONS},
                        REQUEST_POST_NOTIFICATIONS
                );
            }
        }
    }

    private void openExternal(String url) {
        if (url == null || url.isEmpty()) return;
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Exception ignored) {}
    }

    private int resolveVersionCode() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                return (int) info.getLongVersionCode();
            }
            @SuppressWarnings("deprecation")
            int code = info.versionCode;
            return code;
        } catch (Exception e) {
            return 2;
        }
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
                        + "var dp=document.getElementById('date-picker-modal');"
                        + "if(dp&&dp.classList.contains('open')){closeDatePicker();return 'handled';}"
                        + "var tp=document.getElementById('time-picker-modal');"
                        + "if(tp&&tp.classList.contains('open')){closeTimePicker();return 'handled';}"
                        + "var lb=document.getElementById('lightbox-modal');"
                        + "if(lb&&lb.classList.contains('open')){closeLightbox();return 'handled';}"
                        + "var cf=document.getElementById('confirm-modal');"
                        + "if(cf&&cf.classList.contains('open')){cf.classList.remove('open');updateBodyScrollLock();return 'handled';}"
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

    private boolean saveImageToGalleryInternal(String dataUrl, String fileName) {
        if (dataUrl == null || dataUrl.isEmpty()) return false;
        try {
            String mimeType = "image/jpeg";
            String base64Part = dataUrl;
            if (dataUrl.startsWith("data:")) {
                int commaIdx = dataUrl.indexOf(',');
                if (commaIdx < 0) return false;
                String header = dataUrl.substring(5, commaIdx);
                int semiIdx = header.indexOf(';');
                if (semiIdx > 0) {
                    mimeType = header.substring(0, semiIdx);
                }
                base64Part = dataUrl.substring(commaIdx + 1);
            }

            byte[] imageBytes = Base64.decode(base64Part, Base64.DEFAULT);
            if (imageBytes == null || imageBytes.length == 0) return false;

            String safeName = (fileName != null && !fileName.trim().isEmpty())
                    ? fileName.trim()
                    : ("mynote_" + System.currentTimeMillis() + ".jpg");

            ContentResolver resolver = getContentResolver();
            ContentValues values = new ContentValues();
            values.put(MediaStore.Images.Media.DISPLAY_NAME, safeName);
            values.put(MediaStore.Images.Media.MIME_TYPE, mimeType);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/MyNote");
                values.put(MediaStore.Images.Media.IS_PENDING, 1);
            }

            Uri uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (uri == null) return false;

            try (OutputStream out = resolver.openOutputStream(uri)) {
                if (out == null) return false;
                out.write(imageBytes);
                out.flush();
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentValues done = new ContentValues();
                done.put(MediaStore.Images.Media.IS_PENDING, 0);
                resolver.update(uri, done, null, null);
            }
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private boolean saveBackupFileInternal(String jsonContent, String fileName) {
        if (jsonContent == null || jsonContent.isEmpty()) return false;
        try {
            byte[] bytes = jsonContent.getBytes(StandardCharsets.UTF_8);
            String safeName = (fileName != null && !fileName.trim().isEmpty())
                    ? fileName.trim()
                    : ("mynote_backup_" + System.currentTimeMillis() + ".json");
            if (!safeName.toLowerCase().endsWith(".json")) {
                safeName = safeName + ".json";
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentResolver resolver = getContentResolver();
                ContentValues values = new ContentValues();
                values.put(MediaStore.Downloads.DISPLAY_NAME, safeName);
                values.put(MediaStore.Downloads.MIME_TYPE, "application/json");
                values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/MyNote");
                values.put(MediaStore.Downloads.IS_PENDING, 1);

                Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (uri == null) return false;

                try (OutputStream out = resolver.openOutputStream(uri)) {
                    if (out == null) return false;
                    out.write(bytes);
                    out.flush();
                }

                ContentValues done = new ContentValues();
                done.put(MediaStore.Downloads.IS_PENDING, 0);
                resolver.update(uri, done, null, null);
                return true;
            } else {
                File baseDir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                if (baseDir == null) baseDir = getFilesDir();
                File dir = new File(baseDir, "MyNote");
                if (!dir.exists() && !dir.mkdirs()) return false;
                File outFile = new File(dir, safeName);
                try (FileOutputStream fos = new FileOutputStream(outFile)) {
                    fos.write(bytes);
                    fos.flush();
                }
                return true;
            }
        } catch (Exception ignored) {
            return false;
        }
    }

    private void shareTextInternal(String title, String text) {
        if (text == null || text.trim().isEmpty()) return;
        try {
            Intent shareIntent = new Intent(Intent.ACTION_SEND);
            shareIntent.setType("text/plain");
            if (title != null && !title.trim().isEmpty()) {
                shareIntent.putExtra(Intent.EXTRA_SUBJECT, title.trim());
            }
            shareIntent.putExtra(Intent.EXTRA_TEXT, text);
            Intent chooser = Intent.createChooser(shareIntent, "메모 공유");
            startActivity(chooser);
        } catch (Exception ignored) {}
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

        @JavascriptInterface
        public void syncAlarms(String alarmsJson) {
            AlarmScheduler.syncAlarms(getApplicationContext(), alarmsJson);
        }

        @JavascriptInterface
        public void requestNotificationPermission() {
            runOnUiThread(() -> requestNotificationPermissionIfNeeded());
        }

        @JavascriptInterface
        public int getAppVersionCode() {
            return resolveVersionCode();
        }

        @JavascriptInterface
        public void openExternalUrl(String url) {
            runOnUiThread(() -> openExternal(url));
        }

        @JavascriptInterface
        public boolean saveImageToGallery(String dataUrl, String fileName) {
            return saveImageToGalleryInternal(dataUrl, fileName);
        }

        @JavascriptInterface
        public boolean saveBackupFile(String jsonContent, String fileName) {
            return saveBackupFileInternal(jsonContent, fileName);
        }

        @JavascriptInterface
        public boolean shareText(String title, String text) {
            if (text == null || text.trim().isEmpty()) return false;
            runOnUiThread(() -> shareTextInternal(title, text));
            return true;
        }
    }
}

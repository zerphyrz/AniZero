package android.webkit;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.ViewGroup;
import app.anizero.mac.MacWebEngine;
import java.util.Collections;
import java.util.Map;

/** A web page that is not shown, which some extensions need. macOS's own web view does the work. */
public class WebView extends ViewGroup {
    private final WebSettings settings = new WebSettings();
    private WebViewClient client = new WebViewClient();
    private WebChromeClient chromeClient;
    private final MacWebEngine engine;
    private String url;
    private String title;

    public WebView(Context context) {
        super(context);
        engine = MacWebEngine.Companion.create(this);
    }

    public WebSettings getSettings() {
        return settings;
    }

    public void setWebViewClient(WebViewClient client) {
        this.client = client;
    }

    public WebViewClient getWebViewClient() {
        return client;
    }

    public void setWebChromeClient(WebChromeClient client) {
        chromeClient = client;
    }

    public WebChromeClient getWebChromeClient() {
        return chromeClient;
    }

    public void loadUrl(String url) {
        loadUrl(url, Collections.emptyMap());
    }

    public void loadUrl(String url, Map<String, String> headers) {
        if (url.startsWith("javascript:")) {
            evaluateJavascript(url.substring("javascript:".length()), null);
            return;
        }
        this.url = url;
        engine.load(url, headers, settings.getUserAgentString());
    }

    public void loadData(String data, String mimeType, String encoding) {
        loadDataWithBaseURL(null, data, mimeType, encoding, null);
    }

    public void loadDataWithBaseURL(String base, String data, String mimeType, String encoding, String history) {
        url = base == null ? "about:blank" : base;
        engine.loadHtml(url, data, settings.getUserAgentString());
    }

    public void postUrl(String url, byte[] data) {
        loadUrl(url);
    }

    public void evaluateJavascript(String script, ValueCallback<String> callback) {
        engine.evaluate(script, value -> {
            if (callback != null) callback.onReceiveValue(value);
            return kotlin.Unit.INSTANCE;
        });
    }

    public void addJavascriptInterface(Object object, String name) {
        engine.addInterface(name, object);
    }

    public void removeJavascriptInterface(String name) {
        engine.removeInterface(name);
    }

    public void stopLoading() {
        engine.stop();
    }

    public void destroy() {
        engine.destroy();
    }

    public void reload() {
        loadUrl(url);
    }

    public String getUrl() {
        return url;
    }

    public String getOriginalUrl() {
        return url;
    }

    public String getTitle() {
        return title;
    }

    public int getProgress() {
        return 100;
    }

    public static ClassLoader getWebViewClassLoader() {
        return WebView.class.getClassLoader();
    }

    public static android.content.pm.PackageInfo getCurrentWebViewPackage() {
        return null;
    }

    public void onPause() {}

    public void onResume() {}

    public void pauseTimers() {}

    public void resumeTimers() {}

    public void clearCache(boolean includeDiskFiles) {}

    public void clearHistory() {}

    public void clearFormData() {}

    public void clearSslPreferences() {}

    public boolean canGoBack() {
        return false;
    }

    public void goBack() {}

    public static void setWebContentsDebuggingEnabled(boolean enabled) {}

    /** Called by the engine, on the main thread. */
    public void onStarted(String url) {
        this.url = url;
        client.onPageStarted(this, url, (Bitmap) null);
    }

    public void onFinished(String url, String title) {
        this.url = url;
        this.title = title;
        if (chromeClient != null) chromeClient.onProgressChanged(this, 100);
        client.onPageFinished(this, url);
    }
}

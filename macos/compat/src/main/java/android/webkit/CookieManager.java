package android.webkit;

import app.anizero.mac.MacCookies;

/** The cookies of the app, which its web pages and its own requests share. */
public class CookieManager {
    private static final CookieManager INSTANCE = new CookieManager();

    public static CookieManager getInstance() {
        return INSTANCE;
    }

    public void setCookie(String url, String value) {
        MacCookies.INSTANCE.set(url, value);
    }

    public void setCookie(String url, String value, ValueCallback<Boolean> callback) {
        setCookie(url, value);
        if (callback != null) callback.onReceiveValue(true);
    }

    public String getCookie(String url) {
        return MacCookies.INSTANCE.get(url);
    }

    public void setAcceptCookie(boolean accept) {}

    public boolean acceptCookie() {
        return true;
    }

    public void setAcceptThirdPartyCookies(WebView view, boolean accept) {}

    public boolean hasCookies() {
        return MacCookies.INSTANCE.hasAny();
    }

    public void removeAllCookies(ValueCallback<Boolean> callback) {
        MacCookies.INSTANCE.clear();
        if (callback != null) callback.onReceiveValue(true);
    }

    public void removeAllCookie() {
        removeAllCookies(null);
    }

    public void removeSessionCookies(ValueCallback<Boolean> callback) {}

    public void flush() {}
}

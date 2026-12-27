package android.webkit;

import android.content.Context;

public class WebSettings {
    public static final int LOAD_DEFAULT = -1;
    public static final int LOAD_CACHE_ELSE_NETWORK = 1;
    public static final int LOAD_NO_CACHE = 2;
    public static final int MIXED_CONTENT_ALWAYS_ALLOW = 0;
    public static final int MIXED_CONTENT_COMPATIBILITY_MODE = 2;

    /** The one of Safari, whose engine loads the pages. */
    public static final String USER_AGENT = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) "
        + "AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.5 Safari/605.1.15";

    public enum PluginState { ON, ON_DEMAND, OFF }

    public enum LayoutAlgorithm { NORMAL, SINGLE_COLUMN, NARROW_COLUMNS, TEXT_AUTOSIZING }

    private String userAgent;
    private boolean javaScript;
    private boolean domStorage;

    public static String getDefaultUserAgent(Context context) {
        return USER_AGENT;
    }

    public String getUserAgentString() {
        return userAgent;
    }

    public void setUserAgentString(String value) {
        userAgent = value;
    }

    public boolean getJavaScriptEnabled() {
        return javaScript;
    }

    public void setJavaScriptEnabled(boolean value) {
        javaScript = value;
    }

    public boolean getDomStorageEnabled() {
        return domStorage;
    }

    public void setDomStorageEnabled(boolean value) {
        domStorage = value;
    }

    public void setDatabaseEnabled(boolean value) {}

    public void setUseWideViewPort(boolean value) {}

    public void setLoadWithOverviewMode(boolean value) {}

    public void setCacheMode(int mode) {}

    public void setBlockNetworkImage(boolean value) {}

    public boolean getBlockNetworkImage() {
        return false;
    }

    public void setLoadsImagesAutomatically(boolean value) {}

    public void setMediaPlaybackRequiresUserGesture(boolean value) {}

    public void setMixedContentMode(int mode) {}

    public void setAllowFileAccess(boolean value) {}

    public void setAllowContentAccess(boolean value) {}

    public void setJavaScriptCanOpenWindowsAutomatically(boolean value) {}

    public void setSupportMultipleWindows(boolean value) {}

    public void setSupportZoom(boolean value) {}

    public void setBuiltInZoomControls(boolean value) {}

    public void setDisplayZoomControls(boolean value) {}

    public void setGeolocationEnabled(boolean value) {}

    public void setPluginState(PluginState state) {}

    public void setDefaultTextEncodingName(String name) {}
}

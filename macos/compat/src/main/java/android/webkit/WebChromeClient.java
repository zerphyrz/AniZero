package android.webkit;

public class WebChromeClient {
    public void onProgressChanged(WebView view, int progress) {}

    public void onReceivedTitle(WebView view, String title) {}

    public boolean onConsoleMessage(ConsoleMessage message) {
        return false;
    }

    public void onConsoleMessage(String message, int line, String source) {}
}

package android.webkit;

import app.anizero.mac.MacWebEngine;

public class WebStorage {
    private static final WebStorage INSTANCE = new WebStorage();

    public static WebStorage getInstance() {
        return INSTANCE;
    }

    public void deleteAllData() {
        MacWebEngine.Companion.clear();
    }
}

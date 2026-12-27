package android.content.res;

import android.graphics.drawable.Drawable;
import android.util.DisplayMetrics;
import app.anizero.mac.MacResources;
import java.io.InputStream;

/** The pictures and texts of the Android app, see MacResources. */
public class Resources {
    private static final Resources SYSTEM = new Resources();

    public static class NotFoundException extends RuntimeException {
        public NotFoundException() {}

        public NotFoundException(String message) {
            super(message);
        }
    }

    public final class Theme {
        public Resources getResources() {
            return Resources.this;
        }

        public void applyStyle(int id, boolean force) {}
    }

    public static Resources getSystem() {
        return SYSTEM;
    }

    public final Theme newTheme() {
        return new Theme();
    }

    public DisplayMetrics getDisplayMetrics() {
        return MacResources.INSTANCE.getDisplayMetrics();
    }

    public Configuration getConfiguration() {
        return MacResources.INSTANCE.getConfiguration();
    }

    public AssetManager getAssets() {
        return MacResources.INSTANCE.getAssets();
    }

    public String getString(int id) {
        return MacResources.INSTANCE.string(id);
    }

    public String getString(int id, Object... args) {
        return String.format(getString(id), args);
    }

    public String getQuantityString(int id, int count) {
        return MacResources.INSTANCE.plural(id, count);
    }

    public String getQuantityString(int id, int count, Object... args) {
        return String.format(getQuantityString(id, count), args);
    }

    public CharSequence getText(int id) {
        return getString(id);
    }

    public boolean getBoolean(int id) {
        return Boolean.parseBoolean(getString(id));
    }

    public XmlResourceParser getXml(int id) {
        return new XmlResourceParser(openRawResource(id));
    }

    public int getColor(int id) {
        return MacResources.INSTANCE.color(id);
    }

    public int getColor(int id, Theme theme) {
        return getColor(id);
    }

    public Drawable getDrawable(int id) {
        return MacResources.INSTANCE.drawable(id);
    }

    public Drawable getDrawable(int id, Theme theme) {
        return getDrawable(id);
    }

    public String getResourceEntryName(int id) {
        return MacResources.INSTANCE.name(id);
    }

    public InputStream openRawResource(int id) {
        return MacResources.INSTANCE.open(id);
    }

    public int getIdentifier(String name, String type, String pkg) {
        return MacResources.INSTANCE.id(name);
    }
}

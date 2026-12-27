package android.content.pm;

import android.graphics.drawable.Drawable;
import android.os.Bundle;

public class PackageItemInfo {
    public String name;
    public String packageName;
    public int labelRes;
    public CharSequence nonLocalizedLabel;
    public int icon;
    public Bundle metaData;

    public CharSequence loadLabel(PackageManager manager) {
        return nonLocalizedLabel != null ? nonLocalizedLabel : packageName;
    }

    /** Reads the picture of the package. */
    public java.util.function.Supplier<Drawable> iconLoader;

    public Drawable loadIcon(PackageManager manager) {
        return iconLoader == null ? null : iconLoader.get();
    }
}

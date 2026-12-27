package android.content.pm;

import android.content.Intent;
import java.util.Collections;
import java.util.List;

public class PackageManager {
    public static final int PERMISSION_GRANTED = 0;
    public static final int PERMISSION_DENIED = -1;
    public static final int GET_META_DATA = 0x80;
    public static final int GET_CONFIGURATIONS = 0x4000;
    public static final int GET_SIGNATURES = 0x40;
    public static final int GET_SIGNING_CERTIFICATES = 0x08000000;
    public static final int MATCH_DEFAULT_ONLY = 0x00010000;
    public static final String FEATURE_LEANBACK = "android.software.leanback";
    public static final String FEATURE_PICTURE_IN_PICTURE = "android.software.picture_in_picture";
    public static final String FEATURE_WEBVIEW = "android.software.webview";

    public static class NameNotFoundException extends Exception {
        public NameNotFoundException() {}

        public NameNotFoundException(String name) {
            super(name);
        }
    }

    public static final class PackageInfoFlags {
        private PackageInfoFlags() {}

        public static PackageInfoFlags of(long value) {
            return new PackageInfoFlags();
        }
    }

    public static final class ResolveInfoFlags {
        private ResolveInfoFlags() {}

        public static ResolveInfoFlags of(long value) {
            return new ResolveInfoFlags();
        }
    }

    public List<PackageInfo> getInstalledPackages(PackageInfoFlags flags) {
        return getInstalledPackages(0);
    }

    public ResolveInfo resolveActivity(Intent intent, ResolveInfoFlags flags) {
        return resolveActivity(intent, 0);
    }

    public PackageInfo getPackageArchiveInfo(String path, int flags) {
        return null;
    }

    public PackageInfo getPackageInfo(String name, int flags) throws NameNotFoundException {
        throw new NameNotFoundException(name);
    }

    public ApplicationInfo getApplicationInfo(String name, int flags) throws NameNotFoundException {
        throw new NameNotFoundException(name);
    }

    public List<PackageInfo> getInstalledPackages(int flags) {
        return Collections.emptyList();
    }

    public List<ApplicationInfo> getInstalledApplications(int flags) {
        return Collections.emptyList();
    }

    public List<ResolveInfo> queryIntentActivities(Intent intent, int flags) {
        return Collections.emptyList();
    }

    public ResolveInfo resolveActivity(Intent intent, int flags) {
        return null;
    }

    public Intent getLaunchIntentForPackage(String name) {
        return null;
    }

    public CharSequence getApplicationLabel(ApplicationInfo info) {
        return info.loadLabel(this);
    }

    public boolean hasSystemFeature(String name) {
        return false;
    }

    public boolean canRequestPackageInstalls() {
        return true;
    }
}

package android.content.pm;

public class PackageInfo {
    public String packageName;
    public String versionName;
    public int versionCode;
    public long firstInstallTime;
    public long lastUpdateTime;
    public ApplicationInfo applicationInfo;
    public Signature[] signatures;
    public SigningInfo signingInfo;
    public String[] requestedPermissions;
    public FeatureInfo[] reqFeatures;

    public long getLongVersionCode() {
        return versionCode;
    }

    public void setLongVersionCode(long code) {
        versionCode = (int) code;
    }
}

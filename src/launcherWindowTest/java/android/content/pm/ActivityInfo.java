package android.content.pm;

public class ActivityInfo {
    public static final int SCREEN_ORIENTATION_LANDSCAPE = 0;
    public ApplicationInfo applicationInfo;
    public int screenOrientation;
    public String packageName, processName;

    public ActivityInfo() {}

    public ActivityInfo(ActivityInfo i) {
        applicationInfo = i.applicationInfo;
        screenOrientation = i.screenOrientation;
        packageName = i.packageName;
        processName = i.processName;
    }
}

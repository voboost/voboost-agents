package com.qinggan.launcher.navigation;

/** Exact split-family controller seams consumed by the lowered-dock agent. */
public class NavigationBarController {
    private final Object mNavigationBar;

    public NavigationBarController(Object navigationBar) {
        mNavigationBar = navigationBar;
    }

    public void doScreenLift(int type) {}

    public void updateSelectedApp(String packageName, String activityName) {}

    public void updateTheme() {}

    public void release() {}
}

package ru.voboost.test.launcherclient;

import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.view.Display;
import android.view.View;
import android.widget.TextView;
import java.util.UUID;

/** Test-only client observations; never reads system_server state. */
public final class ProbeActivity extends Activity {
    private final String instance = UUID.randomUUID().toString();
    private TextView report;
    private int resumeCount;
    private int configChangeCount;
    private String event = "create";
    private String callbackLocales = "";
    private int callbackDensity;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        report = new TextView(this);
        report.setTextSize(12);
        report.setSingleLine(false);
        report.setContentDescription("launcher-client-report");
        setContentView(report);
        report.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View view, int l, int t, int r, int b,
                    int oldL, int oldT, int oldR, int oldB) {
                if (l != oldL || t != oldT || r != oldR || b != oldB) publish();
            }
        });
        publish();
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumeCount++;
        event = "resume";
        publish();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        configChangeCount++;
        event = "configuration";
        Configuration actual = getResources().getConfiguration();
        callbackDensity = actual.densityDpi;
        callbackLocales = actual.getLocales().toLanguageTags();
        publish();
        report.post(new Runnable() {
            @Override
            public void run() { publish(); }
        });
    }

    private void publish() {
        Configuration actual = getResources().getConfiguration();
        Display display = getWindowManager().getDefaultDisplay();
        Point size = new Point();
        display.getRealSize(size);
        Rect bounds = new Rect();
        String boundsSource;
        if (Build.VERSION.SDK_INT >= 30) {
            bounds.set(getWindowManager().getCurrentWindowMetrics().getBounds());
            boundsSource = "windowMetrics";
        } else {
            getWindow().getDecorView().getWindowVisibleDisplayFrame(bounds);
            boundsSource = "visibleDisplayFrame";
        }
        String value = "schema=launcher-client-v1"
                + "\npid=" + Process.myPid()
                + "\ninstance=" + instance
                + "\nresumeCount=" + resumeCount
                + "\nconfigChangeCount=" + configChangeCount
                + "\nevent=" + event
                + "\ndensityDpi=" + actual.densityDpi
                + "\norientation=" + actual.orientation
                + "\nlocales=" + actual.getLocales().toLanguageTags()
                + "\nscreenWidthDp=" + actual.screenWidthDp
                + "\nscreenHeightDp=" + actual.screenHeightDp
                + "\ndisplayId=" + display.getDisplayId()
                + "\ndisplayWidthPx=" + size.x
                + "\ndisplayHeightPx=" + size.y
                + "\nwindowBounds=" + bounds.left + "," + bounds.top + "," + bounds.right + "," + bounds.bottom
                + "\nwindowBoundsSource=" + boundsSource
                + "\nviewWidthPx=" + report.getWidth()
                + "\nviewHeightPx=" + report.getHeight()
                + "\ncallbackDensityDpi=" + callbackDensity
                + "\ncallbackLocales=" + callbackLocales;
        if (!value.contentEquals(report.getText())) report.setText(value);
    }
}

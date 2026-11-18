package ru.voboost.agents.launcher.apps;

import static org.junit.Assert.*;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.view.View;
import android.view.animation.AlphaAnimation;
import android.widget.TextView;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@LooperMode(LooperMode.Mode.PAUSED)
public final class LauncherAppsBindingAnimationTest {
    @Test
    public void managedRebindDoesNotCancelOwnerAnimatorOrCompleteItsListener() {
        View item = new View(RuntimeEnvironment.getApplication());
        View icon = new View(item.getContext());
        TextView name = new TextView(item.getContext());
        AtomicInteger cancellations = new AtomicInteger();
        AtomicInteger endings = new AtomicInteger();
        item.animate().alpha(.2f).setDuration(1000).setListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationCancel(Animator animation) {
                cancellations.incrementAndGet();
            }
            @Override public void onAnimationEnd(Animator animation) {
                endings.incrementAndGet();
            }
        }).start();
        new LauncherAppsAndroidBindingTarget(item, icon, name).resetRecycledState();
        assertEquals(0, cancellations.get());
        assertEquals(0, endings.get());
        // Prove the listener is installed and the animation remains owned by its caller.
        item.animate().cancel();
        assertEquals(1, cancellations.get());
        assertEquals(1, endings.get());
    }

    @Test
    public void managedRebindCannotEnterOwnerDetachedHolderCompletion() {
        View item = new View(RuntimeEnvironment.getApplication());
        View icon = new View(item.getContext());
        TextView name = new TextView(item.getContext());
        final IllegalArgumentException detached = new IllegalArgumentException(
                "Tmp detached view should be removed from RecyclerView before it can be recycled");
        item.animate().alpha(.2f).setDuration(1000).setListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                throw detached;
            }
        }).start();
        new LauncherAppsAndroidBindingTarget(item, icon, name).resetRecycledState();
        // The fake owner models the failing lifecycle callback, not a full RecyclerView.
        // Explicit owner cancellation proves this is a live Android animator callback.
        try {
            item.animate().cancel();
            fail("owner cancellation must dispatch its completion listener");
        } catch (IllegalArgumentException actual) {
            assertSame(detached, actual);
        }
    }

    @Test
    public void managedRebindPreservesOwnerTransformsAndLegacyAnimation() {
        View item = new View(RuntimeEnvironment.getApplication());
        View icon = new View(item.getContext());
        TextView name = new TextView(item.getContext());
        View[] views = {item, icon, name};
        for (View view : views) {
            view.setAlpha(.3f);
            view.setRotation(15f);
            view.setScaleX(.7f);
            view.setScaleY(.8f);
            view.setTranslationX(12f);
            view.setTranslationY(13f);
            view.setAnimation(new AlphaAnimation(.1f, .9f));
        }
        android.view.animation.Animation[] animations = {
            item.getAnimation(), icon.getAnimation(), name.getAnimation()
        };
        new LauncherAppsAndroidBindingTarget(item, icon, name).resetRecycledState();
        for (int i = 0; i < views.length; i++) {
            View view = views[i];
            assertEquals(.3f, view.getAlpha(), 0f);
            assertEquals(15f, view.getRotation(), 0f);
            assertEquals(.7f, view.getScaleX(), 0f);
            assertEquals(.8f, view.getScaleY(), 0f);
            assertEquals(12f, view.getTranslationX(), 0f);
            assertEquals(13f, view.getTranslationY(), 0f);
            assertSame(animations[i], view.getAnimation());
        }
    }
}

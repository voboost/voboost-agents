package com.qinggan.app.launcher;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;

import android.content.Context;
import android.content.Intent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import com.qinggan.app.launcher.activity.MainActivity;
import com.qinggan.app.launcher.fragment.HomeCardFragment;
import com.qinggan.launcher.base.utils.AppLauncher;
import com.qinggan.mainlauncher.widget.CardContainer;
import com.qinggan.utils.ScreenLiftUtils;

import org.junit.Test;

/** Pins the direct reflection surface used by launcher-home-yandex-pair. */
public class HomeYandexPairCapabilityFixtureTest {
    @Test
    public void liveHomeHooksAndFieldsHaveExactDescriptors() throws Exception {
        assertMethod(
                HomeCardFragment.class,
                "onCreateView",
                View.class,
                Modifier.PUBLIC,
                LayoutInflater.class,
                ViewGroup.class,
                android.os.Bundle.class);
        assertMethod(HomeCardFragment.class, "changeAccount", void.class, Modifier.PUBLIC);
        assertMethod(HomeCardFragment.class, "updateTheme", void.class, Modifier.PUBLIC);
        assertMethod(HomeCardFragment.class, "onLocaleChanged", void.class, Modifier.PUBLIC);
        assertMethod(
                HomeCardFragment.class,
                "doScreenLift",
                void.class,
                Modifier.PUBLIC,
                int.class);
        assertMethod(
                HomeCardFragment.class,
                "startCardEdit",
                void.class,
                Modifier.PRIVATE,
                CardContainer.class);
        assertMethod(HomeCardFragment.class, "endCardEdit", void.class, Modifier.PRIVATE);
        assertMethod(HomeCardFragment.class, "onDestroyView", void.class, Modifier.PUBLIC);
        assertMethod(MainActivity.class, "onResume", void.class, Modifier.PROTECTED);
        assertMethod(
                AppLauncher.class,
                "startApp",
                void.class,
                Modifier.PUBLIC | Modifier.STATIC,
                Context.class,
                Intent.class,
                int.class);
        assertMethod(
                ScreenLiftUtils.class,
                "getScreenLiftState",
                int.class,
                Modifier.PUBLIC | Modifier.STATIC);

        assertField(HomeCardFragment.class, "mRootView", View.class);
        assertField(HomeCardFragment.class, "mScreenUpCardContainers", List.class);
        assertField(HomeCardFragment.class, "mEditMode", boolean.class);
        assertField(MainActivity.class, "mHomeCardFragment", HomeCardFragment.class);
        assertTrue(ViewGroup.class.isAssignableFrom(CardContainer.class));
    }

    private static void assertMethod(
            Class<?> owner,
            String name,
            Class<?> returnType,
            int modifiers,
            Class<?>... parameters)
            throws Exception {
        Method method = owner.getDeclaredMethod(name, parameters);
        assertEquals(returnType, method.getReturnType());
        assertEquals(modifiers, method.getModifiers() & modifiers);
    }

    private static void assertField(Class<?> owner, String name, Class<?> type) throws Exception {
        Field field = owner.getDeclaredField(name);
        assertEquals(type, field.getType());
        assertTrue(Modifier.isPrivate(field.getModifiers()));
    }
}

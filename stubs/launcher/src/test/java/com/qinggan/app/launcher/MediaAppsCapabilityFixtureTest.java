package com.qinggan.app.launcher;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import android.content.Context;
import android.content.Intent;

import com.qingang.asgard.media.general.src.MediaResEnum;
import com.qingang.asgard.media.general.src.SrcMediaActivity;
import com.qinggan.audiopolicy.AudioPolicyInfo;
import com.qinggan.media.helper.AudioPolicyHelper;
import com.qinggan.media.helper.MediaEnum;
import com.qinggan.media.helper.app.MediaJumpUtils;

import org.junit.Test;

public class MediaAppsCapabilityFixtureTest {
    @Test
    public void privateAndOverloadedOemHooksKeepExactDescriptors() throws Exception {
        Method startIntent =
                MediaJumpUtils.class.getDeclaredMethod("getStartIntent", MediaEnum.class);
        Method starApp =
                MediaJumpUtils.class.getDeclaredMethod(
                        "starApp", Context.class, Intent.class, int.class);
        Method focus =
                AudioPolicyHelper.class.getDeclaredMethod(
                        "isMediaFocus", MediaEnum.class, AudioPolicyInfo.class);
        Method open = SrcMediaActivity.class.getDeclaredMethod("openPage", MediaResEnum.class);

        assertTrue(Modifier.isPrivate(startIntent.getModifiers()));
        assertTrue(Modifier.isStatic(startIntent.getModifiers()));
        assertTrue(Modifier.isPrivate(starApp.getModifiers()));
        assertEquals(int.class, starApp.getParameterTypes()[2]);
        assertTrue(Modifier.isStatic(focus.getModifiers()));
        assertTrue(Modifier.isPrivate(open.getModifiers()));
    }
}

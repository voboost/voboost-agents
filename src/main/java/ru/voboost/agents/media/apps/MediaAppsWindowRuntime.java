package ru.voboost.agents.media.apps;

import java.lang.reflect.Field;
import java.util.List;

import ru.voboost.agents.*;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;

/** Physical media-apps projection inside {@code com.qinggan.media}. */
public final class MediaAppsWindowRuntime extends MediaAppsRuntimeBase {
    private static final String HOST = "com.qinggan.media";
    private static final String ACTIVITY = "com.qingang.asgard.media.general.src.SrcMediaActivity";
    private static final String ADAPTER = "com.qingang.asgard.media.general.src.MediaSrcAdapter";
    private static final String HOLDER = ADAPTER + "$MediaSrcHolder";
    private static final String BEAN = "com.qingang.asgard.media.general.src.SrcMediaBean";
    private static final String RESOURCE_ENUM = "com.qingang.asgard.media.general.src.MediaResEnum";
    private static final String MEDIA_ENUM = "com.qinggan.media.helper.MediaEnum";
    private static final String AUDIO_POLICY = "com.qinggan.media.helper.AudioPolicyHelper";
    private static final String AUDIO_POLICY_INFO = "com.qinggan.audiopolicy.AudioPolicyInfo";
    private static final String MEDIA_JUMP = "com.qinggan.media.helper.app.MediaJumpUtils";

    MediaAppsWindowRuntime() {
        super(MediaAppsAgent.AGENT_ID, HOST);
    }

    @Override
    Profile detectProfile(ClassLoader loader) {
        if (!classPresent(loader, ACTIVITY)
                || !classPresent(loader, ADAPTER)
                || !classPresent(loader, RESOURCE_ENUM)) {
            return null;
        }
        try {
            Class<?> type = Class.forName(RESOURCE_ENUM, false, loader);
            Field rds = type.getDeclaredField("RSD");
            return rds == null ? WindowProfile.A9 : WindowProfile.A11;
        } catch (NoSuchFieldException absentOnA9) {
            return WindowProfile.A9;
        } catch (Throwable failure) {
            return null;
        }
    }

    @Override
    void installProfileHooks(Profile detected) throws Throwable {
        classRequired(MEDIA_JUMP)
                .getDeclaredMethod(
                        "openMediaPageByPackage",
                        classRequired("android.content.Context"),
                        int.class,
                        String.class);
        final RowFactory rows =
                new RowFactory() {
                    @Override
                    public Object create(MediaAppsAppCatalog.Entry entry) throws Throwable {
                        return createBeanRow(BEAN, RESOURCE_ENUM, "WECAR_MEDIA");
                    }
                };
        installRequired(
                method(ADAPTER, "fillData", "java.util.List"),
                fillDataHook(rows),
                "qgmedia-source-fill");
        installRequired(
                method(HOLDER, "bindView", int.class),
                binderHook("srcMediaBean", "binding", "tvName", "ivMain"),
                "qgmedia-source-bind");
        installRequired(
                method(HOLDER, "onClick", "android.view.View"),
                exactRowClickHook("srcMediaBean", false),
                "qgmedia-source-click");
        installRequired(method(ACTIVITY, "closeSrc"), hardwareCloseHook(), "qgmedia-source-close");
        installRequired(
                method(ACTIVITY, "openPage", RESOURCE_ENUM),
                resourceBridgeOpenHook(),
                "qgmedia-source-open");
        installRequired(
                method(AUDIO_POLICY, "isMediaFocus", MEDIA_ENUM, AUDIO_POLICY_INFO),
                mediaFocusHook(),
                "qgmedia-media-focus");
    }

    private HookMethod hardwareCloseHook() {
        return new HookMethod() {
            @Override
            protected void before(HookParam param) {
                try {
                    Object rawList = readField(param.thiz(), "list");
                    Object adapter = readField(param.thiz(), "mediaSrcAdapter");
                    if (!(rawList instanceof List) || adapter == null) return;
                    Object indexValue = invokeRequired(adapter, "getIndex");
                    if (!(indexValue instanceof Integer)) return;
                    int index = ((Integer) indexValue).intValue();
                    List<?> list = (List<?>) rawList;
                    if (index < 0 || index >= list.size()) return;
                    MediaAppsAppCatalog.Entry entry = rowRegistry.find(list.get(index));
                    if (entry == null) return;
                    AgentDiagnostics.debug(
                            MediaAppsAgent.AGENT_ID,
                            "hardware-confirm",
                            "intercepted",
                            "package",
                            entry.packageName(),
                            "index",
                            index);
                    activateAndLaunch(entry, androidContext);
                    invokeRequired(param.thiz(), "finish");
                    param.setResult(null);
                } catch (Throwable failure) {
                    callbackError("qgmedia-hardware-close", failure);
                }
            }
        };
    }

    private HookMethod resourceBridgeOpenHook() {
        return new HookMethod() {
            @Override
            protected void before(HookParam param) {
                try {
                    MediaAppsAppCatalog.Entry selected = bridge.selected();
                    if (selected == null) return;
                    Object resourceEnum = param.arg(0);
                    Object mediaEnum = readField(resourceEnum, "mediaEnum");
                    if (!bridge.matches(mediaEnum)) return;
                    AgentDiagnostics.debug(
                            MediaAppsAgent.AGENT_ID,
                            "resource.open",
                            "intercepted",
                            "package",
                            selected.packageName());
                    activateAndLaunch(selected, androidContext);
                    param.setResult(null);
                } catch (Throwable failure) {
                    callbackError("qgmedia-resource-open", failure);
                }
            }
        };
    }

    private enum WindowProfile implements Profile {
        A9("source-window-v1"),
        A11("source-window-v2");

        private final String name;

        WindowProfile(String name) {
            this.name = name;
        }

        @Override
        public String family() {
            return name;
        }
    }
}

package ru.voboost.agents.media.apps;

import ru.voboost.agents.*;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;

/** Physical media-apps projection inside {@code com.qinggan.app.launcher}. */
public final class MediaAppsSourceRuntime extends MediaAppsRuntimeBase {
    private static final String HOST = "com.qinggan.app.launcher";
    private static final String MEDIA_ENUM = "com.qinggan.media.helper.MediaEnum";
    private static final String AUDIO_POLICY = "com.qinggan.media.helper.AudioPolicyHelper";
    private static final String AUDIO_POLICY_INFO = "com.qinggan.audiopolicy.AudioPolicyInfo";
    private static final String MEDIA_JUMP = "com.qinggan.media.helper.app.MediaJumpUtils";
    private static final String MEDIA_BEAN = "com.pateo.voyah.mediaCard.home.inter.MediaBeanInter";

    MediaAppsSourceRuntime() {
        super(MediaAppsAgent.AGENT_ID, HOST);
    }

    @Override
    Profile detectProfile(ClassLoader loader) {
        if (classPresent(loader, A9.BIG_VIEW) && classPresent(loader, A9.TAB_ADAPTER)) {
            return classPresent(loader, A9.HOME_ACTIVITY) ? A9.WITH_PICKER : A9.TABS_ONLY;
        }
        if (classPresent(loader, A11.BIG_VIEW) && classPresent(loader, A11.TAB_ADAPTER)) {
            return A11.INSTANCE;
        }
        return null;
    }

    @Override
    void installProfileHooks(Profile detected) throws Throwable {
        LauncherProfile launcher = (LauncherProfile) detected;
        classRequired(MEDIA_JUMP)
                .getDeclaredMethod(
                        "openMediaPageByPackage",
                        classRequired("android.content.Context"),
                        int.class,
                        String.class);
        final RowFactory tabRows =
                new RowFactory() {
                    @Override
                    public Object create(MediaAppsAppCatalog.Entry entry) throws Throwable {
                        return createProxyRow(
                                MEDIA_BEAN, ((LauncherProfile) profile).tabEnumClass, "WE_CAR");
                    }
                };
        installRequired(
                method(launcher.tabAdapter, "fillData", "java.util.List"),
                fillDataHook(tabRows),
                "launcher-media-tab-fill");
        installRequired(
                method(launcher.tabHolder, "bindView", int.class),
                binderHook("mediaBean", null, "tvName", "ivIcon"),
                "launcher-media-tab-bind");
        installRequired(
                method(launcher.bigView, "onItemClick", MEDIA_BEAN),
                exactRowClickHook(null, false),
                "launcher-media-tab-click");
        installRequired(
                method(launcher.bigView, "openMediaPage"),
                currentBridgeOpenHook(),
                "launcher-media-open-page");

        if (launcher.homeActivity != null) {
            final RowFactory pickerRows =
                    new RowFactory() {
                        @Override
                        public Object create(MediaAppsAppCatalog.Entry entry) throws Throwable {
                            return createBeanRow(A9.HOME_BEAN, A9.HOME_ENUM, "WE_CAR");
                        }
                    };
            installRequired(
                    method(A9.HOME_ADAPTER, "fillData", "java.util.List"),
                    fillDataHook(pickerRows),
                    "launcher-media-picker-fill");
            installRequired(
                    method(A9.HOME_HOLDER, "bindView", int.class),
                    binderHook("srcMediaBean", "binding", "tvName", "ivMain"),
                    "launcher-media-picker-bind");
            installRequired(
                    method(A9.HOME_ACTIVITY, "play", A9.HOME_BEAN),
                    exactRowClickHook(null, true),
                    "launcher-media-picker-click");
        }

        installRequired(
                method(MEDIA_JUMP, "getStartIntent", MEDIA_ENUM),
                startIntentHook(),
                "launcher-media-start-intent");
        installRequired(
                method(AUDIO_POLICY, "isMediaFocus", MEDIA_ENUM, AUDIO_POLICY_INFO),
                mediaFocusHook(),
                "launcher-media-focus");
    }

    private HookMethod currentBridgeOpenHook() {
        return new HookMethod() {
            @Override
            protected void before(HookParam param) {
                try {
                    MediaAppsAppCatalog.Entry selected = bridge.selected();
                    if (selected == null) return;
                    Object helper = readField(param.thiz(), "mediaInfoHelper");
                    Object current = invokeRequired(helper, "getCurMediaEnum");
                    if (!bridge.matches(current)) return;
                    AgentDiagnostics.debug(
                            MediaAppsAgent.AGENT_ID,
                            "launcher-current-media.open",
                            "intercepted",
                            "package",
                            selected.packageName());
                    Class<?> jump = classRequired(MEDIA_JUMP);
                    java.lang.reflect.Method open =
                            jump.getDeclaredMethod(
                                    "openMediaPageByPackage",
                                    classRequired("android.content.Context"),
                                    int.class,
                                    String.class);
                    open.setAccessible(true);
                    open.invoke(
                            null,
                            androidContext.getApplicationContext(),
                            Integer.valueOf(0),
                            selected.packageName());
                    param.setResult(null);
                } catch (Throwable failure) {
                    callbackError("launcher-current-open", failure);
                }
            }
        };
    }

    private static final class LauncherProfile implements Profile {
        final String name;
        final String bigView;
        final String tabAdapter;
        final String tabHolder;
        final String tabEnumClass;
        final String homeActivity;

        LauncherProfile(
                String name,
                String bigView,
                String tabAdapter,
                String tabHolder,
                String tabEnumClass,
                String homeActivity) {
            this.name = name;
            this.bigView = bigView;
            this.tabAdapter = tabAdapter;
            this.tabHolder = tabHolder;
            this.tabEnumClass = tabEnumClass;
            this.homeActivity = homeActivity;
        }

        @Override
        public String family() {
            return name;
        }
    }

    private static final class A9 {
        static final String BIG_VIEW = "com.pateo.voyah.mediaCard.home.h97c.BigMediaView97cV1";
        static final String TAB_ADAPTER =
                "com.pateo.voyah.mediaCard.home.view.mediaTab.MediaTabAdapterV1";
        static final String TAB_HOLDER = TAB_ADAPTER + "$MediaTabHolder";
        static final String TAB_ENUM = "com.pateo.voyah.mediaCard.home.enums.MediaResEnum";
        static final String HOME_ACTIVITY =
                "com.pateo.voyah.mediaCard.home.activity.HomeSrcMediaActivity";
        static final String HOME_ADAPTER =
                "com.pateo.voyah.mediaCard.home.activity.MediaSrcAdapter";
        static final String HOME_HOLDER = HOME_ADAPTER + "$MediaSrcHolder";
        static final String HOME_BEAN = "com.pateo.voyah.mediaCard.bean.SrcMediaBean";
        static final String HOME_ENUM = "com.pateo.voyah.mediaCard.home.enums.MediaResEnum";
        static final LauncherProfile WITH_PICKER =
                new LauncherProfile(
                        "media-card-v1-picker",
                        BIG_VIEW,
                        TAB_ADAPTER,
                        TAB_HOLDER,
                        TAB_ENUM,
                        HOME_ACTIVITY);
        static final LauncherProfile TABS_ONLY =
                new LauncherProfile(
                        "media-card-v1-tabs", BIG_VIEW, TAB_ADAPTER, TAB_HOLDER, TAB_ENUM, null);
    }

    private static final class A11 {
        static final String BIG_VIEW = "com.pateo.voyah.mediaCard.home.h97cV2.BigMediaView97cV2";
        static final String TAB_ADAPTER =
                "com.pateo.voyah.mediaCard.home.view.mediaTab97c.MediaTabAdapter97c";
        static final String TAB_HOLDER = TAB_ADAPTER + "$MediaTabHolder";
        static final String TAB_ENUM = "com.pateo.voyah.mediaCard.home.enums.MediaResEnum97C";
        static final LauncherProfile INSTANCE =
                new LauncherProfile(
                        "media-card-v2-tabs", BIG_VIEW, TAB_ADAPTER, TAB_HOLDER, TAB_ENUM, null);
    }
}

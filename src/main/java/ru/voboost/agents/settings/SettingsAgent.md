# Voboost settings tab

Agent: settings
Status: stable
Target process: com.qinggan.app.setting

## Compatibility

chip = 8155 | nxp
vehicle = free | dreamer
android = 9 | 11
powertrain = ev | hybrid
market = china | global

## Purpose

The agent declares the content of the Voboost tab in the stock Settings application: the Voboost startup mode (none/hidden/interface), and one checkbox per cataloged agent grouped into English localization, Russian localization, vehicle, interface, unstable, Media and System sections. All host-UI work — hooking the OEM menu, cloning the tab button, composing OEM widgets — is done by the `ui-qinggan` executor agent.

## Functionality

The tab is published through the UI ABI (`ctx.ui().show("settings","voboost").position(10).panel(...)`); each confirmed state change re-publishes the tab as an upsert of the same `(owner, surface, tab)` mount. Until the first confirmed projection arrives, the agent publishes no tab rather than one built from defaults.

Checkbox descriptions come only from the localized catalog metadata. Runtime observations, including cluster delivery or readiness, do not replace or extend those descriptions.

User input routes into the daemon mutation contracts (`radio voboost-startup`, `checkbox <agent-id>:<bool>`). Confirmed state returns through the settings projection bus: the agent subscribes before reading the latest snapshot, so no confirmed change between subscribe and publish is lost.

The visible startup options are Normal, Hidden, and Do not start (`interface`, `hidden`, `none` on the wire). Descriptions explain Voboost as one product. Do not start recovery uses a computer and `voboost-installer`. Confirmed projection and mutation terminal updates share one queued main-thread refresh; it reads the latest state, retains same-revision error/status changes, and is canceled on executor close. A config notification alone does not duplicate publication or confirm an OEM locale change. Settings radio widths are individually measured in source-owned pixels; the functional uninstall description stays to the right of the Button throughout confirmation, submission, failure and accepted removal. Busy state uses the existing indicator; failed delivery uses the transient OEM notification. Theme bindings retain their own metadata independently of section motion. Closing the host captures exact button and OEM margin ownership until queued removal completes; replacement publications and external margin edits remain untouched.

Compatible confirmed publications update the existing OEM controls and their listeners. The executor observes Android configuration changes and `ACTION_LOCALE_CHANGED`, coalesces them on its main thread, and refreshes Voboost copy from the current system locale. Simplified Chinese selects Chinese; every other locale uses English until a separately admitted Russian capability is available. The agent does not persist or mutate a language override. A changed panel structure is recomposed; retired publications and detached views fence deferred work.

Described Settings radios use the existing components power-mode demo role: zero external row bottom margin, retaining the intrinsic description gap. Bare Radio rows keep the generic section margin. This removes the duplicated gap in the first version section; the target OEM Voice layout remains a separate raster reference.

After version and startup, English localization contains `i18n-en` and `keyboard-en`; Russian localization contains `i18n-ru`, `keyboard-ru`, and `font-cyrillic`. Each header checkbox enables or disables all registered agents in its section through ordinary user mutations. The header is checked while any child is enabled, including the latest local user choice; unchecked sections collapse through the existing section animation. Fresh installations show both sections unchecked and collapsed. Saved enabled agents expand their section. The header is disabled while a child operation is in flight; failures use the existing notification and do not roll back the checkbox. These controls do not choose the system language; the stock Settings page retains that responsibility.

A new keyboard enable immediately excludes its catalog-defined alternative in the local presentation, including during delivery or after a delivery failure. Once durably saved, that choice also supersedes older unsaved conflicting input. Owner readback confirms the disabled neighbor. Newer local input keeps its own request fence; a late receipt or older read cannot restore the previous value. This follows only the catalog `disables` relation, so localization agents remain independent.

## Implementation details

Customer logic stays in `SettingsPanelModel` / `SettingsMenuPolicy` / `SettingsMutationPolicy` / `SettingsPanelSpec`; hooking and widget composition live in the executor. The panel is built only from the confirmed `{@link SettingsPanelModel}`; `SettingsPanelSpec` emits startup, English localization, Russian localization, vehicle, interface, and unstable sections with one checkbox per row. Localization is a presentation partition; catalog categories remain unchanged. Empty sections are omitted, and absent agents never create placeholder controls.

Stop unsubscribes the projection and system-language listeners and closes the UI registration; a start while the previous cleanup has not completed is rejected with `settings-cleanup-pending`.

The Qinggan executor resolves radio text selectors through the active OEM skin drawable API. Actions use the same `btn_common_selector` background and `btn_text_common_selector` scalar text color as the native factory-reset action. Section hints use `theme_80_title`. Theme changes retain independent background, text and slider bindings on each existing view. `./gradlew verifySettingsSkinColors` verifies these resource paths, state propagation and OEM widget delegation on API28/API30; its sentinel palette is test data, not a claim about unavailable OEM light-skin RGB values. No screenshot comparison is required by this gate.

The owner repairs restored conflicting keyboard choices using only the active signed catalog. A later proven field stamp wins; equal or missing order disables both. This derived repair changes no user revision, input stamp or origin watermark and cannot enable an agent. Runtime document publication observes the changed choices independently of user revision.

Media appears directly above System, and System directly above Uninstall. Media contains media-apps, media-popup-external-apps, steering-media-app-switcher and steering-media-session; vehicle-lighting-rhythm-external-media joins that section only when supplied by the confirmed profile. System contains settings-engineering-menu and login-activation-skip. Phone remains in Interface. Both new headers use the same group checkbox and pending mutation handling as localization. Moving a row does not change its confirmed enabled value, catalog category or agent identity. Empty sections are omitted.

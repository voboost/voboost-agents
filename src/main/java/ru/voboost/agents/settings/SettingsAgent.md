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

The agent declares the content of the Voboost tab in the stock Settings application: the Voboost startup mode (none/hidden/interface), and one checkbox per cataloged agent grouped into English localization, Russian localization, Vehicle, Interface, Cluster, Unstable, Media and System sections. All host-UI work — hooking the OEM menu, cloning the tab button, composing OEM widgets — is done by the `ui-qinggan` executor agent.

## Functionality

The tab is published through the UI ABI (`ctx.ui().show("settings","voboost").position(10).panel(...)`); each confirmed state change re-publishes the tab as an upsert of the same `(owner, surface, tab)` mount. Until the first confirmed projection arrives, the agent publishes no tab rather than one built from defaults.

Checkbox descriptions come only from the localized catalog metadata. Runtime observations, including cluster delivery or readiness, do not replace or extend those descriptions.

User input routes into the daemon mutation contracts (`radio voboost-startup`, `checkbox <agent-id>:<bool>`, `group groups/<group-id>:<bool>`). Confirmed state returns through the settings projection bus: the agent subscribes before reading the latest snapshot, so no confirmed change between subscribe and publish is lost.

The visible startup options are Normal, Hidden, and Do not start (`interface`, `hidden`, `none` on the wire). Descriptions explain Voboost as one product. Do not start recovery uses a computer and `voboost-installer`. Confirmed projection and mutation terminal updates share one queued main-thread refresh; it reads the latest state, retains same-revision error/status changes, and is canceled on executor close. A config notification alone does not duplicate publication or confirm an OEM locale change. Settings radio widths are individually measured in source-owned pixels; the functional uninstall description stays to the right of the Button throughout confirmation, submission, failure and accepted removal. Busy state uses the existing indicator; failed delivery uses the transient OEM notification. Theme bindings retain their own metadata independently of section motion. Closing the host captures exact button and OEM margin ownership until queued removal completes; replacement publications and external margin edits remain untouched.

Compatible confirmed publications update the existing OEM controls and their listeners. The executor observes Android configuration changes and `ACTION_LOCALE_CHANGED`, coalesces them on its main thread, and refreshes Voboost copy from the current system locale. Simplified Chinese selects Chinese; every other locale uses English until a separately admitted Russian capability is available. The agent does not persist or mutate a language override. A changed panel structure is recomposed; retired publications and detached views fence deferred work.

The startup hint sits beside the radio choices. A radio with a side hint uses the same row bottom margin as a radio without a hint. A hint placed below the radio supplies its own bottom spacing.

After version and startup, English localization contains `i18n-en` and `keyboard-en`. Russian localization contains `i18n-ru`, `keyboard-ru`, and `font-cyrillic`. Each agent section has a separate switch. On a fresh install the sections are off and collapsed, and each agent keeps its catalog default. Switching a section off saves one group preference and stops the agents it controls. Switching the section back on activates only the agents whose individual preferences are on. The switch reflects the user's input immediately and is disabled until the save completes. A delivery error shows a notification while keeping the last selected value in the current view. The system language is selected on the stock Settings page.

A new keyboard enable immediately excludes its catalog-defined alternative in the local presentation, including during delivery or after a delivery failure. Once durably saved, that choice also supersedes older unsaved conflicting input. Owner readback confirms the disabled neighbor. Newer local input keeps its own request fence; a late receipt or older read cannot restore the previous value. This follows only the catalog `disables` relation, so localization agents remain independent.

## Implementation details

Settings panel logic stays in `SettingsPanelModel` / `SettingsMenuPolicy` / `SettingsMutationPolicy` / `SettingsPanelSpec`; hooking and widget composition live in the executor. The panel is built only from the confirmed `{@link SettingsPanelModel}`; `SettingsPanelSpec` emits startup, English localization, Russian localization, vehicle, interface, cluster, unstable, media, and system sections with one checkbox per row. Localization is a presentation partition; catalog categories remain unchanged. Cluster follows Interface and contains the cluster theme agents supplied by the catalog. Empty sections are omitted, and absent agents never create placeholder controls.

Stop unsubscribes the projection and system-language listeners and closes the UI registration; a start while the previous cleanup has not completed is rejected with `settings-cleanup-pending`.

The Qinggan executor resolves radio text selectors through the active OEM skin drawable API. Actions use the same `btn_common_selector` background and `btn_text_common_selector` scalar text color as the native factory-reset action. Section hints use `theme_80_title`. Theme changes retain independent background, text and slider bindings on each existing view. `./gradlew verifySettingsSkinColors` verifies these resource paths, state propagation and OEM widget delegation on API28/API30; its sentinel palette is test data, not a claim about unavailable OEM light-skin RGB values. No screenshot comparison is required by this gate.

The daemon resolves incompatible effective choices using the active signed catalog. When two selected keyboards would otherwise run together, it uses their individual choice revisions to decide which can start. Equal revisions stop both. Changing a section never rewrites either choice, and a keyboard in a closed section does not compete for activation.

Media appears directly above System, and System directly above Uninstall. Media contains media-apps, media-popup-external-apps, steering-media-app-switcher and steering-media-session. Vehicle-lighting-rhythm-external-media joins Media when the confirmed profile includes it. System contains settings-engineering-menu and login-activation-skip. Phone belongs to Interface. Empty sections are omitted.

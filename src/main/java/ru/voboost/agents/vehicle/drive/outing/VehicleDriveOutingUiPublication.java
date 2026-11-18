package ru.voboost.agents.vehicle.drive.outing;

import java.util.Collections;
import java.util.Set;
import java.util.function.BiConsumer;

import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.ui.AgentUi;
import ru.voboost.ui.ButtonSpec;
import ru.voboost.ui.Events;
import ru.voboost.ui.Lang;
import ru.voboost.ui.Mount;
import ru.voboost.ui.Registration;
import ru.voboost.ui.State;

/**
 * Case 2 UI publication of the outing customer: one SCREEN Mount (payload
 * button in the VehicleSetting Drv tip row, gated on
 * {@code drive-mode==outing}), opening the policy panel fullscreen. Radio
 * changes made in the screen arrive through {@link Events}; each event
 * submits exactly its own axis as a canonical daemon option mutation and
 * shows the changed value as a LOCAL DRAFT only (review-tail A3): the
 * effective runtime policy changes solely through the confirmed daemon
 * snapshot applied by the runtime's onConfigChanged, which also
 * re-publishes this mount (including language). An emit failure rolls the
 * draft back to the confirmed revision immediately.
 */
public final class VehicleDriveOutingUiPublication {

    static final String SURFACE = "vehiclesetting";
    static final String TAB = "drv";
    static final String ANCHOR = "drive_mode_tip_container";
    static final String CONDITION = "drive-mode==outing";

    /** Public for the cross-package JVM test of the published mount. */
    public static final String BUTTON_KEY = "outing-config";

    private static final String TAG = VehicleDriveOutingAgent.AGENT_ID;

    private static final Set<String> EXIT_KEY_SET =
            Collections.singleton(VehicleDriveOutingEditorPanel.EXIT_TARGET_KEY);

    private VehicleDriveOutingUiPublication() {}

    /**
     * Publishes the outing anchor mount and wires the editor events. The
     * returned Registration closes the mount and every editor subscription.
     * The panel renders the CONFIRMED policy plus optional per-axis drafts
     * (values submitted but not yet confirmed by the daemon snapshot);
     * {@code submitter} receives exactly (changedKey, newValue) per event
     * (invalid editor values are ignored fail-closed by the config withers
     * before any submission).
     */
    public static Registration publish(
            AgentUi ui,
            VehicleDriveOutingPolicyConfig policy,
            final BiConsumer<String, String> submitter) {
        return publish(ui, policy, submitter, null);
    }

    static Registration publish(
            AgentUi ui,
            VehicleDriveOutingPolicyConfig policy,
            final BiConsumer<String, String> submitter,
            final java.util.function.BooleanSupplier active) {
        if (ui == null || submitter == null) {
            throw new IllegalArgumentException("outing-ui-publication-input-required");
        }
        final java.util.List<Registration> wiring = new java.util.ArrayList<>();
        final VehicleDriveOutingPolicyConfig[] confirmed = new VehicleDriveOutingPolicyConfig[1];
        confirmed[0] = policy == null ? VehicleDriveOutingPolicyConfig.original() : policy;
        final java.util.Map<String, String> drafts = new java.util.HashMap<>();
        final Registration[] mount = new Registration[1];
        // Epoch fence: every consumer captured before close consults this
        // flag before drafting or republishing, so a publication that was
        // closed cannot resurrect itself or replace a newer mount.
        final boolean[] closed = {false};
        mount[0] = screenMount(ui, confirmed[0], drafts);
        wiring.add(
                editorSubscription(
                        ui,
                        VehicleDriveOutingEditorPanel.EXIT_TARGET_KEY,
                        confirmed,
                        drafts,
                        closed,
                        mount,
                        submitter));
        wiring.add(
                editorSubscription(
                        ui,
                        VehicleDriveOutingEditorPanel.ABOVE_SPEED_KEY,
                        confirmed,
                        drafts,
                        closed,
                        mount,
                        submitter));
        wiring.add(
                ui.on(
                        TAG,
                        VehicleDriveOutingEditorPanel.SAVE_KEY,
                        new java.util.function.Consumer<String>() {
                            @Override
                            public void accept(String value) {
                                if (!"click".equals(value)) return;
                                synchronized (confirmed) {
                                    if (closed[0]) return;
                                    // A config acknowledgement may replace this publication
                                    // during the first submission. The accepted Save owns its
                                    // snapshot; only actual runtime stop fences its continuation.
                                    java.util.Map<String, String> saved =
                                            new java.util.HashMap<>(drafts);
                                    for (String key :
                                            new String[] {
                                                VehicleDriveOutingEditorPanel.EXIT_TARGET_KEY,
                                                VehicleDriveOutingEditorPanel.ABOVE_SPEED_KEY
                                            }) {
                                        if (active == null ? closed[0] : !active.getAsBoolean())
                                            return;
                                        String draft = saved.get(key);
                                        if (draft != null) {
                                            try {
                                                submitter.accept(key, draft);
                                            } catch (Throwable failure) {
                                                ru.voboost.agents.AgentContractFailures
                                                        .rethrowIfFatal(failure);
                                                AgentDiagnostics.error(
                                                        TAG,
                                                        "outing.ui.save",
                                                        "submit-failed",
                                                        "key",
                                                        key,
                                                        "exception",
                                                        AgentDiagnostics.failureClass(failure));
                                                if (active == null
                                                        ? !closed[0]
                                                        : active.getAsBoolean()) {
                                                    Events.get()
                                                            .emit(
                                                                    "ui-qinggan",
                                                                    "toast",
                                                                    Lang.of(
                                                                                    "ru",
                                                                                            "Не удалось"
                                                                                                + " сохранить"
                                                                                                + " изменение."
                                                                                                + " Попробуйте"
                                                                                                + " ещё раз.",
                                                                                    "en",
                                                                                            "Could"
                                                                                                + " not save"
                                                                                                + " the change."
                                                                                                + " Try again.",
                                                                                    "zh",
                                                                                            "无法保存更改，请重试。")
                                                                            .resolve(
                                                                                    confirmed[0]
                                                                                            .voboostLanguage));
                                                }
                                                if (closed[0]) return;
                                                drafts.clear();
                                                Registration previous = mount[0];
                                                mount[0] = screenMount(ui, confirmed[0], drafts);
                                                previous.close();
                                                return;
                                            }
                                        }
                                    }
                                    drafts.clear();
                                }
                            }
                        }));
        wiring.add(
                ui.on(
                        TAG,
                        VehicleDriveOutingEditorPanel.CLOSE_KEY,
                        new java.util.function.Consumer<String>() {
                            @Override
                            public void accept(String value) {
                                if (!"click".equals(value)) return;
                                synchronized (confirmed) {
                                    if (closed[0]) return;
                                    drafts.clear();
                                    Registration previous = mount[0];
                                    mount[0] = screenMount(ui, confirmed[0], drafts);
                                    previous.close();
                                }
                            }
                        }));
        AgentDiagnostics.info(TAG, "outing.ui.publish", "published", "anchor", ANCHOR);
        return new Registration() {
            @Override
            public void close() {
                synchronized (confirmed) {
                    if (closed[0]) return;
                    closed[0] = true;
                    try {
                        mount[0].close();
                    } catch (Throwable failure) {
                        AgentDiagnostics.error(
                                TAG,
                                "outing.ui.publish",
                                "close-failed",
                                "exception",
                                AgentDiagnostics.failureClass(failure));
                    }
                    for (Registration handle : wiring) {
                        try {
                            handle.close();
                        } catch (Throwable failure) {
                            AgentDiagnostics.error(
                                    TAG,
                                    "outing.ui.publish",
                                    "close-failed",
                                    "exception",
                                    AgentDiagnostics.failureClass(failure));
                        }
                    }
                }
            }
        };
    }

    /**
     * The SCREEN mount for the current policy: the tip-row Settings button
     * (the OEM text of drive_mode_personal_setting, shown by the same
     * container in Individual mode) opening the policy panel fullscreen. A
     * draft override renders for its axis until the confirmed revision
     * catches up; invalid drafts never render (wither fail-closed).
     */
    private static Registration screenMount(
            AgentUi ui,
            VehicleDriveOutingPolicyConfig policy,
            java.util.Map<String, String> drafts) {
        VehicleDriveOutingPolicyConfig effective =
                policy == null ? VehicleDriveOutingPolicyConfig.original() : policy;
        String exitDraft = drafts.get(VehicleDriveOutingEditorPanel.EXIT_TARGET_KEY);
        String speedDraft = drafts.get(VehicleDriveOutingEditorPanel.ABOVE_SPEED_KEY);
        if (exitDraft != null) effective = effective.withExitTarget(exitDraft);
        if (speedDraft != null) effective = effective.withAboveSpeed(speedDraft);
        return ui.show(SURFACE, TAB)
                .anchor(ANCHOR)
                .when(CONDITION)
                .button(
                        ButtonSpec.of(
                                BUTTON_KEY,
                                Lang.of("ru", "Настройки", "en", "Settings", "zh", "设置")))
                .payload(BUTTON_KEY)
                .panel(VehicleDriveOutingEditorPanel.of(effective))
                .screen()
                .publish();
    }

    private static Registration editorSubscription(
            final AgentUi ui,
            final String key,
            final VehicleDriveOutingPolicyConfig[] confirmed,
            final java.util.Map<String, String> drafts,
            final boolean[] closed,
            final Registration[] mount,
            final BiConsumer<String, String> submitter) {
        return ui.on(
                TAG,
                key,
                new java.util.function.Consumer<String>() {
                    @Override
                    public void accept(String value) {
                        synchronized (confirmed) {
                            if (closed[0]) return;
                            VehicleDriveOutingPolicyConfig base = confirmed[0];
                            VehicleDriveOutingPolicyConfig updated =
                                    EXIT_KEY_SET.contains(key)
                                            ? base.withExitTarget(value)
                                            : base.withAboveSpeed(value);
                            if (updated == base) {
                                // Invalid editor value: keep the confirmed
                                // policy, fail closed.
                                AgentDiagnostics.error(
                                        TAG,
                                        "outing.ui.edit",
                                        "ignored",
                                        "key",
                                        key,
                                        "value",
                                        String.valueOf(value));
                                return;
                            }
                            // Editing is local until Save; Cancel never writes vehicle policy.
                            drafts.put(key, value);
                            Registration previous = mount[0];
                            mount[0] = screenMount(ui, base, drafts);
                            previous.close();
                            AgentDiagnostics.info(
                                    TAG,
                                    "outing.ui.edit",
                                    "drafted",
                                    "key",
                                    key,
                                    "value",
                                    String.valueOf(value));
                        }
                    }
                });
    }

    /** Test helper: the published outing anchor mount, or null when absent. */
    static Mount mountForTest() {
        for (Mount mount : State.get().latest()) {
            if (TAG.equals(mount.owner()) && ANCHOR.equals(mount.anchor())) {
                return mount;
            }
        }
        return null;
    }
}

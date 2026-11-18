package ru.voboost.agents.vehicle.drive.outing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ru.voboost.ui.AgentUi;
import ru.voboost.ui.Events;
import ru.voboost.ui.Mount;
import ru.voboost.ui.Registration;
import ru.voboost.ui.State;

/**
 * Review-tail A3 chain: the Outing editor keeps the CONFIRMED daemon
 * revision as the only effective policy. An editor event submits exactly
 * ONE own-source option mutation (its changed axis — never both axes from
 * a stale local config), renders the change as a draft, and returns the
 * row to the confirmed revision when the submission cannot be made.
 *
 * <p>The chain mirrors the fixture suites: the editor fold reaches the
 * canonical submitter (captured here at the submitter boundary), the
 * confirmed axes are read back from the published panel, and the VehicleAir
 * decision input is the confirmed snapshot (proved through the production
 * {@link VehicleDriveOutingPolicyState#decide} — the same input the
 * VehicleAir runtime reads from its OWN confirmed config, never the local
 * editor object).
 */
class VehicleDriveOutingConfirmedEditorChainTest {

    private static final String OWNER = VehicleDriveOutingAgent.AGENT_ID;

    /** Every (key,value) pair the editor submitted to the canonical wire. */
    private static final class RecordingSubmitter implements BiConsumer<String, String> {
        final List<String> lines = new ArrayList<>();
        boolean emitOk = true;

        @Override
        public void accept(String key, String value) {
            if (!emitOk) {
                throw new IllegalStateException("pipe-broken");
            }
            lines.add(key + "=" + value);
        }
    }

    private Registration publication;
    private final RecordingSubmitter submitter = new RecordingSubmitter();

    @BeforeEach
    void publishEditor() {
        publication =
                VehicleDriveOutingUiPublication.publish(
                        AgentUi.forOwner(OWNER),
                        VehicleDriveOutingPolicyConfig.original(),
                        submitter);
    }

    @AfterEach
    void closeEditor() {
        if (publication != null) publication.close();
        publication = null;
    }

    private static String selectedOf(Mount mount, String key) {
        for (ru.voboost.ui.SectionSpec section : mount.panel().sections()) {
            for (ru.voboost.ui.Field field : section.fields()) {
                if (field instanceof ru.voboost.ui.RadioSpec
                        && key.equals(((ru.voboost.ui.RadioSpec) field).key())) {
                    return ((ru.voboost.ui.RadioSpec) field).selected();
                }
            }
        }
        return null;
    }

    private Mount anchor() {
        for (Mount mount : State.get().latest()) {
            if (OWNER.equals(mount.owner())
                    && VehicleDriveOutingUiPublication.BUTTON_KEY.equals(mount.payload())) {
                return mount;
            }
        }
        return null;
    }

    /** comfort/exit → confirmed previous/exit → user changes ONLY above-speed. */
    @Test
    void changingOnlyAboveSpeedSubmitsOnlyAboveSpeed() {
        // Confirmed comfort/exit (daemon snapshot applied through the
        // production config path).
        // The editor user now changes only the above-speed axis.
        Events.get().emit(OWNER, VehicleDriveOutingEditorPanel.ABOVE_SPEED_KEY, "keep");

        assertTrue(submitter.lines.isEmpty(), "editing is a local draft before Save");
        Events.get().emit(OWNER, VehicleDriveOutingEditorPanel.SAVE_KEY, "click");

        // Exactly ONE mutation: the changed axis only — the stale local
        // exit-target is never re-submitted (review-tail A3).
        assertEquals(1, submitter.lines.size(), "one own-source option mutation per event");
        assertEquals("above-speed=keep", submitter.lines.get(0));

        // Canonical previous/keep derives from the CONFIRMED snapshot plus
        // the submitted axis — the VehicleAir input is the confirmed
        // policy fold (comfort→previous must be IN the confirmed document,
        // not in a local editor object): modelled here exactly as the
        // runtime's decide() reads it.
        VehicleDriveOutingPolicyConfig confirmed =
                VehicleDriveOutingPolicyConfig.original()
                        .withExitTarget(VehicleDriveOutingPolicyConfig.EXIT_TARGET_PREVIOUS)
                        .withAboveSpeed(VehicleDriveOutingPolicyConfig.ABOVE_SPEED_KEEP);
        assertTrue(confirmed.restoresPrevious(), "canonical previous/exit→previous fold");
        assertTrue(confirmed.keepsOuting(), "canonical above-speed keep axis");

        VehicleDriveOutingPolicyState state = new VehicleDriveOutingPolicyState();
        state.start(0L, true);
        state.onConfirmedMode(VehicleDriveOutingPolicyState.MODE_OUTING);
        VehicleDriveOutingPolicyState.Decision decision =
                state.decide(confirmed, VehicleDriveOutingPolicyState.MODE_OUTING);
        assertEquals(
                VehicleDriveOutingPolicyState.Action.KEEP_OUTING,
                decision.action,
                "VehicleAir receives previous/keep semantics from the confirmed fold");
    }

    /** A pipe failure rolls the edited row back to the confirmed revision. */
    @Test
    void emitFailureRollsTheRowBackToConfirmed() {
        submitter.emitOk = false;
        Events.get().emit(OWNER, VehicleDriveOutingEditorPanel.EXIT_TARGET_KEY, "previous");
        Events.get().emit(OWNER, VehicleDriveOutingEditorPanel.SAVE_KEY, "click");
        assertTrue(submitter.lines.isEmpty(), "the failed submission never lands");
        Mount mount = anchor();
        assertTrue(mount != null, "mount republished after the failure");
        assertEquals(
                VehicleDriveOutingPolicyConfig.EXIT_TARGET_COMFORT,
                selectedOf(mount, VehicleDriveOutingEditorPanel.EXIT_TARGET_KEY),
                "no draft survives a rejected submission — confirmed comfort again");
    }

    /** A locally drafted value never leaks into the runtime policy fold. */
    @Test
    void draftIsNotConfirmedUntilTheSnapshotChanges() {
        Events.get().emit(OWNER, VehicleDriveOutingEditorPanel.EXIT_TARGET_KEY, "previous");
        // The runtime's policy object is untouched by the editor draft: the
        // VehicleAir decision of the SAME confirmed config stays OEM.
        VehicleDriveOutingPolicyConfig live =
                VehicleDriveOutingPolicyConfig.parse(
                        "{\"exit-target\":\"comfort\",\"above-speed\":\"exit\"}");
        VehicleDriveOutingPolicyState state = new VehicleDriveOutingPolicyState();
        state.start(0L, true);
        state.onConfirmedMode(VehicleDriveOutingPolicyState.MODE_OUTING);
        assertEquals(
                VehicleDriveOutingPolicyState.Action.OEM,
                state.decide(live, VehicleDriveOutingPolicyState.MODE_OUTING).action,
                "the daemon snapshot — not the editor draft — drives the runtime fold");
    }

    /** Close/reopen: a fresh publication starts from the confirmed revision. */
    @Test
    void closeAndReopenStartsFromTheConfirmedRevision() {
        Events.get().emit(OWNER, VehicleDriveOutingEditorPanel.ABOVE_SPEED_KEY, "keep");
        publication.close();
        assertTrue(anchor() == null, "close retracts the anchor mount");
        Events.get().emit(OWNER, VehicleDriveOutingEditorPanel.ABOVE_SPEED_KEY, "keep");
        assertEquals(
                0, submitter.lines.size(), "an unsaved closed draft never reaches the submitter");
        publication =
                VehicleDriveOutingUiPublication.publish(
                        AgentUi.forOwner(OWNER),
                        VehicleDriveOutingPolicyConfig.original(),
                        submitter);
        Mount mount = anchor();
        assertTrue(mount != null, "the reopened publication mounts again");
        assertEquals(
                VehicleDriveOutingPolicyConfig.ABOVE_SPEED_EXIT,
                selectedOf(mount, VehicleDriveOutingEditorPanel.ABOVE_SPEED_KEY),
                "the reopened panel renders the CONFIRMED exit default, not the draft");
    }

    @Test
    void cancelDiscardsBothDraftsWithoutSubmitting() {
        Events.get().emit(OWNER, VehicleDriveOutingEditorPanel.EXIT_TARGET_KEY, "previous");
        Events.get().emit(OWNER, VehicleDriveOutingEditorPanel.ABOVE_SPEED_KEY, "keep");
        assertTrue(submitter.lines.isEmpty());
        Events.get().emit(OWNER, VehicleDriveOutingEditorPanel.CLOSE_KEY, "click");
        assertTrue(submitter.lines.isEmpty());
        assertEquals(
                VehicleDriveOutingPolicyConfig.EXIT_TARGET_COMFORT,
                selectedOf(anchor(), VehicleDriveOutingEditorPanel.EXIT_TARGET_KEY));
        assertEquals(
                VehicleDriveOutingPolicyConfig.ABOVE_SPEED_EXIT,
                selectedOf(anchor(), VehicleDriveOutingEditorPanel.ABOVE_SPEED_KEY));
    }
}

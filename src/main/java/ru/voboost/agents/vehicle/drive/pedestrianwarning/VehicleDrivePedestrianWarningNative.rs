//! Pedestrian-warning native codec. The host proves transport and input authority.

pub struct Inputs {
    daily_repeat: bool,
}

pub const FIELDS: &[&str] = &["HUM_TBOX_DAILY_REPEAT"];
pub const PENDING_JOURNALS: &[&str] = &["intent"];

pub fn encode(fields: &[u8], enabled: bool) -> Option<[u8; 10]> {
    let [repeat] = fields else { return None };
    if *repeat > 1 {
        return None;
    }
    Some(Inputs::new(Some(*repeat == 1))?.command(enabled))
}

pub const COMMANDS: &[Command] = &[
    Command {
        state: "HUM_VSP_FUNCTION_SW",
        value: 1,
    },
    Command {
        state: "HUM_VSP_FUNCTION_SW",
        value: 2,
    },
];

pub fn encode_command(fields: &[u8], command: Command) -> Option<[u8; 10]> {
    if command.state != "HUM_VSP_FUNCTION_SW" {
        return None;
    }
    match command.value {
        1 => encode(fields, false),
        2 => encode(fields, true),
        _ => None,
    }
}

pub fn feedback(frame: &[u8]) -> Option<(&'static str, i32)> {
    actual(frame).map(|enabled| ("HUM_VSP_FUNCTION_SW", if enabled { 2 } else { 1 }))
}

impl Inputs {
    pub fn new(daily_repeat: Option<bool>) -> Option<Self> {
        Some(Self {
            daily_repeat: daily_repeat?,
        })
    }

    /// OEM info command 106 uses semantic 1=disabled, 2=enabled.
    pub fn command(&self, enabled: bool) -> [u8; 10] {
        [
            0x6a,
            8,
            u8::from(self.daily_repeat),
            0,
            0,
            0,
            0,
            if enabled { 0x20 } else { 0x10 },
            0x7c,
            0,
        ]
    }
}

/// Decode the exact VSP feedback frame, not a locally accepted command.
pub fn actual(frame: &[u8]) -> Option<bool> {
    if frame.len() != 10 || frame[0] != 0x71 || frame[1] != 8 {
        return None;
    }
    Some(frame[2] & 0x10 != 0)
}

use crate::native_api::{
    Agent, Command, Context, Failure, Lease, Progress, Read, StopContext, Transmission, Wait,
};

const ARMED: &str = "pedestrian-warning-armed";
const DISARM: &str = "pedestrian-warning-disarm-pending";
const CLEAN_STOP: &str = "pedestrian-warning-clean-stop-pending-reconcile";

#[derive(Default)]
struct Controller {
    stopped: bool,
    started: bool,
    epoch: Option<u64>,
    revision: Option<u64>,
    permit: bool,
    releasing: bool,
    released: bool,
    release_failed: bool,
    attempts: u8,
    next_ms: u64,
    deadline_ms: Option<u64>,
    operation_deadline_ms: Option<u64>,
}

pub fn create() -> Box<dyn Agent> {
    Box::new(Controller::default())
}

fn flag(context: &dyn Context, key: &str) -> Option<bool> {
    match context.read_state(key) {
        Read::Value(value) => Some(value),
        Read::Missing => Some(false),
        Read::Unavailable => None,
    }
}

impl Controller {
    fn deadline_expired(&self, now: u64) -> bool {
        self.deadline_ms.is_some_and(|deadline| now >= deadline)
            || self
                .operation_deadline_ms
                .is_some_and(|deadline| now >= deadline)
    }

    fn reset_attempts(&mut self) {
        self.attempts = 0;
        self.next_ms = 0;
        self.deadline_ms = None;
        self.operation_deadline_ms = None;
    }

    fn transmit(
        &mut self,
        context: &mut dyn Context,
        lease: Lease,
        command: Command,
    ) -> Result<Progress, Failure> {
        let now = context.now_ms();
        match context.send(lease, command)? {
            Transmission::Waiting(wait) => Ok(Progress::Waiting(wait)),
            Transmission::Pending => {
                self.operation_deadline_ms
                    .get_or_insert(now.saturating_add(10_000));
                Ok(Progress::Waiting(Wait::Reply))
            }
            Transmission::Accepted => {
                self.operation_deadline_ms
                    .get_or_insert(now.saturating_add(10_000));
                self.deadline_ms.get_or_insert(now.saturating_add(2000));
                self.attempts += 1;
                self.next_ms = now.saturating_add(200);
                Ok(Progress::Waiting(Wait::Reply))
            }
        }
    }

    fn release(
        &mut self,
        context: &mut dyn Context,
        lease: Lease,
        pending: bool,
    ) -> Result<Progress, Failure> {
        self.permit = false;
        if self.released {
            return Ok(Progress::Idle);
        }
        if !self.releasing {
            self.releasing = true;
            self.reset_attempts();
        }
        if !pending {
            context.write_state(lease, DISARM, true)?;
        }
        if context.read_state(ARMED) != Read::Value(false) {
            context.write_state(lease, ARMED, false)?;
        }
        let now = context.now_ms();
        if !self.release_failed && self.deadline_expired(now) {
            self.release_failed = true;
            return Err(Failure::ReadbackTimeout);
        }
        if context.power_epoch().is_none() {
            return Ok(Progress::Waiting(Wait::Feedback));
        }
        if !context.transport_ready() {
            return Ok(Progress::Waiting(Wait::Transport));
        }
        match context.feedback("HUM_VSP_FUNCTION_SW") {
            Read::Value(2) if self.attempts > 0 => {
                context.write_state(lease, DISARM, false)?;
                self.released = true;
                return Ok(Progress::Idle);
            }
            Read::Value(1 | 2) => {}
            _ => return Ok(Progress::Waiting(Wait::Feedback)),
        }
        if self.release_failed {
            return Ok(Progress::Waiting(Wait::UserChoice));
        }
        if self.attempts >= 3 || now < self.next_ms {
            return Ok(Progress::Waiting(Wait::Reply));
        }
        self.transmit(context, lease, COMMANDS[1])
    }
}

impl Agent for Controller {
    fn step(&mut self, context: &mut dyn Context) -> Result<Progress, Failure> {
        if self.stopped {
            return Ok(Progress::Idle);
        }
        let Some(lease) = context.lease() else {
            return Ok(Progress::Waiting(Wait::Ownership));
        };
        let changed_intent = self.revision.is_some_and(|old| old != lease.revision);
        if changed_intent {
            self.started = true;
            self.permit = true;
            self.attempts = 0;
            self.next_ms = 0;
            self.deadline_ms = None;
            self.operation_deadline_ms = None;
            self.releasing = false;
            self.released = false;
            self.release_failed = false;
        }
        self.revision = Some(lease.revision);
        let intent = context.intent();
        if intent == Read::Unavailable {
            return Ok(Progress::Waiting(Wait::State));
        }
        let Some(pending) = flag(context, DISARM) else {
            return Ok(Progress::Waiting(Wait::State));
        };
        if intent == Read::Value(true) && pending {
            context.write_state(lease, DISARM, false)?;
        } else if intent == Read::Value(false) || pending || self.releasing {
            return self.release(context, lease, pending);
        }
        let mut armed = context.read_state(ARMED);
        if armed == Read::Unavailable {
            return Ok(Progress::Waiting(Wait::State));
        }
        if intent == Read::Value(true) && armed != Read::Value(true) {
            context.write_state(lease, ARMED, true)?;
            armed = Read::Value(true);
        }
        let Some(clean_stop) = flag(context, CLEAN_STOP) else {
            return Ok(Progress::Waiting(Wait::State));
        };
        if armed == Read::Value(false) {
            self.permit = false;
            self.started = true;
            if clean_stop {
                context.write_state(lease, CLEAN_STOP, false)?;
            }
            return Ok(Progress::Idle);
        }
        let epoch = context.power_epoch();
        if epoch.is_some() && self.epoch != epoch {
            self.epoch = epoch;
            self.permit = true;
            self.reset_attempts();
        }
        if self.permit && self.deadline_expired(context.now_ms()) {
            self.permit = false;
            return Err(Failure::ReadbackTimeout);
        }
        let Some(epoch) = epoch else {
            return Ok(Progress::Waiting(Wait::Feedback));
        };
        if !context.transport_ready() {
            return Ok(Progress::Waiting(Wait::Transport));
        }
        let value = match context.feedback("HUM_VSP_FUNCTION_SW") {
            Read::Value(value @ (1 | 2)) => value,
            _ => return Ok(Progress::Waiting(Wait::Feedback)),
        };
        if self.epoch != Some(epoch) {
            self.epoch = Some(epoch);
            self.permit = true;
            self.attempts = 0;
            self.next_ms = 0;
            self.deadline_ms = None;
            self.operation_deadline_ms = None;
            if changed_intent {
                self.started = true;
            }
        }
        if armed == Read::Missing || (!self.started && clean_stop && intent == Read::Missing) {
            context.write_state(lease, ARMED, value == 1)?;
            if clean_stop {
                context.write_state(lease, CLEAN_STOP, false)?;
            }
            self.started = true;
            self.permit = false;
            return Ok(if value == 1 {
                Progress::Applied
            } else {
                Progress::Idle
            });
        }
        self.started = true;
        if value == 1 && (intent != Read::Value(true) || self.attempts > 0) {
            self.permit = false;
            return Ok(Progress::Applied);
        }
        if !self.permit {
            return Ok(Progress::Waiting(Wait::UserChoice));
        }
        let now = context.now_ms();
        if self.deadline_expired(now) {
            self.permit = false;
            return Err(Failure::ReadbackTimeout);
        }
        if self.attempts >= 3 || now < self.next_ms {
            return Ok(Progress::Waiting(Wait::Reply));
        }
        self.transmit(context, lease, COMMANDS[0])
    }

    fn stop(&mut self, context: &mut dyn StopContext) -> Result<(), Failure> {
        context.write_state(CLEAN_STOP, true)?;
        self.stopped = true;
        self.permit = false;
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::native_api::testing::ContextFixture;

    fn context(armed: Read<bool>, value: i32) -> ContextFixture {
        let mut context = ContextFixture::default();
        context.state.insert(ARMED.into(), armed);
        context
            .signals
            .insert("HUM_VSP_FUNCTION_SW".into(), Read::Value(value));
        context.inputs = Read::Value(vec![0]);
        context
    }

    #[test]
    fn first_observation_seeds_only_missing_state() {
        for (value, expected) in [(1, true), (2, false)] {
            let mut context = context(Read::Missing, value);
            create().step(&mut context).unwrap();
            assert_eq!(context.read_state(ARMED), Read::Value(expected));
            assert!(context.sent.is_empty());
        }
        let mut context = context(Read::Unavailable, 1);
        assert_eq!(
            create().step(&mut context),
            Ok(Progress::Waiting(Wait::State))
        );
        assert!(context.writes.is_empty());
        context.current_lease = None;
        assert_eq!(
            create().step(&mut context),
            Ok(Progress::Waiting(Wait::Ownership))
        );
    }

    #[test]
    fn explicit_off_cannot_be_rearmed_by_delayed_disabled_feedback() {
        let mut context = context(Read::Value(true), 1);
        context.intent = Read::Value(false);
        let mut controller = create();
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::Reply))
        );
        assert_eq!(context.read_state(DISARM), Read::Value(true));
        assert_eq!(context.sent, vec![COMMANDS[1]]);
        context
            .signals
            .insert("HUM_VSP_FUNCTION_SW".into(), Read::Value(2));
        assert_eq!(controller.step(&mut context), Ok(Progress::Idle));
        let writes = context.writes.len();
        context
            .signals
            .insert("HUM_VSP_FUNCTION_SW".into(), Read::Value(1));
        assert_eq!(controller.step(&mut context), Ok(Progress::Idle));
        assert_eq!(context.writes.len(), writes);
        assert_eq!(context.read_state(ARMED), Read::Value(false));
        assert_eq!(context.sent.len(), 1);
    }

    #[test]
    fn captured_manual_enable_disarms_the_next_power_cycle() {
        let mut context = context(Read::Value(true), 1);
        let mut controller = create();
        assert_eq!(controller.step(&mut context), Ok(Progress::Applied));
        context.intent = Read::Value(false);
        context
            .signals
            .insert("HUM_VSP_FUNCTION_SW".into(), Read::Value(2));
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::Reply))
        );
        assert_eq!(controller.step(&mut context), Ok(Progress::Idle));
        assert_eq!(context.read_state(ARMED), Read::Value(false));
        context.epoch = Some(2);
        assert_eq!(controller.step(&mut context), Ok(Progress::Idle));
        let mut restarted = create();
        assert_eq!(
            restarted.step(&mut context),
            Ok(Progress::Waiting(Wait::Reply))
        );
        assert_eq!(restarted.step(&mut context), Ok(Progress::Idle));
        assert_eq!(context.sent, vec![COMMANDS[1]; 2]);
    }

    #[test]
    fn a_new_power_epoch_restores_without_mistaking_reset_for_user_choice() {
        let mut context = context(Read::Value(true), 1);
        let mut controller = create();
        assert_eq!(controller.step(&mut context), Ok(Progress::Applied));
        context.epoch = Some(2);
        context
            .signals
            .insert("HUM_VSP_FUNCTION_SW".into(), Read::Value(2));
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::Reply))
        );
        assert_eq!(context.read_state(ARMED), Read::Value(true));
        assert_eq!(context.sent.len(), 1);
    }

    #[test]
    fn feedback_without_explicit_choice_never_clears_durable_restore_permission() {
        let mut context = context(Read::Value(true), 1);
        let mut controller = create();
        assert_eq!(controller.step(&mut context), Ok(Progress::Applied));
        let writes = context.writes.len();
        context
            .signals
            .insert("HUM_VSP_FUNCTION_SW".into(), Read::Value(2));
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::UserChoice))
        );
        assert_eq!(context.read_state(ARMED), Read::Value(true));
        assert_eq!(context.writes.len(), writes);
        assert!(context.sent.is_empty());
        context.epoch = Some(2);
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::Reply))
        );
        assert_eq!(context.sent.len(), 1);
    }

    #[test]
    fn disarm_write_failures_block_transmission_before_power_epoch_changes() {
        for failure in 1..=2 {
            let mut context = context(Read::Value(true), 1);
            let mut controller = create();
            assert_eq!(controller.step(&mut context), Ok(Progress::Applied));
            context
                .signals
                .insert("HUM_VSP_FUNCTION_SW".into(), Read::Value(2));
            context.intent = Read::Value(false);
            context.fail_write = Some(failure);
            assert_eq!(
                controller.step(&mut context),
                Err(Failure::StateUnavailable)
            );
            assert!(context.sent.is_empty());
            if failure > 1 {
                controller = create();
            }
            context.fail_write = None;
            context.epoch = Some(2);
            assert_eq!(
                controller.step(&mut context),
                Ok(Progress::Waiting(Wait::Reply))
            );
            assert_eq!(context.read_state(ARMED), Read::Value(false));
            assert_eq!(context.read_state(DISARM), Read::Value(true));
            assert_eq!(controller.step(&mut context), Ok(Progress::Idle));
            assert_eq!(context.read_state(DISARM), Read::Value(false));
            assert_eq!(context.sent, vec![COMMANDS[1]]);
        }
        let mut context = context(Read::Value(true), 1);
        context.intent = Read::Value(false);
        let mut controller = create();
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::Reply))
        );
        context
            .signals
            .insert("HUM_VSP_FUNCTION_SW".into(), Read::Value(2));
        context.fail_write = Some(context.writes.len() + 1);
        assert_eq!(
            controller.step(&mut context),
            Err(Failure::StateUnavailable)
        );
        assert_eq!(context.read_state(DISARM), Read::Value(true));
        context.fail_write = None;
        assert_eq!(controller.step(&mut context), Ok(Progress::Idle));
        assert_eq!(context.sent.len(), 1);
    }

    #[test]
    fn restore_waits_for_inputs_and_actual_feedback_then_respects_runtime_changes() {
        let mut context = context(Read::Value(true), 2);
        context.inputs = Read::Unavailable;
        let mut controller = create();
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::Inputs))
        );
        context.inputs = Read::Value(vec![0]);
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::Reply))
        );
        assert_eq!(context.sent.len(), 1);
        context
            .signals
            .insert("HUM_VSP_FUNCTION_SW".into(), Read::Value(1));
        assert_eq!(controller.step(&mut context), Ok(Progress::Applied));
        context
            .signals
            .insert("HUM_VSP_FUNCTION_SW".into(), Read::Value(2));
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::UserChoice))
        );
        assert_eq!(context.read_state(ARMED), Read::Value(true));
        assert_eq!(context.sent.len(), 1);
        context.epoch = Some(2);
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::Reply))
        );
        assert_eq!(context.sent.len(), 2);
    }

    #[test]
    fn lease_cancellation_and_retry_budget_prevent_unbounded_writes() {
        let mut cancelled = context(Read::Value(true), 2);
        cancelled.cancel_send = true;
        assert_eq!(create().step(&mut cancelled), Err(Failure::Cancelled));
        assert!(cancelled.sent.is_empty());
        let mut context = context(Read::Value(true), 2);
        let mut controller = create();
        for now in [0, 199, 200, 399, 400, 600, 1800] {
            context.now = now;
            controller.step(&mut context).unwrap();
        }
        assert_eq!(context.sent.len(), 3);
        context.now = 2000;
        assert_eq!(controller.step(&mut context), Err(Failure::ReadbackTimeout));
        context.now = 2200;
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::UserChoice))
        );
        assert_eq!(context.sent.len(), 3);
    }

    #[test]
    fn clean_stop_adopts_current_choice_and_failed_stop_keeps_controller_usable() {
        let mut context = context(Read::Value(true), 1);
        let mut controller = create();
        controller.step(&mut context).unwrap();
        controller.stop(&mut context).unwrap();
        context
            .signals
            .insert("HUM_VSP_FUNCTION_SW".into(), Read::Value(2));
        assert_eq!(controller.step(&mut context), Ok(Progress::Idle));
        assert_eq!(create().step(&mut context), Ok(Progress::Idle));
        assert_eq!(context.read_state(ARMED), Read::Value(false));
        let mut active = self::context(Read::Value(true), 1);
        let mut failed = create();
        active.fail_write = Some(1);
        assert_eq!(failed.stop(&mut active), Err(Failure::StateUnavailable));
        active.fail_write = None;
        assert_eq!(failed.step(&mut active), Ok(Progress::Applied));
        assert!(context.sent.is_empty());
    }

    #[test]
    fn current_explicit_on_supersedes_old_disarm_debt() {
        let mut context = context(Read::Value(true), 2);
        context.state.insert(DISARM.into(), Read::Value(true));
        context.intent = Read::Value(true);
        assert_eq!(
            create().step(&mut context),
            Ok(Progress::Waiting(Wait::Reply))
        );
        assert_eq!(context.read_state(DISARM), Read::Value(false));
        assert_eq!(context.sent, vec![COMMANDS[0]]);
    }

    #[test]
    fn explicit_release_sends_two_even_when_initial_feedback_already_reports_two() {
        let mut context = context(Read::Value(true), 2);
        context.intent = Read::Value(false);
        let mut controller = create();
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::Reply))
        );
        assert_eq!(context.sent, vec![COMMANDS[1]]);
        assert_eq!(context.read_state(DISARM), Read::Value(true));
        context
            .signals
            .insert("HUM_VSP_FUNCTION_SW".into(), Read::Value(2));
        assert_eq!(controller.step(&mut context), Ok(Progress::Idle));
        assert_eq!(context.read_state(DISARM), Read::Value(false));
    }

    #[test]
    fn unavailable_preserved_field_is_never_defaulted() {
        assert!(Inputs::new(None).is_none());
    }

    #[test]
    fn pending_restore_keeps_one_submission_and_deadline_survives_lost_transport() {
        let mut context = context(Read::Value(true), 2);
        context.pending_send = true;
        let mut controller = create();
        for now in [0, 1, 100, 1999] {
            context.now = now;
            assert_eq!(
                controller.step(&mut context),
                Ok(Progress::Waiting(Wait::Reply))
            );
        }
        assert_eq!(context.submitted.len(), 1);
        assert!(context.sent.is_empty());
        context.ready = false;
        context.epoch = None;
        context.now = 10_000;
        assert_eq!(controller.step(&mut context), Err(Failure::ReadbackTimeout));
        assert_eq!(context.submitted.len(), 1);
    }

    #[test]
    fn explicit_release_preserves_debt_until_accepted_command_and_independent_feedback() {
        let mut context = context(Read::Value(true), 1);
        context.intent = Read::Value(false);
        context.pending_send = true;
        let mut controller = create();
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::Reply))
        );
        assert_eq!(context.read_state(ARMED), Read::Value(false));
        assert_eq!(context.read_state(DISARM), Read::Value(true));
        assert!(context.sent.is_empty());
        context.pending_send = false;
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::Reply))
        );
        assert_eq!(context.sent, vec![COMMANDS[1]]);
        assert_eq!(context.read_state(DISARM), Read::Value(true));
        context
            .signals
            .insert("HUM_VSP_FUNCTION_SW".into(), Read::Value(2));
        assert_eq!(controller.step(&mut context), Ok(Progress::Idle));
        assert_eq!(context.read_state(DISARM), Read::Value(false));
    }

    #[test]
    fn all_commands_preserve_daily_repeat_and_reserved_constant() {
        for repeat in [false, true] {
            for enabled in [false, true] {
                let frame = Inputs::new(Some(repeat)).unwrap().command(enabled);
                assert_eq!(
                    frame,
                    [
                        0x6a,
                        8,
                        u8::from(repeat),
                        0,
                        0,
                        0,
                        0,
                        if enabled { 0x20 } else { 0x10 },
                        0x7c,
                        0
                    ]
                );
                assert_eq!(actual(&frame), None);
            }
        }
    }

    #[test]
    fn only_exact_feedback_produces_an_actual_value() {
        let mut frame = [0x71, 8, 0, 0, 0, 0, 0, 0, 0, 0];
        assert_eq!(actual(&frame), Some(false));
        frame[2] = 0x10;
        assert_eq!(actual(&frame), Some(true));
        for length in 0..10 {
            assert_eq!(actual(&frame[..length]), None);
        }
        frame[1] = 7;
        assert_eq!(actual(&frame), None);
        assert_eq!(actual(&[0; 11]), None);
    }

    #[test]
    fn registry_entry_rejects_unknown_or_missing_preservation_inputs() {
        assert_eq!(FIELDS, &["HUM_TBOX_DAILY_REPEAT"]);
        assert_eq!(encode(&[], false), None);
        assert_eq!(encode(&[0, 0], false), None);
        assert_eq!(encode(&[2], false), None);
        assert_eq!(
            encode(&[1], false),
            Some([0x6a, 8, 1, 0, 0, 0, 0, 0x10, 0x7c, 0])
        );
        assert_eq!(
            feedback(&[0x71, 8, 16, 0, 0, 0, 0, 0, 0, 0]),
            Some(("HUM_VSP_FUNCTION_SW", 2))
        );
        assert_eq!(
            feedback(&[0x71, 8, 0, 0, 0, 0, 0, 0, 0, 0]),
            Some(("HUM_VSP_FUNCTION_SW", 1))
        );
    }
    #[test]
    fn waiting_before_submission_never_consumes_the_readback_deadline() {
        let mut context = context(Read::Value(true), 2);
        context.waiting_send = Some(Wait::Inputs);
        let mut controller = create();
        for now in [0, 3000, 60000] {
            context.now = now;
            assert_eq!(
                controller.step(&mut context),
                Ok(Progress::Waiting(Wait::Inputs))
            );
        }
        assert!(context.sent.is_empty());
        assert!(context.submitted.is_empty());
        context.waiting_send = None;
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::Reply))
        );
        assert_eq!(context.sent, vec![COMMANDS[0]]);
        context.now = 62000;
        assert_eq!(controller.step(&mut context), Err(Failure::ReadbackTimeout));
    }

    #[test]
    fn late_semantic_transport_does_not_require_bootstrap_neighbor_inputs() {
        let mut context = context(Read::Value(true), 2);
        context.early = false;
        context.inputs = Read::Unavailable;
        assert_eq!(
            create().step(&mut context),
            Ok(Progress::Waiting(Wait::Reply))
        );
        assert_eq!(context.sent, vec![COMMANDS[0]]);
    }

    #[test]
    fn semantic_encoder_accepts_only_declared_pedestrian_warning_commands() {
        for command in COMMANDS {
            assert_eq!(
                encode_command(&[1], *command),
                encode(&[1], command.value == 2)
            );
        }
        assert!(encode_command(
            &[1],
            Command {
                state: "HUM_VSP_FUNCTION_SW",
                value: 3
            }
        )
        .is_none());
        assert!(encode_command(
            &[1],
            Command {
                state: "EPS_MODE_SET",
                value: 1
            }
        )
        .is_none());
    }
    #[test]
    fn explicit_restore_requires_accepted_disable_after_an_opposite_old_operation() {
        for old in [false, true] {
            let mut context = context(Read::Value(true), 1);
            context.current_lease = Some(Lease { revision: 2 });
            context.intent = Read::Value(true);
            if old {
                context.in_flight = Some((Lease { revision: 1 }, COMMANDS[1]));
            }
            let mut controller = create();
            assert_eq!(
                controller.step(&mut context),
                Ok(Progress::Waiting(if old {
                    Wait::Transport
                } else {
                    Wait::Reply
                }))
            );
            if old {
                assert!(context.sent.is_empty());
                context.in_flight = None;
                context
                    .signals
                    .insert("HUM_VSP_FUNCTION_SW".into(), Read::Value(2));
                assert_eq!(
                    controller.step(&mut context),
                    Ok(Progress::Waiting(Wait::Reply))
                );
            }
            assert_eq!(context.sent, vec![COMMANDS[0]]);
            context
                .signals
                .insert("HUM_VSP_FUNCTION_SW".into(), Read::Value(1));
            assert_eq!(controller.step(&mut context), Ok(Progress::Applied));
        }
    }

    #[test]
    fn queued_completion_gets_its_own_readback_window() {
        for restore in [false, true] {
            let mut context = context(Read::Value(true), if restore { 2 } else { 1 });
            context.intent = Read::Value(restore);
            context.pending_send = true;
            let mut controller = create();
            for now in [0, 500, 2500] {
                context.now = now;
                assert_eq!(
                    controller.step(&mut context),
                    Ok(Progress::Waiting(Wait::Reply))
                );
            }
            assert_eq!(context.submitted.len(), 1);
            assert!(context.sent.is_empty());
            context.pending_send = false;
            assert_eq!(
                controller.step(&mut context),
                Ok(Progress::Waiting(Wait::Reply))
            );
            assert_eq!(context.sent.len(), 1);
            context.now = 3000;
            context.signals.insert(
                "HUM_VSP_FUNCTION_SW".into(),
                Read::Value(if restore { 1 } else { 2 }),
            );
            assert_eq!(
                controller.step(&mut context),
                Ok(if restore {
                    Progress::Applied
                } else {
                    Progress::Idle
                })
            );
            assert_eq!(context.sent.len(), 1);
        }
    }

    #[test]
    fn queue_and_readback_have_distinct_finite_deadlines() {
        for restore in [false, true] {
            let mut context = context(Read::Value(true), if restore { 2 } else { 1 });
            context.intent = Read::Value(restore);
            context.pending_send = true;
            let mut controller = create();
            controller.step(&mut context).unwrap();
            context.now = 2500;
            context.pending_send = false;
            controller.step(&mut context).unwrap();
            assert_eq!(context.submitted.len(), 1);
            assert_eq!(context.sent.len(), 1);
            context
                .signals
                .insert("HUM_VSP_FUNCTION_SW".into(), Read::Unavailable);
            context.now = 4499;
            assert_eq!(
                controller.step(&mut context),
                Ok(Progress::Waiting(Wait::Feedback))
            );
            context.now = 4500;
            assert_eq!(controller.step(&mut context), Err(Failure::ReadbackTimeout));
            assert_eq!(context.submitted.len(), 1);
            assert_eq!(context.sent.len(), 1);
        }
    }

    #[test]
    fn permanently_queued_command_fails_closed_without_resubmission() {
        for restore in [false, true] {
            let mut context = context(Read::Value(true), if restore { 2 } else { 1 });
            context.intent = Read::Value(restore);
            context.pending_send = true;
            let mut controller = create();
            for now in [0, 2500, 9999] {
                context.now = now;
                assert_eq!(
                    controller.step(&mut context),
                    Ok(Progress::Waiting(Wait::Reply))
                );
            }
            context.now = 10000;
            assert_eq!(controller.step(&mut context), Err(Failure::ReadbackTimeout));
            context.now = 10001;
            assert_eq!(
                controller.step(&mut context),
                Ok(Progress::Waiting(Wait::UserChoice))
            );
            assert_eq!(context.submitted.len(), 1);
            assert!(context.sent.is_empty());
        }
    }

    #[test]
    fn late_completion_cannot_extend_the_total_operation_budget() {
        let mut context = context(Read::Value(true), 2);
        context.intent = Read::Value(true);
        context.pending_send = true;
        let mut controller = create();
        controller.step(&mut context).unwrap();
        context.now = 9999;
        context.pending_send = false;
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::Reply))
        );
        context.now = 10000;
        assert_eq!(controller.step(&mut context), Err(Failure::ReadbackTimeout));
        assert_eq!(context.submitted.len(), 1);
        assert_eq!(context.sent.len(), 1);
    }

    #[test]
    fn a_late_completion_never_restores_revoked_authority() {
        let mut context = context(Read::Value(true), 2);
        context.intent = Read::Value(true);
        context.pending_send = true;
        let mut controller = create();
        controller.step(&mut context).unwrap();
        context.current_lease = None;
        context.pending_send = false;
        for now in [2500, 9999, 12000] {
            context.now = now;
            assert_eq!(
                controller.step(&mut context),
                Ok(Progress::Waiting(Wait::Ownership))
            );
        }
        assert_eq!(context.submitted.len(), 1);
        assert!(context.sent.is_empty());
    }
}

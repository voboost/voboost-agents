//! Forced EV native codec. Transport admission and sample freshness belong to the host.

/// Explicit neighboring command fields; absence must be resolved before construction.
pub struct Inputs {
    eps: u8,
    retention: u8,
    propulsion: u8,
}

pub const FIELDS: &[&str] = &["EPS_MODE_SET", "DRIVING_MODE_RETAIN", "PROP_MODE_SET"];
pub const PENDING_JOURNALS: &[&str] = &["intent"];
const ENABLE: Command = Command {
    state: "IVI_SOC_MODESET",
    value: 5,
};
const RELEASE: Command = Command {
    state: "IVI_SOC_MODESET",
    value: 2,
};
pub const COMMANDS: &[Command] = &[ENABLE, RELEASE];

pub fn encode_command(fields: &[u8], command: Command) -> Option<[u8; 10]> {
    if command == ENABLE {
        encode(fields, true)
    } else if command == RELEASE {
        encode(fields, false)
    } else {
        None
    }
}

pub fn encode(fields: &[u8], enabled: bool) -> Option<[u8; 10]> {
    let [eps, retention, propulsion] = fields else {
        return None;
    };
    Some(Inputs::new(Some(*eps), Some(*retention), Some(*propulsion))?.command(enabled))
}

pub fn feedback(frame: &[u8]) -> Option<(&'static str, i32)> {
    if frame.len() != 10 || frame[1] != 8 {
        return None;
    }
    let (key, value) = match frame[0] {
        0x9a => ("IVI_SOC_MODESET", actual(frame)?),
        0x73 => ("DRIVING_MODE_SET_FB", (frame[2] & 7) + 1),
        _ => return None,
    };
    (value <= 7).then_some((key, i32::from(value)))
}

impl Inputs {
    pub fn new(eps: Option<u8>, retention: Option<u8>, propulsion: Option<u8>) -> Option<Self> {
        let (eps, retention, propulsion) = (eps?, retention?, propulsion?);
        (eps <= 3 && retention <= 3 && propulsion <= 3).then_some(Self {
            eps,
            retention,
            propulsion,
        })
    }

    fn command(&self, enabled: bool) -> [u8; 10] {
        let mode = if enabled { 5 } else { 2 };
        [
            0x68,
            8,
            self.eps,
            0,
            0,
            0xf0,
            0x2c,
            (self.retention << 2) | (mode << 4),
            self.propulsion << 4,
            0,
        ]
    }
}

/// Decode one exact VCU indication frame. This does not establish ECU freshness.
pub fn actual(frame: &[u8]) -> Option<u8> {
    if frame.len() != 10 || frame[0] != 0x9a || frame[1] != 8 {
        return None;
    }
    Some(((frame[8] >> 2) & 7) + 1)
}

use crate::native_api::{
    Agent, Command, Context, Failure, Lease, Progress, Read, StopContext, Transmission, Wait,
};

const ARMED: &str = "forced-ev-armed";
const DISARM: &str = "forced-ev-disarm-pending";
const LIFECYCLE: &str = "forced-ev-lifecycle-active";

#[derive(Default)]
struct Controller {
    stopped: bool,
    started: bool,
    epoch: Option<u64>,
    revision: Option<u64>,
    electric_gesture: Option<(u64, u64)>,
    electric: Option<bool>,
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

fn disarm(context: &mut dyn Context, lease: Lease) -> Result<bool, Failure> {
    let Some(pending) = flag(context, DISARM) else {
        return Ok(false);
    };
    if !pending {
        context.write_state(lease, DISARM, true)?;
    }
    if context.read_state(LIFECYCLE) != Read::Value(false) {
        context.write_state(lease, LIFECYCLE, false)?;
    }
    if context.read_state(ARMED) != Read::Value(false) {
        context.write_state(lease, ARMED, false)?;
    }
    Ok(true)
}

impl Controller {
    // The result is pending until the selected transport accepts the one command.
    fn electric_click(
        &mut self,
        context: &mut dyn Context,
        id: u64,
    ) -> Result<Option<bool>, Failure> {
        if id == 0 || self.stopped {
            return Ok(Some(false));
        }
        let Some(lease) = context.lease() else {
            return Ok(Some(false));
        };
        if context.intent() == Read::Value(false)
            || context.intent() == Read::Unavailable
            || !matches!(
                context.option("intent").as_deref(),
                None | Some("observe" | "on")
            )
            || context.read_state(ARMED) != Read::Value(true)
            || !matches!(
                context.read_state(DISARM),
                Read::Missing | Read::Value(false)
            )
            || context.power_epoch().is_none()
            || !context.transport_ready()
        {
            return Ok(Some(false));
        }
        match context.send(lease, ENABLE)? {
            Transmission::Waiting(_) | Transmission::Pending => Ok(None),
            Transmission::Accepted => Ok(Some(true)),
        }
    }

    fn deadline_expired(&self, now: u64) -> bool {
        self.deadline_ms.is_some_and(|deadline| now >= deadline)
            || self
                .operation_deadline_ms
                .is_some_and(|deadline| now >= deadline)
    }

    fn release(&mut self, context: &mut dyn Context, lease: Lease) -> Result<Progress, Failure> {
        if self.released {
            return Ok(Progress::Idle);
        }
        if !self.releasing {
            self.releasing = true;
            self.reset_attempts();
        }
        if !disarm(context, lease)? {
            return Ok(Progress::Waiting(Wait::State));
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
        match context.feedback("IVI_SOC_MODESET") {
            Read::Value(2) if self.attempts > 0 => {
                context.write_state(lease, DISARM, false)?;
                self.released = true;
                return Ok(Progress::Idle);
            }
            Read::Value(1..=7) => {}
            _ => return Ok(Progress::Waiting(Wait::Feedback)),
        }
        if self.release_failed {
            return Ok(Progress::Waiting(Wait::UserChoice));
        }
        if self.attempts >= 3 || now < self.next_ms {
            return Ok(Progress::Waiting(Wait::Reply));
        }
        self.transmit(context, lease, RELEASE)
    }

    fn transmit(
        &mut self,
        context: &mut dyn Context,
        lease: Lease,
        command: Command,
    ) -> Result<Progress, Failure> {
        let now = context.now_ms();
        match context.send(lease, command)? {
            Transmission::Waiting(wait) => return Ok(Progress::Waiting(wait)),
            Transmission::Pending => {
                self.operation_deadline_ms
                    .get_or_insert(now.saturating_add(10_000));
            }
            Transmission::Accepted => {
                self.operation_deadline_ms
                    .get_or_insert(now.saturating_add(10_000));
                self.deadline_ms.get_or_insert(now.saturating_add(2000));
                self.attempts += 1;
                self.next_ms = now.saturating_add(200);
            }
        }
        Ok(Progress::Waiting(Wait::Reply))
    }

    fn reset_attempts(&mut self) {
        self.attempts = 0;
        self.next_ms = 0;
        self.deadline_ms = None;
        self.operation_deadline_ms = None;
    }
}

impl Agent for Controller {
    fn electric_click_finished(&mut self, lease: Option<Lease>, epoch: Option<u64>) {
        self.electric_gesture = lease
            .zip(epoch)
            .map(|(lease, epoch)| (lease.revision, epoch));
        self.revision = lease.map(|lease| lease.revision);
        self.epoch = epoch;
        self.electric = Some(true);
        self.permit = false;
        self.reset_attempts();
    }

    fn electric_click(
        &mut self,
        context: &mut dyn Context,
        id: u64,
    ) -> Result<Option<bool>, Failure> {
        Controller::electric_click(self, context, id)
    }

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
            self.reset_attempts();
            self.releasing = false;
            self.released = false;
            self.release_failed = false;
        }
        self.revision = Some(lease.revision);
        let option = context.option("intent");
        if option
            .as_deref()
            .is_some_and(|value| !matches!(value, "observe" | "on" | "off"))
        {
            return Err(Failure::InvalidValue);
        }
        let intent = context.intent();
        if intent == Read::Value(false) || option.as_deref() == Some("off") {
            self.permit = false;
            return self.release(context, lease);
        }
        if intent == Read::Unavailable {
            return Ok(Progress::Waiting(Wait::State));
        }
        let Some(pending) = flag(context, DISARM) else {
            return Ok(Progress::Waiting(Wait::State));
        };
        let explicit_on = intent == Read::Value(true) || option.as_deref() == Some("on");
        if pending && !explicit_on {
            self.permit = false;
            return self.release(context, lease);
        }
        if explicit_on && (pending || self.releasing) {
            context.write_state(lease, DISARM, false)?;
            self.releasing = false;
            self.released = false;
            self.release_failed = false;
            self.permit = true;
            self.reset_attempts();
        }
        let mut armed = context.read_state(ARMED);
        if armed == Read::Unavailable {
            return Ok(Progress::Waiting(Wait::State));
        }
        if explicit_on && armed != Read::Value(true) {
            context.write_state(lease, ARMED, true)?;
            armed = Read::Value(true);
        }
        let lifecycle = context.read_state(LIFECYCLE);
        if lifecycle == Read::Unavailable {
            return Ok(Progress::Waiting(Wait::State));
        }
        if armed == Read::Value(false) {
            self.permit = false;
            self.started = true;
            return Ok(Progress::Idle);
        }
        let now = context.now_ms();
        if self.permit && self.deadline_expired(now) {
            self.permit = false;
            return Err(Failure::ReadbackTimeout);
        }
        let Some(epoch) = context.power_epoch() else {
            return Ok(Progress::Waiting(Wait::Feedback));
        };
        if !context.transport_ready() {
            return Ok(Progress::Waiting(Wait::Transport));
        }
        let mode = match context.feedback("IVI_SOC_MODESET") {
            Read::Value(value @ 1..=7) => value,
            _ => return Ok(Progress::Waiting(Wait::Feedback)),
        };
        let forced = mode == 5;
        let electric = matches!(mode, 2 | 5);
        if self.electric_gesture.is_some() {
            if self.electric_gesture == Some((lease.revision, epoch)) && electric {
                return Ok(Progress::Waiting(Wait::UserChoice));
            }
            self.electric_gesture = None;
        }
        if self.epoch != Some(epoch) {
            self.epoch = Some(epoch);
            self.permit = true;
            self.electric = None;
            self.reset_attempts();
        }
        if armed == Read::Missing
            || (!self.started && lifecycle == Read::Value(false) && !explicit_on)
        {
            context.write_state(lease, ARMED, forced)?;
            context.write_state(lease, LIFECYCLE, true)?;
            self.started = true;
            self.permit = false;
            return Ok(if forced && electric {
                Progress::Applied
            } else {
                Progress::Idle
            });
        }
        self.started = true;
        if lifecycle != Read::Value(true) {
            context.write_state(lease, LIFECYCLE, true)?;
        }
        if !electric {
            if self.electric != Some(false) {
                self.reset_attempts();
            }
            self.electric = Some(false);
            self.permit = true;
            return Ok(Progress::Waiting(Wait::Mode));
        }
        if self.electric == Some(false) {
            self.permit = true;
            self.reset_attempts();
        }
        self.electric = Some(true);
        if forced && (!explicit_on || self.attempts > 0) {
            self.permit = false;
            return Ok(Progress::Applied);
        }
        if !self.permit {
            return Ok(Progress::Waiting(Wait::UserChoice));
        }
        if self.attempts >= 3 || now < self.next_ms {
            return Ok(Progress::Waiting(Wait::Reply));
        }
        self.transmit(context, lease, ENABLE)
    }

    fn stop(&mut self, context: &mut dyn StopContext) -> Result<(), Failure> {
        context.write_state(LIFECYCLE, false)?;
        self.stopped = true;
        self.permit = false;
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::native_api::testing::ContextFixture;

    #[test]
    fn explicit_on_requires_an_accepted_command_at_each_new_activation() {
        let mut context = context(Read::Value(true), 5, 2);
        context.intent = Read::Value(true);
        let mut controller = create();
        for activation in 0..3 {
            if activation == 1 {
                context.current_lease = Some(Lease { revision: 2 });
            } else if activation == 2 {
                context.epoch = Some(2);
            }
            assert_eq!(
                controller.step(&mut context),
                Ok(Progress::Waiting(Wait::Reply))
            );
            assert_eq!(context.sent.len(), activation + 1);
            assert_eq!(context.sent.last(), Some(&ENABLE));
            context
                .signals
                .insert("IVI_SOC_MODESET".into(), Read::Unavailable);
            assert_eq!(
                controller.step(&mut context),
                Ok(Progress::Waiting(Wait::Feedback))
            );
            context
                .signals
                .insert("IVI_SOC_MODESET".into(), Read::Value(5));
            for _ in 0..3 {
                assert_eq!(controller.step(&mut context), Ok(Progress::Applied));
            }
            assert_eq!(context.sent.len(), activation + 1);
        }
        context
            .signals
            .insert("IVI_SOC_MODESET".into(), Read::Value(2));
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::UserChoice))
        );
        assert_eq!(context.sent.len(), 3);
    }

    #[test]
    fn a_new_on_sends_its_own_command_after_a_previously_accepted_off() {
        let mut context = context(Read::Value(true), 5, 2);
        context.intent = Read::Value(false);
        let mut controller = create();
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::Reply))
        );
        assert_eq!(context.sent, vec![RELEASE]);
        context.current_lease = Some(Lease { revision: 2 });
        context.intent = Read::Value(true);
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::Reply))
        );
        assert_eq!(context.sent, vec![RELEASE, ENABLE]);
        context
            .signals
            .insert("IVI_SOC_MODESET".into(), Read::Value(5));
        assert_eq!(controller.step(&mut context), Ok(Progress::Applied));
        context
            .signals
            .insert("IVI_SOC_MODESET".into(), Read::Value(2));
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::UserChoice))
        );
        assert_eq!(context.sent, vec![RELEASE, ENABLE]);
    }

    #[test]
    fn observing_an_already_forced_mode_never_invents_an_enable_command() {
        for armed in [Read::Missing, Read::Value(true)] {
            let mut context = context(armed, 5, 2);
            let mut controller = create();
            assert_eq!(controller.step(&mut context), Ok(Progress::Applied));
            context.epoch = Some(2);
            assert_eq!(controller.step(&mut context), Ok(Progress::Applied));
            assert!(context.sent.is_empty());
            assert!(context.submitted.is_empty());
        }
    }

    #[test]
    fn waiting_readiness_does_not_start_the_transmission_deadline() {
        for enabled in [false, true] {
            let mut context = context(Read::Value(true), if enabled { 2 } else { 5 }, 2);
            context.intent = Read::Value(enabled);
            context.waiting_send = Some(Wait::Inputs);
            let mut controller = create();
            for now in [0, 2000, 60000] {
                context.now = now;
                assert_eq!(
                    controller.step(&mut context),
                    Ok(Progress::Waiting(Wait::Inputs))
                );
            }
            assert!(context.submitted.is_empty());
            assert!(context.sent.is_empty());
            context.waiting_send = None;
            context.pending_send = true;
            assert_eq!(
                controller.step(&mut context),
                Ok(Progress::Waiting(Wait::Reply))
            );
            context.now = 69999;
            assert_eq!(
                controller.step(&mut context),
                Ok(Progress::Waiting(Wait::Reply))
            );
            assert_eq!(context.submitted.len(), 1);
            context.now = 70000;
            assert_eq!(controller.step(&mut context), Err(Failure::ReadbackTimeout));
            assert!(context.sent.is_empty());
        }
    }

    #[test]
    fn a_late_backend_can_accept_semantic_commands_without_early_neighbor_storage() {
        for enabled in [false, true] {
            let mut context = context(Read::Value(true), if enabled { 2 } else { 5 }, 2);
            context.intent = Read::Value(enabled);
            context.early = false;
            context.inputs = Read::Unavailable;
            assert_eq!(
                create().step(&mut context),
                Ok(Progress::Waiting(Wait::Reply))
            );
            assert_eq!(context.sent, vec![if enabled { ENABLE } else { RELEASE }]);
        }
    }

    #[test]
    fn semantic_commands_are_closed_and_encode_only_the_matching_state_values() {
        assert_eq!(COMMANDS, &[ENABLE, RELEASE]);
        for (command, enabled) in [(ENABLE, true), (RELEASE, false)] {
            assert_eq!(
                encode_command(&[2, 1, 1], command),
                encode(&[2, 1, 1], enabled)
            );
            assert_eq!(encode_command(&[2, 1], command), None);
            assert_eq!(encode_command(&[2, 4, 1], command), None);
        }
        for state in ["", "HUM_VSP_FUNCTION_SW", "DRIVING_MODE_SET_FB"] {
            assert_eq!(
                encode_command(&[2, 1, 1], Command { state, value: 5 }),
                None
            );
        }
        for value in [-1, 0, 1, 3, 4, 6, 7, 8, i32::MAX] {
            assert_eq!(
                encode_command(
                    &[2, 1, 1],
                    Command {
                        state: "IVI_SOC_MODESET",
                        value
                    }
                ),
                None
            );
        }
    }

    #[test]
    fn an_initial_released_indication_never_skips_the_accepted_off_command() {
        for recovered in [false, true] {
            let mut context = context(Read::Value(!recovered), 2, 2);
            if recovered {
                context.state.insert(DISARM.into(), Read::Value(true));
                context.state.insert(LIFECYCLE.into(), Read::Value(false));
            } else {
                context.intent = Read::Value(false);
            }
            let mut controller = create();
            context.ready = false;
            assert_eq!(
                controller.step(&mut context),
                Ok(Progress::Waiting(Wait::Transport))
            );
            assert!(context.sent.is_empty());
            context.ready = true;
            context.pending_send = true;
            for now in [0, 100, 200] {
                context.now = now;
                assert_eq!(
                    controller.step(&mut context),
                    Ok(Progress::Waiting(Wait::Reply))
                );
                assert_eq!(context.read_state(DISARM), Read::Value(true));
            }
            assert_eq!(context.submitted, vec![RELEASE]);
            assert!(context.sent.is_empty());
            context.pending_send = false;
            context.now = 300;
            assert_eq!(
                controller.step(&mut context),
                Ok(Progress::Waiting(Wait::Reply))
            );
            assert_eq!(context.sent.len(), 1);
            assert_eq!(context.read_state(DISARM), Read::Value(true));
            context
                .signals
                .insert("IVI_SOC_MODESET".into(), Read::Unavailable);
            assert_eq!(
                controller.step(&mut context),
                Ok(Progress::Waiting(Wait::Feedback))
            );
            assert_eq!(context.read_state(DISARM), Read::Value(true));
            context
                .signals
                .insert("IVI_SOC_MODESET".into(), Read::Value(2));
            assert_eq!(controller.step(&mut context), Ok(Progress::Idle));
            assert_eq!(context.read_state(DISARM), Read::Value(false));
            context
                .signals
                .insert("IVI_SOC_MODESET".into(), Read::Value(5));
            for now in [500, 1000, 2000, 3000] {
                context.now = now;
                assert_eq!(controller.step(&mut context), Ok(Progress::Idle));
            }
            assert_eq!(context.sent.len(), 1);
        }
    }

    #[test]
    fn explicit_off_releases_with_durable_disarm_and_requires_exact_readback() {
        assert_eq!(
            encode(&[2, 1, 1], false),
            Some([0x68, 8, 2, 0, 0, 0xf0, 0x2c, 0x24, 0x10, 0])
        );
        let mut context = context(Read::Value(true), 5, 2);
        context.intent = Read::Value(false);
        let mut controller = create();
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::Reply))
        );
        assert_eq!(context.read_state(ARMED), Read::Value(false));
        assert_eq!(context.read_state(DISARM), Read::Value(true));
        assert_eq!(context.sent, vec![RELEASE]);
        context
            .signals
            .insert("IVI_SOC_MODESET".into(), Read::Value(1));
        context.now = 199;
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::Reply))
        );
        assert_eq!(context.read_state(DISARM), Read::Value(true));
        context
            .signals
            .insert("IVI_SOC_MODESET".into(), Read::Value(2));
        assert_eq!(controller.step(&mut context), Ok(Progress::Idle));
        assert_eq!(context.read_state(DISARM), Read::Value(false));
    }

    #[test]
    fn release_waits_for_authority_and_preserves_pending_debt() {
        for unavailable in 0..5 {
            let mut context = context(Read::Value(true), 5, 2);
            context.intent = Read::Value(false);
            let expected = match unavailable {
                0 => {
                    context.state.insert(DISARM.into(), Read::Unavailable);
                    Wait::State
                }
                1 => {
                    context.epoch = None;
                    Wait::Feedback
                }
                2 => {
                    context.ready = false;
                    Wait::Transport
                }
                3 => {
                    context
                        .signals
                        .insert("IVI_SOC_MODESET".into(), Read::Unavailable);
                    Wait::Feedback
                }
                _ => {
                    context.inputs = Read::Unavailable;
                    Wait::Inputs
                }
            };
            assert_eq!(create().step(&mut context), Ok(Progress::Waiting(expected)));
            assert!(context.sent.is_empty());
            if unavailable != 0 {
                assert_eq!(context.read_state(ARMED), Read::Value(false));
                assert_eq!(context.read_state(DISARM), Read::Value(true));
            }
        }
    }

    #[test]
    fn release_is_bounded_and_cancelled_transmissions_never_apply() {
        let mut context = context(Read::Value(true), 5, 2);
        context.intent = Read::Value(false);
        let mut controller = create();
        for now in [0, 199, 200, 399, 400, 1000] {
            context.now = now;
            assert_eq!(
                controller.step(&mut context),
                Ok(Progress::Waiting(Wait::Reply))
            );
        }
        assert_eq!(context.sent.len(), 3);
        context.now = 2000;
        context.ready = false;
        assert_eq!(controller.step(&mut context), Err(Failure::ReadbackTimeout));
        assert_eq!(context.read_state(DISARM), Read::Value(true));
        context.ready = true;
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::UserChoice))
        );
        assert_eq!(context.sent.len(), 3);
        context
            .signals
            .insert("IVI_SOC_MODESET".into(), Read::Value(2));
        assert_eq!(controller.step(&mut context), Ok(Progress::Idle));
        assert_eq!(context.read_state(DISARM), Read::Value(false));

        let mut cancelled = super::tests::context(Read::Value(true), 5, 2);
        cancelled.intent = Read::Value(false);
        cancelled.cancel_send = true;
        assert_eq!(create().step(&mut cancelled), Err(Failure::Cancelled));
        assert!(cancelled.sent.is_empty());
        assert_eq!(cancelled.read_state(DISARM), Read::Value(true));
    }

    #[test]
    fn a_new_on_supersedes_old_release_without_sending_off() {
        let mut context = context(Read::Value(false), 2, 2);
        context.state.insert(DISARM.into(), Read::Value(true));
        context.state.insert(LIFECYCLE.into(), Read::Value(false));
        context.intent = Read::Value(true);
        context.current_lease = Some(Lease { revision: 2 });
        assert_eq!(
            create().step(&mut context),
            Ok(Progress::Waiting(Wait::Reply))
        );
        assert_eq!(context.read_state(DISARM), Read::Value(false));
        assert_eq!(context.read_state(ARMED), Read::Value(true));
        assert_eq!(context.sent, vec![ENABLE]);
    }

    #[test]
    fn pending_release_resumes_after_restart_but_stop_never_sends() {
        let mut context = context(Read::Value(false), 5, 2);
        context.state.insert(DISARM.into(), Read::Value(true));
        context.state.insert(LIFECYCLE.into(), Read::Value(false));
        let mut controller = create();
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::Reply))
        );
        assert_eq!(context.sent, vec![RELEASE]);
        controller.stop(&mut context).unwrap();
        context.now = 200;
        assert_eq!(controller.step(&mut context), Ok(Progress::Idle));
        assert_eq!(context.sent.len(), 1);
        assert_eq!(context.read_state(DISARM), Read::Value(true));
    }

    #[test]
    fn pending_transmission_never_consumes_an_attempt_or_extends_deadline() {
        for enabled in [false, true] {
            let mut context = context(Read::Value(true), if enabled { 2 } else { 5 }, 2);
            context.intent = Read::Value(enabled);
            context.pending_send = true;
            let mut controller = create();
            for now in [0, 100, 200, 400, 1000, 2500, 9999] {
                context.now = now;
                assert_eq!(
                    controller.step(&mut context),
                    Ok(Progress::Waiting(Wait::Reply))
                );
            }
            assert_eq!(
                context.submitted,
                vec![if enabled { ENABLE } else { RELEASE }]
            );
            assert!(context.sent.is_empty());
            context.now = 10_000;
            context
                .signals
                .insert("IVI_SOC_MODESET".into(), Read::Unavailable);
            assert_eq!(controller.step(&mut context), Err(Failure::ReadbackTimeout));
            assert_eq!(context.submitted.len(), 1);
        }
    }

    #[test]
    fn accepted_completion_after_pending_still_allows_bounded_retries() {
        let mut context = context(Read::Value(true), 5, 2);
        context.intent = Read::Value(false);
        context.pending_send = true;
        let mut controller = create();
        for now in [0, 200, 400, 600] {
            context.now = now;
            controller.step(&mut context).unwrap();
        }
        assert_eq!(context.submitted.len(), 1);
        context.pending_send = false;
        for now in [700, 899, 900, 1100, 1300] {
            context.now = now;
            controller.step(&mut context).unwrap();
        }
        assert_eq!(context.sent.len(), 3);
        assert_eq!(context.submitted.len(), 3);
        context.now = 2700;
        assert_eq!(controller.step(&mut context), Err(Failure::ReadbackTimeout));
    }

    #[test]
    fn every_failed_disarm_write_prevents_release() {
        for failure in 1..=3 {
            let mut context = context(Read::Value(true), 5, 2);
            context.intent = Read::Value(false);
            context.fail_write = Some(failure);
            assert_eq!(create().step(&mut context), Err(Failure::StateUnavailable));
            assert!(context.submitted.is_empty());
        }
    }

    #[test]
    fn release_preserves_all_neighbor_values_and_reserved_bits() {
        assert_eq!(PENDING_JOURNALS, &["intent"]);
        for eps in 0..=3 {
            for retention in 0..=3 {
                for propulsion in 0..=3 {
                    assert_eq!(
                        encode(&[eps, retention, propulsion], false),
                        Some([
                            0x68,
                            8,
                            eps,
                            0,
                            0,
                            0xf0,
                            0x2c,
                            (retention << 2) | 0x20,
                            propulsion << 4,
                            0,
                        ])
                    );
                }
            }
        }
        assert_eq!(encode(&[4, 1, 1], false), None);
        assert_eq!(encode(&[2, 4, 1], false), None);
        assert_eq!(encode(&[2, 1, 4], false), None);
    }

    #[test]
    fn scalar_feedback_keeps_soc_and_drive_mode_distinct() {
        let mut soc = [0x9a, 8, 0, 0, 0, 0, 0, 0, 16, 0];
        let mut drive = [0x73, 8, 1, 0, 0, 0, 0, 0, 0, 0];
        assert_eq!(feedback(&soc), Some(("IVI_SOC_MODESET", 5)));
        assert_eq!(feedback(&drive), Some(("DRIVING_MODE_SET_FB", 2)));
        for raw in 0..=7 {
            soc[8] = raw << 2;
            drive[2] = raw;
            let value = i32::from(raw) + 1;
            assert_eq!(
                feedback(&soc),
                (raw < 7).then_some(("IVI_SOC_MODESET", value))
            );
            assert_eq!(feedback(&drive), (raw < 7).then_some(("DRIVING_MODE_SET_FB", value)));
        }
        for frame in [soc, drive] {
            for length in 0..10 {
                assert_eq!(feedback(&frame[..length]), None);
            }
            let mut invalid = frame;
            invalid[1] = 7;
            assert_eq!(feedback(&invalid), None);
        }
        assert_eq!(feedback(&[0x68, 8, 0, 0, 0, 0, 0, 0, 0, 0]), None);
    }

    fn context(armed: Read<bool>, value: i32, mode: i32) -> ContextFixture {
        let mut context = ContextFixture::default();
        context.state.insert(ARMED.into(), armed);
        context.state.insert(LIFECYCLE.into(), Read::Value(true));
        context
            .signals
            .insert("IVI_SOC_MODESET".into(), Read::Value(value));
        context
            .signals
            .insert("DRIVING_MODE_SET_FB".into(), Read::Value(mode));
        context.inputs = Read::Value(vec![2, 1, 1]);
        context
    }

    #[test]
    fn electric_click_requires_current_owner_and_remembered_permission() {
        let mut allowed = context(Read::Value(true), 2, 4);
        let mut controller = Controller::default();
        assert_eq!(controller.electric_click(&mut allowed, 1), Ok(Some(true)));
        assert_eq!(allowed.sent, vec![ENABLE]);
        for case in 0..6 {
            let mut denied = context(Read::Value(true), 2, 4);
            match case {
                0 => denied.current_lease = None,
                1 => {
                    denied.state.insert(ARMED.into(), Read::Value(false));
                }
                2 => {
                    denied.state.insert(DISARM.into(), Read::Value(true));
                }
                3 => denied.intent = Read::Value(false),
                4 => denied.ready = false,
                _ => {
                    denied.options.insert("intent".into(), "invalid".into());
                }
            }
            assert_eq!(
                Controller::default().electric_click(&mut denied, 1),
                Ok(Some(false))
            );
            assert!(denied.sent.is_empty());
        }
    }

    #[test]
    fn drained_electric_waits_for_a_new_mode_cycle_without_erasing_intent() {
        let mut context = context(Read::Value(true), 2, 4);
        let mut controller = create();
        controller.electric_click_finished(context.current_lease, context.epoch);
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::UserChoice))
        );
        assert_eq!(context.state.get(ARMED), Some(&Read::Value(true)));
        assert!(context.sent.is_empty());
        for value in [3, 4, 2] {
            context
                .signals
                .insert("IVI_SOC_MODESET".into(), Read::Value(value));
            controller.step(&mut context).unwrap();
        }
        assert_eq!(context.sent, vec![ENABLE]);
    }

    #[test]
    fn drained_electric_fences_the_current_intent_revision_after_an_older_controller() {
        let mut context = context(Read::Value(true), 2, 4);
        context.intent = Read::Value(true);
        let mut controller = create();
        controller.step(&mut context).unwrap();
        assert_eq!(context.sent, vec![ENABLE]);
        context.current_lease = Some(Lease { revision: 2 });
        controller.electric_click_finished(context.current_lease, context.epoch);
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::UserChoice))
        );
        assert_eq!(context.sent, vec![ENABLE]);
        for value in [3, 4, 2] {
            context
                .signals
                .insert("IVI_SOC_MODESET".into(), Read::Value(value));
            controller.step(&mut context).unwrap();
        }
        assert_eq!(context.sent, vec![ENABLE, ENABLE]);
    }

    #[test]
    fn drained_electric_keeps_its_fence_while_a_new_on_normalizes_old_disarm() {
        let mut context = context(Read::Value(true), 5, 4);
        context.intent = Read::Value(false);
        let mut controller = create();
        controller.step(&mut context).unwrap();
        assert_eq!(context.sent, vec![RELEASE]);
        assert_eq!(context.state.get(DISARM), Some(&Read::Value(true)));
        context.current_lease = Some(Lease { revision: 2 });
        context.intent = Read::Value(true);
        context
            .signals
            .insert("IVI_SOC_MODESET".into(), Read::Value(2));
        controller.electric_click_finished(context.current_lease, context.epoch);
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::UserChoice))
        );
        assert_eq!(context.state.get(DISARM), Some(&Read::Value(false)));
        assert_eq!(context.state.get(ARMED), Some(&Read::Value(true)));
        assert_eq!(context.sent, vec![RELEASE]);
        for value in [3, 4, 2] {
            context
                .signals
                .insert("IVI_SOC_MODESET".into(), Read::Value(value));
            controller.step(&mut context).unwrap();
        }
        assert_eq!(context.sent, vec![RELEASE, ENABLE]);
    }

    #[test]
    fn first_observation_never_treats_unavailable_as_absent() {
        for (actual, expected) in [(5, true), (2, false)] {
            let mut context = context(Read::Missing, actual, 2);
            create().step(&mut context).unwrap();
            assert_eq!(context.read_state(ARMED), Read::Value(expected));
            assert!(context.sent.is_empty());
        }
        let mut context = context(Read::Unavailable, 5, 2);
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
    fn explicit_off_is_durable_and_never_rearmed_from_feedback() {
        let mut context = context(Read::Value(true), 5, 2);
        context.intent = Read::Value(false);
        let mut controller = create();
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::Reply))
        );
        context
            .signals
            .insert("IVI_SOC_MODESET".into(), Read::Value(2));
        assert_eq!(controller.step(&mut context), Ok(Progress::Idle));
        let writes = context.writes.len();
        for mode in [1, 2, 3, 2] {
            context
                .signals
                .insert("DRIVING_MODE_SET_FB".into(), Read::Value(mode));
            assert_eq!(controller.step(&mut context), Ok(Progress::Idle));
        }
        assert_eq!(context.writes.len(), writes);
        assert_eq!(context.read_state(ARMED), Read::Value(false));
        assert_eq!(context.read_state(DISARM), Read::Value(false));
        assert_eq!(context.sent.len(), 1);
    }

    #[test]
    fn disarm_crash_debt_remains_until_all_records_are_confirmed() {
        let mut context = context(Read::Value(true), 5, 2);
        context.options.insert("intent".into(), "off".into());
        context.fail_write = Some(3);
        let mut controller = create();
        assert_eq!(
            controller.step(&mut context),
            Err(Failure::StateUnavailable)
        );
        assert_eq!(context.read_state(DISARM), Read::Value(true));
        context.fail_write = None;
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::Reply))
        );
        assert_eq!(context.read_state(DISARM), Read::Value(true));
        context
            .signals
            .insert("IVI_SOC_MODESET".into(), Read::Value(2));
        assert_eq!(controller.step(&mut context), Ok(Progress::Idle));
        assert_eq!(context.read_state(ARMED), Read::Value(false));
        assert_eq!(context.read_state(DISARM), Read::Value(false));
        assert_eq!(context.sent.len(), 1);
    }

    #[test]
    fn return_to_electric_uses_energy_mode_not_comfort_sport_feedback() {
        let mut context = context(Read::Value(true), 5, 2);
        let mut controller = create();
        assert_eq!(controller.step(&mut context), Ok(Progress::Applied));
        for mode in [3, 4] {
            context
                .signals
                .insert("IVI_SOC_MODESET".into(), Read::Value(mode));
            assert_eq!(
                controller.step(&mut context),
                Ok(Progress::Waiting(Wait::Mode))
            );
        }
        context
            .signals
            .insert("IVI_SOC_MODESET".into(), Read::Value(2));
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::Reply))
        );
        assert_eq!(context.sent.len(), 1);
        context
            .signals
            .insert("IVI_SOC_MODESET".into(), Read::Value(5));
        context.signals.insert("DRIVING_MODE_SET_FB".into(), Read::Value(3));
        assert_eq!(controller.step(&mut context), Ok(Progress::Applied));
        assert_eq!(context.sent.len(), 1);
    }

    #[test]
    fn restore_has_mode_and_input_guards_and_requires_actual_confirmation() {
        let mut context = context(Read::Value(true), 3, 1);
        let mut controller = create();
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::Mode))
        );
        context
            .signals
            .insert("IVI_SOC_MODESET".into(), Read::Value(2));
        context.inputs = Read::Unavailable;
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::Inputs))
        );
        context.inputs = Read::Value(vec![2, 1, 1]);
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::Reply))
        );
        assert_eq!(context.sent.len(), 1);
        context
            .signals
            .insert("IVI_SOC_MODESET".into(), Read::Value(5));
        assert_eq!(controller.step(&mut context), Ok(Progress::Applied));
        context
            .signals
            .insert("IVI_SOC_MODESET".into(), Read::Value(2));
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::UserChoice))
        );
        assert_eq!(context.sent.len(), 1);
    }

    #[test]
    fn cancellation_and_timeout_never_repeat_an_unbounded_restore() {
        let mut cancelled = context(Read::Value(true), 2, 2);
        cancelled.cancel_send = true;
        assert_eq!(create().step(&mut cancelled), Err(Failure::Cancelled));
        assert!(cancelled.sent.is_empty());
        let mut context = context(Read::Value(true), 2, 2);
        let mut controller = create();
        for now in [0, 199, 200, 399, 400, 1000] {
            context.now = now;
            controller.step(&mut context).unwrap();
        }
        assert_eq!(context.sent.len(), 3);
        context.now = 2000;
        assert_eq!(controller.step(&mut context), Err(Failure::ReadbackTimeout));
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::UserChoice))
        );
        assert_eq!(context.sent.len(), 3);
    }

    #[test]
    fn failed_stop_preserves_controller_for_reenable_and_cleanup_retry() {
        let mut context = context(Read::Value(true), 5, 2);
        let mut controller = create();
        assert_eq!(controller.step(&mut context), Ok(Progress::Applied));
        context.fail_write = Some(context.writes.len() + 1);
        assert_eq!(
            controller.stop(&mut context),
            Err(Failure::StateUnavailable)
        );
        context.fail_write = None;
        context.current_lease = Some(Lease { revision: 2 });
        context
            .signals
            .insert("IVI_SOC_MODESET".into(), Read::Value(2));
        assert_eq!(
            controller.step(&mut context),
            Ok(Progress::Waiting(Wait::Reply))
        );
        assert_eq!(context.sent.len(), 1);
        controller.stop(&mut context).unwrap();
        assert_eq!(context.read_state(LIFECYCLE), Read::Value(false));
        assert_eq!(controller.step(&mut context), Ok(Progress::Idle));
        assert_eq!(context.sent.len(), 1);
    }

    #[test]
    fn stopped_controller_is_quiet_and_reenable_adopts_current_choice() {
        let mut context = context(Read::Value(true), 5, 2);
        let mut controller = create();
        controller.step(&mut context).unwrap();
        controller.stop(&mut context).unwrap();
        context
            .signals
            .insert("IVI_SOC_MODESET".into(), Read::Value(2));
        assert_eq!(controller.step(&mut context), Ok(Progress::Idle));
        assert_eq!(create().step(&mut context), Ok(Progress::Idle));
        assert_eq!(context.read_state(ARMED), Read::Value(false));
        assert!(context.sent.is_empty());
    }

    #[test]
    fn missing_or_out_of_range_neighbors_never_form_a_command() {
        for values in [
            (None, Some(1), Some(1)),
            (Some(2), None, Some(1)),
            (Some(2), Some(1), None),
            (Some(4), Some(1), Some(1)),
            (Some(2), Some(4), Some(1)),
            (Some(2), Some(1), Some(4)),
        ] {
            assert!(Inputs::new(values.0, values.1, values.2).is_none());
        }
    }

    #[test]
    fn every_explicit_neighbor_survives_without_touching_reserved_fields() {
        for eps in 0..=3 {
            for retention in 0..=3 {
                for propulsion in 0..=3 {
                    let frame = Inputs::new(Some(eps), Some(retention), Some(propulsion))
                        .unwrap()
                        .command(true);
                    assert_eq!(
                        frame,
                        [
                            0x68,
                            8,
                            eps,
                            0,
                            0,
                            0xf0,
                            0x2c,
                            (retention << 2) | 0x50,
                            propulsion << 4,
                            0
                        ]
                    );
                }
            }
        }
    }

    #[test]
    fn actual_is_feedback_not_the_transmit_echo() {
        let command = Inputs::new(Some(2), Some(1), Some(1))
            .unwrap()
            .command(true);
        assert_eq!(actual(&command), None);
        let mut frame = [0x9a, 8, 0, 0, 0, 0, 0, 0, 4 << 2, 0];
        assert_eq!(actual(&frame), Some(5));
        for length in 0..10 {
            assert_eq!(actual(&frame[..length]), None);
        }
        frame[1] = 7;
        assert_eq!(actual(&frame), None);
        frame[1] = 8;
        frame[8] = 7 << 2;
        assert_eq!(actual(&frame), Some(8));
        assert_eq!(actual(&[0; 11]), None);
    }

    #[test]
    fn registry_entry_uses_exact_inputs_for_both_directions() {
        assert_eq!(FIELDS.len(), 3);
        assert_eq!(
            encode(&[2, 1, 1], true),
            Some([0x68, 8, 2, 0, 0, 0xf0, 0x2c, 0x54, 0x10, 0])
        );
        assert_eq!(
            encode(&[2, 1, 1], false),
            Some([0x68, 8, 2, 0, 0, 0xf0, 0x2c, 0x24, 0x10, 0])
        );
        assert_eq!(encode(&[2, 1], true), None);
        assert_eq!(encode(&[2, 1, 1, 0], true), None);
        assert_eq!(
            feedback(&[0x9a, 8, 0, 0, 0, 0, 0, 0, 16, 0]),
            Some(("IVI_SOC_MODESET", 5))
        );
        assert_eq!(feedback(&[0x9a, 8, 0, 0, 0, 0, 0, 0, 28, 0]), None);
    }

    #[test]
    fn queued_completion_gets_its_own_readback_window() {
        for restore in [false, true] {
            let mut context = context(Read::Value(true), if restore { 2 } else { 5 }, 2);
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
                "IVI_SOC_MODESET".into(),
                Read::Value(if restore { 5 } else { 2 }),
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
            let mut context = context(Read::Value(true), if restore { 2 } else { 5 }, 2);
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
                .insert("IVI_SOC_MODESET".into(), Read::Unavailable);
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
            let mut context = context(Read::Value(true), if restore { 2 } else { 5 }, 2);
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
        let mut context = context(Read::Value(true), 2, 2);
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
        let mut context = context(Read::Value(true), 2, 2);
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

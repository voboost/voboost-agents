package com.qinggan.canbus;

/**
 * Int-keyed vehicle state store shared between {@link CanBusManager} and the
 * qinggan settings {@link com.qinggan.systemservice.QingganSettingsProvider}.
 *
 * <p>The Forced EV agent writes Forced EV via
 * {@code CanBusManager.getInstance().setVehicleState(IVI_SOC_MODESET, 5)} and
 * reads the current mode back via the provider ({@code name=?} / {@code value}).
 * Sharing one store between them makes the {@code 2 -> 5} result observable:
 * after the manager writes {@code 5}, the next provider read for
 * {@code IVI_SOC_MODESET} returns {@code 5}.
 */
public interface VehicleStateStore {

    /** Read the value stored for {@code stateId}, or {@code 0} if unset. */
    int get(int stateId);

    /** Write {@code value} into the {@code stateId} slot. */
    void put(int stateId, int value);
}

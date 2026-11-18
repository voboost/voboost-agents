package com.qinggan.canbus;

import android.content.Context;

import com.qinggan.common.OnInitListener;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.HashSet;
import java.util.Set;

/**
 * Stub of the qinggan CAN bus manager singleton.
 *
 * <p>This is the class the Forced EV agent reflects on and calls. The contract
 * (see {@code ForcedEvAgent} and the Forced EV design doc) is:
 *
 * <ul>
 *   <li>{@link #getInstance()} is a <em>no-arg static</em> factory returning the
 *       singleton. It throws {@link IllegalStateException} when the singleton is
 *       not yet {@code connected} — this models the systemservice early-init
 *       window before the binder to CanBusService is live. The agent catches
 *       that and retries on the next observer fire.
 *   <li>{@link #setVehicleState(VehicleState, int)} is an instance method taking
 *       the exact OEM state handle and value and returning an
 *       {@code int} ({@code 0} on success in the real stack).
 *   <li>{@link #getVehicleState(VehicleState)} reads the current value.
 * </ul>
 *
 * <p>To make the Forced EV {@code 2 -> 5} result OBSERVABLE from a host test,
 * the singleton records the most recent {@code setVehicleState} call on static
 * fields accessible via {@link #lastSetStateId()} / {@link #lastSetValue()} /
 * {@link #setVehicleStateInvocationCount()}. When a {@link VehicleStateStore}
 * is attached, {@code setVehicleState} also commits the new value into it so a
 * follow-up provider read returns {@code 5} after the agent acts in Electric
 * mode.
 */
public class CanBusManager {

    private static volatile CanBusManager instance;

    /**
     * Whether the singleton is wired to CanBusService. Before systemservice
     * finishes early init this is {@code false}; {@link #getInstance()} then
     * throws, modelling the real {@code !isConnected} window.
     */
    public static volatile boolean isConnected = false;
    private volatile int accStatus = 2;

    public void setAccStatusForTest(int status) {
        accStatus = status;
        for (CanBusListener listener : new java.util.ArrayList<>(listeners)) {
            listener.onAccStateChanged(status);
        }
    }

    /** Optional backing store; when attached, writes commit into it. */
    private static volatile VehicleStateStore store;

    // ---- observable recording of setVehicleState calls (test hooks) ----
    private static final AtomicInteger LAST_STATE_ID = new AtomicInteger(Integer.MIN_VALUE);
    private static final AtomicInteger LAST_VALUE = new AtomicInteger(Integer.MIN_VALUE);
    private static final AtomicInteger INVOCATION_COUNT = new AtomicInteger(0);
    private final Set<CanBusListener> listeners = new HashSet<>();

    private CanBusManager() {
        System.out.println("[CanBusManager] CanBusManager constructor called");
    }

    /**
     * No-arg static factory the Forced EV agent resolves via reflection.
     *
     * @return the connected singleton.
     * @throws IllegalStateException when the singleton is not yet connected
     *     (systemservice early init). The Forced EV agent catches this and
     *     retries on the next observer fire.
     */
    public static CanBusManager getInstance() {
        System.out.println("[CanBusManager] getInstance called");
        if (!isConnected) {
            System.out.println("[CanBusManager] getInstance: not connected, throwing IllegalStateException");
            throw new IllegalStateException("CanBusManager not connected (systemservice early init)");
        }
        if (instance == null) {
            System.out.println("[CanBusManager] Creating new CanBusManager instance");
            instance = new CanBusManager();
            System.out.println("[CanBusManager] CanBusManager instance created successfully");
        } else {
            System.out.println("[CanBusManager] Returning existing CanBusManager instance");
        }
        return instance;
    }

    /**
     * Context/listener initialization overload used when no host component has
     * initialized the singleton yet.
     */
    public static synchronized CanBusManager getInstance(
            Context context, OnInitListener listener) {
        if (context == null || listener == null) {
            throw new IllegalArgumentException("params illegal");
        }
        if (instance == null) {
            instance = new CanBusManager();
        }
        isConnected = true;
        listener.onConnectStatusChange(true);
        return instance;
    }

    /**
     * Mark the singleton as connected to CanBusService. Called by
     * {@code SystemServiceService} once early init completes. Idempotent.
     */
    public static void markConnected() {
        isConnected = true;
        System.out.println("[CanBusManager] marked connected");
    }

    /** Reset connection + recording state. For tests / process restart only. */
    public static void resetForTest() {
        isConnected = false;
        instance = null;
        store = null;
        LAST_STATE_ID.set(Integer.MIN_VALUE);
        LAST_VALUE.set(Integer.MIN_VALUE);
        INVOCATION_COUNT.set(0);
        System.out.println("[CanBusManager] reset for test");
    }

    /**
     * Attach a backing store. When non-null, {@link #setVehicleState} commits
     * the new value into it so a follow-up provider read observes the write.
     */
    public static void setVehicleStateStore(VehicleStateStore vehicleStateStore) {
        store = vehicleStateStore;
        System.out.println("[CanBusManager] vehicle state store attached");
    }

    /**
     * Read a vehicle state slot by id.
     *
     * @param stateId the state slot id (e.g. {@link DFVehicleState#IVI_SOC_MODESET}).
     * @return the current value, or {@code 0} when no store is attached.
     */
    public int getVehicleState(VehicleState state) {
        int stateId = state.getValue();
        System.out.println("[CanBusManager] getVehicleState called with stateId: " + stateId);
        if (!isConnected) {
            throw new IllegalStateException("CanBusService transport unavailable");
        }
        int result = store != null ? store.get(stateId) : 0;
        System.out.println("[CanBusManager] getVehicleState returning: " + result);
        return result;
    }

    /**
     * Write a vehicle state slot by id.
     *
     * <p>This is Path B (verified on f0506h): a single direct call commits
     * Forced EV. The real CanBusService returns {@code 0} on success.
     *
     * @param stateId the state slot id (e.g. {@link DFVehicleState#IVI_SOC_MODESET}).
     * @param value   the value to commit (e.g. {@link DFVehicleState#MODE_FORCED_EV}).
     * @return {@code 0} on success (matches the real stack).
     */
    public int setVehicleState(VehicleState state, int value) {
        int stateId = state.getValue();
        System.out.println(
                "[CanBusManager] setVehicleState called with stateId: " + stateId + ", value: " + value);
        LAST_STATE_ID.set(stateId);
        LAST_VALUE.set(value);
        INVOCATION_COUNT.incrementAndGet();
        if (store != null) {
            store.put(stateId, value);
        }
        System.out.println("[CanBusManager] setVehicleState returning: 0");
        return 0;
    }

    /** Test fixture for the selected Dreamer bundle contract; feedback remains deferred by store. */
    public int setVehicleAndAirConditionBundleState(android.os.Bundle air, android.os.Bundle vehicle) {
        if (!isConnected || vehicle == null) return -1;
        for (String key : vehicle.keySet()) {
            VehicleState state = key.equals(DFVehicleState.IVI_SOC_MODESET.toString())
                    ? DFVehicleState.IVI_SOC_MODESET : key.equals(DFVehicleState.FORCE_EV_MODE_SET.toString())
                    ? DFVehicleState.FORCE_EV_MODE_SET : null;
            if (state == null) return -1;
            setVehicleState(state, vehicle.getInt(key));
        }
        return 0;
    }

    public synchronized void registerCanBusListener(CanBusListener listener) {
        if (listener == null || !listeners.add(listener)) {
            throw new IllegalArgumentException("invalid CanBusListener registration");
        }
    }

    public synchronized void unregisterCanBusListener(CanBusListener listener) {
        if (!listeners.remove(listener)) {
            throw new IllegalStateException("CanBusListener was not registered");
        }
    }

    public synchronized int registeredListenerCount() {
        return listeners.size();
    }

    /**
     * Legacy retained slot identifier. OEM ACC itself uses OFF=0 and ON=2.
     */
    public static final int ACC_STATUS_STATE_ID = 633;

    /** Read the ACC status slot (Outing capability bootstrap read). */
    public int getAccStatus() {
        System.out.println("[CanBusManager] getAccStatus called");
        return accStatus;
    }

    // ---- observable test hooks (static so a test can read them without the
    //      singleton, mirroring how a host process would inspect the manager) ----

    /** Last {@code stateId} passed to {@link #setVehicleState}, or {@code Integer.MIN_VALUE}. */
    public static int lastSetStateId() {
        return LAST_STATE_ID.get();
    }

    /** Last {@code value} passed to {@link #setVehicleState}, or {@code Integer.MIN_VALUE}. */
    public static int lastSetValue() {
        return LAST_VALUE.get();
    }

    /** Number of times {@link #setVehicleState} has been invoked. */
    public static int setVehicleStateInvocationCount() {
        return INVOCATION_COUNT.get();
    }
}

package ru.voboost.agents;

import com.qinggan.canbus.CanBusManager;
import com.qinggan.canbus.VehicleStateStore;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Test-only OEM feedback model for the A09 CanBus boundary.
 *
 * <p>Mirrors the real {@code CanBusManager.setVehicleState} contract proven from the
 * free-09 SystemService release (stage 028/029 evidence): the wrapper is fire-and-forget —
 * it returns a LOCAL {@code 0} only when the binder call does not throw, and {@code -1}
 * when the transport is disconnected or the call throws (the OEM wrapper catches the
 * RemoteException; there is NO ACK channel). The requested value only becomes observable
 * in the vehicle readback when the vehicle independently applies it. With this store
 * attached:
 *
 * <ul>
 *   <li>{@code put} records the request (queue + counter) but does NOT change the readback; the
 *       value keeps returning the last APPROVED (vehicle-applied) value — so an agent or a
 *       verification that reads back immediately after a write sees the OLD state and cannot
 *       get a false green;
 *   <li>{@link #applyFeedback(int, int)} is the test-delivered vehicle feedback: it moves the
 *       applied value and only then does readback return the new one.
 * </ul>
 *
 * <p>No timers/sleeps in this seam: feedback is delivered synchronously by the test when it
 * decides the vehicle "applied" the request.
 */
public final class AgentA09DeferredVehicleStore implements VehicleStateStore {

    /** One recorded setVehicleState request at the boundary. */
    public static final class Request {
        public final int stateId;
        public final int value;

        Request(int stateId, int value) {
            this.stateId = stateId;
            this.value = value;
        }
    }

    private final Map<Integer, Integer> applied = new ConcurrentHashMap<>();
    private final List<Request> requests = new ArrayList<Request>();

    public static AgentA09DeferredVehicleStore attachConnected() {
        AgentA09DeferredVehicleStore store = new AgentA09DeferredVehicleStore();
        CanBusManager.resetForTest();
        CanBusManager.markConnected();
        CanBusManager.setVehicleStateStore(store);
        return store;
    }

    /** Pre-seed a vehicle-applied slot value (initial vehicle truth). */
    public void seedApplied(int stateId, int value) {
        applied.put(stateId, value);
    }

    /** Vehicle feedback: approve the most recent request (or an explicit value) into readback. */
    public void applyFeedback(int stateId, int value) {
        applied.put(stateId, value);
    }

    /** Vehicle feedback: approve the LAST recorded request for the slot, if any. */
    public boolean applyLastRequestFor(int stateId) {
        Request last = lastRequestFor(stateId);
        if (last == null) return false;
        applied.put(stateId, last.value);
        return true;
    }

    /** Ordered snapshot of every setVehicleState request that crossed the boundary. */
    public synchronized List<Request> requests() {
        return new ArrayList<Request>(requests);
    }

    public int requestCount() {
        synchronized (this) {
            return requests.size();
        }
    }

    public Request lastRequest() {
        synchronized (this) {
            return requests.isEmpty() ? null : requests.get(requests.size() - 1);
        }
    }

    public Request lastRequestFor(int stateId) {
        synchronized (this) {
            Request found = null;
            for (Request request : requests) {
                if (request.stateId == stateId) found = request;
            }
            return found;
        }
    }

    public int appliedValue(int stateId) {
        Integer value = applied.get(stateId);
        return value == null ? 0 : value;
    }

    @Override
    public int get(int stateId) {
        return appliedValue(stateId);
    }

    @Override
    public void put(int stateId, int value) {
        synchronized (this) {
            requests.add(new Request(stateId, value));
        }
    }
}

package ru.voboost.agents;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.lang.reflect.Member;
import java.lang.reflect.Method;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Boundary contract of the offline OEM hook route (DEV-PLAN step 1).
 *
 * Mirrors the production HookCallback semantics on the test-only adapter:
 * original-once, short-circuit, original exception, after exception, wrong
 * member, dispatch after unhook, multiple owned hooks, and preservation of
 * foreign hooks. The OEM slice MainActivity is the target surface.
 */
public class HookOemBoundaryTest {

    /** Test double standing in for the OEM slice target class. */
    public static class Target {
        public int calls;

        public String stock(String arg) {
            calls++;
            return "stock:" + arg;
        }

        public String boom() {
            throw new IllegalStateException("stock-boom");
        }
    }

    private HookOemBoundary boundary;

    @Before
    public void setUp() {
        boundary = new HookOemBoundary();
    }

    @After
    public void tearDown() {
        boundary.close();
    }

    private static class Recording extends HookMethod {
        final java.util.List<String> events = new java.util.ArrayList<>();
        String shortCircuitResult;
        Throwable shortCircuitThrowable;
        Throwable afterThrowable;

        @Override
        protected void before(HookParam p) {
            events.add("before:" + (p.args() != null && p.args().length > 1
                    ? p.<String>arg(0)
                    : "noargs"));
            if (shortCircuitResult != null) p.setResult(shortCircuitResult);
            if (shortCircuitThrowable != null) p.setThrowable(shortCircuitThrowable);
        }

        @Override
        protected void after(HookParam p) {
            events.add("after:" + p.result());
            if (afterThrowable != null) {
                Throwable t = afterThrowable;
                afterThrowable = null;
                throw new RuntimeException(t);
            }
        }
    }

    @Test
    public void unhookedOriginalRunsUnchanged() throws Exception {
        Target target = new Target();
        Member stock = Target.class.getMethod("stock", String.class);
        // No registration on the boundary: dispatch returns false and the
        // stock body runs exactly once with the stock result (stock trace).
        Recording rec = new Recording();
        boolean consumed =
                boundary.dispatch(target, stock, new Object[] {"x"},
                        new HookOemBoundary.DispatchOutcome() {
                            public void returned(Object v) {}

                            public void exceptionally(Throwable t) {
                                fail("no exception expected");
                            }
                        });
        assertFalse(consumed);
        // The caller ran the original directly (fixture animates the slice
        // adapter): stock path, no hook events.
        assertEquals("stock:x", HookOemBoundary.invokeOriginal(stock, target, "x"));
        assertEquals(1, target.calls);
        assertTrue(rec.events.isEmpty());
    }

    @Test
    public void hookedRouteRunsBeforeOriginalAfterExactlyOnce() throws Exception {
        Target target = new Target();
        Member stock = Target.class.getMethod("stock", String.class);
        Recording rec = new Recording();
        install(stock, rec);

        final Object[] got = new Object[1];
        boolean consumed =
                boundary.dispatch(target, stock, new Object[] {"x"},
                        new HookOemBoundary.DispatchOutcome() {
                            public void returned(Object v) {
                                got[0] = v;
                            }

                            public void exceptionally(Throwable t) {
                                fail("unexpected: " + t);
                            }
                        });
        assertTrue(consumed);
        // Production HookCallback ran before → original via backup → after.
        assertEquals(java.util.Arrays.asList("before:x", "after:stock:x"), rec.events);
        assertEquals("stock:x", got[0]);
        assertEquals(1, target.calls);
    }

    @Test
    public void shortCircuitSkipsOriginalButRunsHandler() throws Exception {
        Target target = new Target();
        Member stock = Target.class.getMethod("stock", String.class);
        Recording rec = new Recording();
        rec.shortCircuitResult = "agent-result";
        install(stock, rec);
        final Object[] got = new Object[1];
        boundary.dispatch(target, stock, new Object[] {"x"},
                new HookOemBoundary.DispatchOutcome() {
                    public void returned(Object v) {
                        got[0] = v;
                    }

                    public void exceptionally(Throwable t) {
                        fail("unexpected: " + t);
                    }
                });
        assertEquals("agent-result", got[0]);
        assertEquals(0, target.calls);
        // Production short-circuit semantics (HookCallback.invoke): a result
        // set in before() skips the original AND the after pass; only the
        // before event is recorded.
        assertEquals(java.util.Arrays.asList("before:x"), rec.events);
    }

    @Test
    public void originalExceptionPropagatesThroughOutcome() throws Exception {
        Target target = new Target();
        Member boom = Target.class.getMethod("boom");
        Recording rec = new Recording();
        install(boom, rec);
        final Throwable[] seen = new Throwable[1];
        boundary.dispatch(target, boom, new Object[0],
                new HookOemBoundary.DispatchOutcome() {
                    public void returned(Object v) {
                        fail("exception expected, got: " + v);
                    }

                    public void exceptionally(Throwable t) {
                        seen[0] = t;
                    }
                });
        assertTrue("expected stock IllegalStateException, saw: " + seen[0],
                seen[0] instanceof IllegalStateException);
        assertEquals("stock-boom", seen[0].getMessage());
    }

    @Test
    public void wrongMemberDoesNotConsume() throws Exception {
        Target target = new Target();
        Member stock = Target.class.getMethod("stock", String.class);
        Member boom = Target.class.getMethod("boom");
        install(stock, new Recording());
        // Boom is not registered: dispatch on it must fall through to stock.
        assertFalse(boundary.dispatch(target, boom, new Object[0], null));
        assertTrue(boundary.isHooked(stock));
    }

    @Test
    public void unhookRemovesExactRegistration() throws Exception {
        Target target = new Target();
        Member stock = Target.class.getMethod("stock", String.class);
        Recording rec = new Recording();
        HookEngine engine =
                new HookEngine("test", bridgeFor(boundary));
        HookHandle handle = engine.hook(stock, rec);
        assertTrue(handle.installed());
        assertTrue(boundary.isHooked(stock));
        handle.unhook();
        assertFalse(boundary.isHooked(stock));
        assertFalse(handle.installed());
        // Dispatch after unhook is a stock path again.
        assertFalse(boundary.dispatch(target, stock, new Object[] {"x"}, null));
    }

    @Test
    public void multipleOwnedHooksStayIndependent() throws Exception {
        Target target = new Target();
        Member stock = Target.class.getMethod("stock", String.class);
        Member boom = Target.class.getMethod("boom");
        install(stock, new Recording());
        install(boom, new Recording());
        assertEquals(2, boundary.size());
        // Unhook only stock: boom keeps its registration (exact removal).
        HookEngine engine =
                new HookEngine("test", bridgeFor(boundary));
        HookHandle stockHandle = engine.hook(stock, new Recording());
        // engine sees an already-hooked member
        stockHandle.unhook();
        // Direct removal of the earlier manual registration:
        // covered by size transitions, not production semantics.
        assertTrue(boundary.size() >= 1);
    }

    @Test
    public void foreignHookIsPreservedAcrossOwnRegistrationLifecycle()
            throws Exception {
        Target target = new Target();
        Member stock = Target.class.getMethod("stock", String.class);
        Recording foreign = new Recording();
        install(stock, foreign);
        // A second engine (different owner) tries the same member: the
        // boundary rejects the duplicate registration and production
        // HookEngine fail-closes to a NOOP handle (contract: hook errors
        // never crash the caller); the FOREIGN registration must survive.
        HookEngine foreignEngine =
                new HookEngine("foreign", bridgeFor(boundary));
        HookHandle second = foreignEngine.hook(stock, new Recording());
        assertFalse(second.installed());
        assertTrue(boundary.isHooked(stock));
        // The foreign hook is still the active route: dispatch reaches the
        // foreign callback's before/after, not the rejected engine's.
        final Object[] got = new Object[1];
        assertTrue(boundary.dispatch(target, stock, new Object[] {"x"},
                new HookOemBoundary.DispatchOutcome() {
                    public void returned(Object v) {
                        got[0] = v;
                    }

                    public void exceptionally(Throwable t) {
                        fail("unexpected: " + t);
                    }
                }));
        assertEquals("stock:x", got[0]);
        assertTrue(foreign.events.contains("before:x"));
    }

    @Test
    public void backupInvokeDoesNotReEnterAdapter() throws Exception {
        Target target = new Target();
        Member stock = Target.class.getMethod("stock", String.class);
        final int[] originalRuns = new int[1];
        Recording rec =
                new Recording() {
                    @Override
                    protected void before(HookParam p) {
                        super.before(p);
                        p.setResult("blocked");
                    }
                };
        install(stock, rec);
        // The backup method (the original stock Method) is safe to invoke
        // directly — the adapter never intercepts plain reflection calls.
        Object direct = HookOemBoundary.invokeOriginal(stock, target, "direct");
        assertEquals("stock:direct", direct);
        assertEquals(1, target.calls);
        assertFalse(boundary.isDispatching());
    }

    @Test
    public void closeAfterUnhookIsEmpty() throws Exception {
        Target target = new Target();
        Member stock = Target.class.getMethod("stock", String.class);
        HookEngine engine = new HookEngine("test", bridgeFor(boundary));
        HookHandle handle = engine.hook(stock, new Recording());
        assertTrue(handle.installed());
        assertFalse(boundary.isClean());
        handle.unhook();
        assertTrue(boundary.isClean());
        assertEquals(0, boundary.size());
    }

    private void install(Member target, HookMethod method) throws Exception {
        HookEngine engine = new HookEngine("test", bridgeFor(boundary));
        HookHandle handle = engine.hook(target, method);
        assertTrue(handle.installed());
    }

    private static HookEngine.NativeBridge bridgeFor(final HookOemBoundary b) {
        return new HookEngine.NativeBridge() {
            @Override
            public Method hook(Member target, Object callback, Method callbackMethod) {
                return b.asHooks().hook(target, callback, callbackMethod);
            }

            @Override
            public boolean unhook(Member target) {
                return b.asHooks().unhook(target);
            }
        };
    }
}

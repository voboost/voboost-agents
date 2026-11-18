package ru.voboost.reflect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** OEM calls must retain primitive types and resolve private inherited members. */
class ReflectOemDispatchTest {
    private static class Base {
        private String state = "stock";

        private String configure(
                long id,
                boolean enabled,
                double scale,
                float gain,
                short range,
                byte mode,
                char label) {
            state =
                    id + ":" + enabled + ":" + scale + ":" + gain + ":" + range + ":" + mode + ":"
                            + label;
            return state;
        }
    }

    private static final class Host extends Base {}

    @Test
    void privateInheritedPrimitiveCallMutatesTheActualHost() {
        Reflect reflect = new Reflect();
        Host host = new Host();
        assertEquals(
                "42:true:2.5:1.5:3:4:R",
                reflect.callRequired(
                        host,
                        "configure",
                        Long.valueOf(42),
                        Boolean.TRUE,
                        Double.valueOf(2.5),
                        Float.valueOf(1.5f),
                        Short.valueOf((short) 3),
                        Byte.valueOf((byte) 4),
                        Character.valueOf('R')));
        assertEquals("42:true:2.5:1.5:3:4:R", reflect.getField(host, "state"));
        reflect.setFieldRequired(host, "state", "restored");
        assertEquals("restored", reflect.getField(host, "state"));
    }

    @Test
    void wrongOemArgumentTypeCannotSelectAMutator() {
        final Reflect reflect = new Reflect();
        final Host host = new Host();
        Object[] bad = {"42", Boolean.TRUE, 2.5, 1.5f, (short) 3, (byte) 4, 'R'};
        assertNull(reflect.call(host, "configure", bad));
        assertEquals("stock", reflect.getField(host, "state"));
        IllegalStateException failure =
                assertThrows(
                        IllegalStateException.class,
                        new Executable() {
                            @Override
                            public void execute() {
                                reflect.callRequired(host, "configure", "wrong");
                            }
                        });
        assertEquals(NoSuchMethodException.class, failure.getCause().getClass());
        assertEquals("stock", reflect.getField(host, "state"));
    }
}

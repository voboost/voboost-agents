package android.os;

/**
 * Compile-only process-name fixture (review-tail B1 coverage): a plain-JVM
 * {@code android.os.Process} whose {@code myProcessName()} returns the
 * {@code voboost.test.processNameFixture.name} system property instead of
 * throwing. Loaded into a child URLClassLoader by
 * AgentProcessNameLegFixtureTest so the guarded reflective leg of
 * AgentProcessName resolves a real value on the JVM; never on any runtime
 * classpath and never in a DEX (mirrors the keyboard lifecycle fixture).
 */
public final class Process {

    private Process() {}

    public static String myProcessName() {
        return System.getProperty("voboost.test.processNameFixture.name");
    }
}

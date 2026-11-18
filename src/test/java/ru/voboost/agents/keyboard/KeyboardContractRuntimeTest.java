package ru.voboost.agents.keyboard;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class KeyboardContractRuntimeTest {
    @Test
    void duplicateReferencesAcrossRegistriesResolveAsOneIdentity() throws Exception {
        Ime service = new Ime();
        Registries registries = new Registries();
        registries.primary.add(service);
        registries.secondary.add(service);

        assertSame(service, KeyboardContractRuntime.selectUniqueImeService(Ime.class, registries));
    }

    @Test
    void distinctLiveImeInstancesAreRejectedAsAmbiguous() {
        Registries registries = new Registries();
        registries.primary.add(new Ime());
        registries.secondary.add(new Ime());

        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() throws Throwable {
                        KeyboardContractRuntime.selectUniqueImeService(Ime.class, registries);
                    }
                });
    }

    @Test
    void absentLifecycleOwnerIsPendingAndSameRegistryCanRecover() throws Exception {
        Registries registries = new Registries();
        assertThrows(
                KeyboardContractRuntime.ReadinessUnavailableException.class,
                new Executable() {
                    @Override
                    public void execute() throws Throwable {
                        KeyboardContractRuntime.selectUniqueImeService(Ime.class, registries);
                    }
                });
        Ime ready = new Ime();
        registries.primary.add(ready);
        assertSame(ready, KeyboardContractRuntime.selectUniqueImeService(Ime.class, registries));
    }

    private static final class Ime {}

    private static final class Registries {
        final List<Object> primary = new ArrayList<>();
        final List<Object> secondary = new ArrayList<>();
    }
}

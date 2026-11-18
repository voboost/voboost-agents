package ru.voboost.agents.settings.engineeringmenu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class SettingsEngineeringMenuCapabilitiesTest {
    static class FakeActivity {
        public boolean isFinishing() {
            return false;
        }

        public boolean isDestroyed() {
            return false;
        }
    }

    static final class FakeMainActivity extends FakeActivity {}

    static final class ExactValidationView {
        public static int VALIDATIONVIEWTYPE;
        private FakeMainActivity activity;

        public void showValidationView() {}

        private void goEngActivity() {}

        private void goClientEngActivity() {}
    }

    static final class WrongShowReturn {
        public static int VALIDATIONVIEWTYPE;
        private FakeMainActivity activity;

        public int showValidationView() {
            return 0;
        }

        private void goEngActivity() {}

        private void goClientEngActivity() {}
    }

    static final class FinalTypeField {
        public static final int VALIDATIONVIEWTYPE = 0;
        private FakeMainActivity activity;

        public void showValidationView() {}

        private void goEngActivity() {}

        private void goClientEngActivity() {}
    }

    static final class PublicDestination {
        public static int VALIDATIONVIEWTYPE;
        private FakeMainActivity activity;

        public void showValidationView() {}

        public void goEngActivity() {}

        private void goClientEngActivity() {}
    }

    static final class WrongActivityField {
        public static int VALIDATIONVIEWTYPE;
        private FakeActivity activity;

        public void showValidationView() {}

        private void goEngActivity() {}

        private void goClientEngActivity() {}
    }

    static final class MissingClientDestination {
        public static int VALIDATIONVIEWTYPE;
        private FakeMainActivity activity;

        public void showValidationView() {}

        private void goEngActivity() {}
    }

    @Test
    void exactA9AndA11CapabilityShapePasses() throws Exception {
        SettingsEngineeringMenuCapabilities resolved =
                SettingsEngineeringMenuCapabilities.resolveForTesting(
                        ExactValidationView.class, FakeMainActivity.class, FakeActivity.class);

        assertEquals("showValidationView", resolved.showValidationView.getName());
        assertEquals("goEngActivity", resolved.goEngActivity.getName());
        assertEquals("goClientEngActivity", resolved.goClientEngActivity.getName());
        assertEquals(FakeMainActivity.class, resolved.activity.getType());
    }

    @Test
    void everyMemberShapeMismatchFailsPreflight() {
        assertRejected(WrongShowReturn.class);
        assertRejected(FinalTypeField.class);
        assertRejected(PublicDestination.class);
        assertRejected(WrongActivityField.class);
        assertRejected(MissingClientDestination.class);
    }

    @Test
    void nonActivityMainClassFailsPreflight() {
        assertThrows(
                ReflectiveOperationException.class,
                new Executable() {
                    @Override
                    public void execute() throws Throwable {
                        SettingsEngineeringMenuCapabilities.resolveForTesting(
                                ExactValidationView.class, FakeMainActivity.class, String.class);
                    }
                });
    }

    private static void assertRejected(Class<?> fixture) {
        assertThrows(
                ReflectiveOperationException.class,
                new Executable() {
                    @Override
                    public void execute() throws Throwable {
                        SettingsEngineeringMenuCapabilities.resolveForTesting(
                                fixture, FakeMainActivity.class, FakeActivity.class);
                    }
                },
                fixture.getSimpleName());
    }
}

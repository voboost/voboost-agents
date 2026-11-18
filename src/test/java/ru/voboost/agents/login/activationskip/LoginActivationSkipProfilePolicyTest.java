package ru.voboost.agents.login.activationskip;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LoginActivationSkipProfilePolicyTest {
    @Test
    void processMustEqualTheDurableLoginProcess() {
        assertTrue(LoginActivationSkipProfilePolicy.isSupportedProcess("com.qinggan.app.login"));
        assertFalse(LoginActivationSkipProfilePolicy.isSupportedProcess(null));
        assertFalse(
                LoginActivationSkipProfilePolicy.isSupportedProcess(
                        "com.qinggan.app.login:remote"));
        assertFalse(LoginActivationSkipProfilePolicy.isSupportedProcess("com.qinggan.app.Login"));
    }

    @Test
    void onlyAnEmptyObjectConfigSliceIsAccepted() {
        assertTrue(LoginActivationSkipProfilePolicy.isExactEmptyConfig("{}"));
        assertTrue(LoginActivationSkipProfilePolicy.isExactEmptyConfig("{ }"));
        assertFalse(LoginActivationSkipProfilePolicy.isExactEmptyConfig(null));
        assertFalse(LoginActivationSkipProfilePolicy.isExactEmptyConfig("[]"));
        assertFalse(LoginActivationSkipProfilePolicy.isExactEmptyConfig("{\"enabled\":true}"));
        assertFalse(LoginActivationSkipProfilePolicy.isExactEmptyConfig("{\"key\":null}"));
        assertFalse(LoginActivationSkipProfilePolicy.isExactEmptyConfig("{\"key\":{}}"));
    }
}

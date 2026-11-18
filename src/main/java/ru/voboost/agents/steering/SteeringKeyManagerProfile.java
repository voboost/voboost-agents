package ru.voboost.agents.steering;

import android.content.Context;

import ru.voboost.agents.*;
import ru.voboost.agents.AgentContext;

/** Package/process capability boundary shared by both steering agents. */
public final class SteeringKeyManagerProfile {
    static final String HOST_PACKAGE = "com.qinggan.keymanager.service";
    private static final SteeringKeyManagerProfile DETECTED =
            new SteeringKeyManagerProfile("translator-sink-capability");

    public final String name;

    private SteeringKeyManagerProfile(String name) {
        this.name = name;
    }

    public static SteeringKeyManagerProfile require(AgentContext context) {
        Context androidContext = context.androidContext();
        if (androidContext == null)
            throw new IllegalStateException("application-context-unavailable");
        if (!HOST_PACKAGE.equals(androidContext.getPackageName())) {
            throw new IllegalStateException(
                    "unexpected host package: " + androidContext.getPackageName());
        }
        return DETECTED;
    }
}

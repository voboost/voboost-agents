package ru.voboost.agents.phone;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

import android.content.Context;

import org.json.JSONObject;

import ru.voboost.agents.Agent;
import ru.voboost.agents.AgentCleanup;
import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;

/** One phone feature with separate number-consumer and structured-name producer targets. */
public final class PhoneAgent implements Agent {
    public static final String ID = "phone";
    public static final String PHONE = "com.qinggan.bluetoothphone";
    public static final String BLUETOOTH = "com.android.bluetooth";
    public static final String POLICY = "com.qinggan.systempolicy";
    private static final String MAIN_UTIL = PHONE + ".util.Util";
    private static final String AAR_UTIL = "com.qinggan.aar_phone.util.Util";
    private static final String PBAP = PHONE + ".logic.manager.PbapProfileManager";
    private static final String BRT = "com.android.bluetooth.pbapclient.BrtPbapClient";
    private final List<HookHandle> handles = new ArrayList<HookHandle>();
    private volatile boolean active;
    private volatile long generation;

    @Override
    public synchronized void start(final AgentContext context) throws Throwable {
        requireConfig(context.config());
        if (!handles.isEmpty() || active) throw new IllegalStateException("phone-already-started");
        Context host = context.androidContext();
        String target = host == null ? "" : host.getPackageName();
        ClassLoader loader = context.targetClassLoader();
        final Method[] methods;
        final Method sync;
        final boolean names;
        final PhoneVcardName vcard;
        final PhoneLookup[] lookups;
        final List<PhonePolicyLookup> policyLookups = new ArrayList<PhonePolicyLookup>();
        PhoneDateFallback dateCandidate = null;
        if (PHONE.equals(target)) {
            methods =
                    new Method[] {numberMethod(loader, MAIN_UTIL), numberMethod(loader, AAR_UTIL)};
            sync = requireMethod(loader, PBAP, "startSync", Void.TYPE, true);
            names = false;
            vcard = null;
            lookups =
                    new PhoneLookup[] {
                        PhoneLookup.resolve(loader, PHONE + ".bean.LocalContactInfo", true),
                        PhoneLookup.resolve(loader, PHONE + ".bean.LocalCallLogInfo", false),
                        PhoneLookup.resolve(
                                loader, "com.qinggan.aar_phone.bean.LocalCallLogInfo", false)
                    };
        } else if (BLUETOOTH.equals(target)) {
            PhoneVcardName resolved = null;
            Method producer;
            try {
                producer = nameMethod(Class.forName(BRT, false, loader));
            } catch (ClassNotFoundException missingA9Producer) {
                resolved = PhoneVcardName.resolve(loader);
                producer = resolved.method;
            }
            vcard = resolved;
            methods = new Method[] {producer};
            sync = null;
            names = true;
            lookups = new PhoneLookup[0];
        } else if (POLICY.equals(target)) {
            for (String owner :
                    new String[] {
                        POLICY + ".infosync.InfoSyncPolicy",
                        POLICY + ".infosyncbyics.InfoSyncByIcsPolicy"
                    }) {
                try {
                    policyLookups.add(PhonePolicyLookup.resolve(loader, owner));
                } catch (ClassNotFoundException absentAlternative) {
                    // A9 exposes the first producer; A11 also exposes the ICS producer.
                }
            }
            if (policyLookups.isEmpty()) throw new IllegalStateException("phone-policy-missing");
            methods = new Method[0];
            sync = null;
            names = false;
            vcard = null;
            lookups = new PhoneLookup[0];
        } else {
            throw new IllegalStateException("phone-unsupported-host");
        }
        if (PHONE.equals(target)) {
            try {
                dateCandidate = PhoneDateFallback.resolve(loader);
                context.clearFault("phone-date");
            } catch (Exception | LinkageError unavailable) {
                context.reportRetryableFault(
                        "phone-date", "phone-date-capability-unavailable", new JSONObject());
            }
        }
        final PhoneDateFallback dates = dateCandidate;
        final long fence = ++generation;
        try {
            for (Method method : methods) {
                HookHandle handle =
                        context.hooker()
                                .hook(
                                        method,
                                        new HookMethod() {
                                            @Override
                                            protected void before(HookParam param)
                                                    throws Throwable {
                                                if (!active || generation != fence) return;
                                                if (vcard != null) {
                                                    String replacement = vcard.format(param.arg(0));
                                                    if (replacement != null)
                                                        param.setResult(replacement);
                                                    return;
                                                }
                                                String input = param.arg(0);
                                                param.setResult(
                                                        names
                                                                ? PhoneName.format(input)
                                                                : preserveNumber(input));
                                            }
                                        });
                if (handle == null || !handle.installed())
                    throw new IllegalStateException("phone-hook-failed");
                handles.add(handle);
            }
            for (final PhoneLookup lookup : lookups) {
                HookHandle handle =
                        context.hooker()
                                .hook(
                                        lookup.method,
                                        new HookMethod() {
                                            @Override
                                            protected void after(HookParam param) throws Throwable {
                                                if (!active
                                                        || generation != fence
                                                        || param.throwable() != null
                                                        || !Boolean.FALSE.equals(param.result()))
                                                    return;
                                                if (lookup.matches(
                                                        param.thiz(), (String) param.arg(0)))
                                                    param.setResult(true);
                                            }
                                        });
                if (handle == null || !handle.installed())
                    throw new IllegalStateException("phone-lookup-hook-failed");
                handles.add(handle);
            }
            for (final PhonePolicyLookup lookup : policyLookups) {
                HookHandle handle =
                        context.hooker()
                                .hook(
                                        lookup.method,
                                        new HookMethod() {
                                            @Override
                                            protected void after(HookParam param) throws Throwable {
                                                if (!active
                                                        || generation != fence
                                                        || param.throwable() != null
                                                        || (param.result() != null
                                                                && !"".equals(param.result())))
                                                    return;
                                                String name =
                                                        lookup.find(
                                                                param.thiz(),
                                                                (String) param.arg(0));
                                                publishPolicyResult(fence, param, name);
                                            }
                                        });
                if (handle == null || !handle.installed())
                    throw new IllegalStateException("phone-policy-hook-failed");
                handles.add(handle);
            }
            if (dates != null) {
                try {
                    HookHandle handle =
                            context.hooker().hook(dates.method, dateHook(dates, context, fence));
                    if (handle != null && handle.installed()) handles.add(handle);
                    else
                        context.reportRetryableFault(
                                "phone-date", "phone-date-hook-unavailable", new JSONObject());
                } catch (Exception | LinkageError unavailable) {
                    context.reportRetryableFault(
                            "phone-date", "phone-date-hook-unavailable", new JSONObject());
                }
            }
            active = true;
            if (sync != null
                    && !context.scheduler()
                            .runOnMainThread(
                                    new Runnable() {
                                        @Override
                                        public void run() {
                                            synchronized (PhoneAgent.this) {
                                                if (!active || generation != fence) return;
                                                try {
                                                    sync.invoke(null);
                                                    context.clearFault("phone-resync");
                                                } catch (Throwable failure) {
                                                    // OEM invocation failures can contain private
                                                    // data; publish only a fixed reason.
                                                    context.reportRetryableFault(
                                                            "phone-resync",
                                                            "phone-resync-failed",
                                                            new JSONObject());
                                                }
                                            }
                                        }
                                    }))
                throw new IllegalStateException("phone-resync-schedule-failed");
            AgentDiagnostics.info(ID, "agent.start", "complete", "target", target);
        } catch (Throwable failure) {
            active = false;
            generation++;
            try {
                AgentCleanup.unhookAllReverse(handles);
            } catch (Throwable cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    HookMethod dateHook(
            final PhoneDateFallback dates, final AgentContext context, final long fence) {
        return new HookMethod() {
            @Override
            protected void before(HookParam param) {
                if (!active || generation != fence) return;
                try {
                    PhoneDateFallback.Result result =
                            dates.evaluate(param.arg(0), param.arg(1), param.arg(2), param.arg(3));
                    synchronized (PhoneAgent.this) {
                        if (active && generation == fence && result.replace)
                            param.setResult(result.value);
                    }
                } catch (Exception failure) {
                    // Formatter/context errors must leave the OEM and core phone paths intact.
                    context.reportRetryableFault(
                            "phone-date", "phone-date-delegation-unavailable", new JSONObject());
                }
            }
        };
    }

    synchronized void publishPolicyResult(long fence, HookParam param, String name) {
        if (active && generation == fence && name != null) param.setResult(name);
    }

    @Override
    public void onConfigChanged(AgentConfig config) {
        requireConfig(config);
    }

    @Override
    public synchronized void stop() {
        active = false;
        generation++;
        AgentCleanup.unhookAllReverse(handles);
    }

    static String preserveNumber(String value) {
        return value == null ? "" : value.trim();
    }

    private static void requireConfig(AgentConfig config) {
        if (config == null || !config.enabled())
            throw new IllegalArgumentException("phone-disabled");
        try {
            JSONObject json = new JSONObject(config.raw());
            // Checkbox agents are enabled by desired-state presence; their config has no options.
            if (json.length() != 0)
                throw new IllegalArgumentException("phone-config-must-be-empty");
        } catch (org.json.JSONException failure) {
            throw new IllegalArgumentException("phone-invalid-config");
        }
    }

    private static Method numberMethod(ClassLoader loader, String owner) throws Exception {
        return requireMethod(loader, owner, "getAmendNumber", String.class, true, String.class);
    }

    private static Method requireMethod(
            ClassLoader loader,
            String owner,
            String name,
            Class<?> result,
            boolean isStatic,
            Class<?>... args)
            throws Exception {
        Method method = Class.forName(owner, false, loader).getDeclaredMethod(name, args);
        if (!Modifier.isPublic(method.getModifiers())
                || Modifier.isStatic(method.getModifiers()) != isStatic
                || method.getReturnType() != result)
            throw new IllegalStateException("phone-wrong-descriptor");
        return method;
    }

    static Method nameMethod(Class<?> owner) throws Exception {
        // Qualify the producer structure before selecting its private converter by descriptor.
        requireFieldType(owner, "android.bluetooth.BluetoothContact");
        requireFieldType(owner, "android.bluetooth.BluetoothCallLog");
        Method selected = null;
        for (Method method : owner.getDeclaredMethods()) {
            int modifiers = method.getModifiers();
            if (!Modifier.isPrivate(modifiers)
                    || Modifier.isStatic(modifiers)
                    || method.getReturnType() != String.class
                    || method.getParameterTypes().length != 1
                    || method.getParameterTypes()[0] != String.class) continue;
            if (selected != null) throw new IllegalStateException("phone-ambiguous-name-converter");
            selected = method;
        }
        if (selected == null) throw new IllegalStateException("phone-missing-name-converter");
        requireCallback(
                owner,
                Integer.TYPE,
                Integer.TYPE,
                String.class,
                Integer.TYPE,
                String.class,
                String.class,
                byte[].class);
        requireCallback(
                owner,
                Integer.TYPE,
                Integer.TYPE,
                String.class,
                String.class,
                String.class,
                String.class);
        return selected;
    }

    private static void requireFieldType(Class<?> owner, String type) {
        int count = 0;
        for (Field field : owner.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers()) && field.getType().getName().equals(type))
                count++;
        }
        if (count != 1) throw new IllegalStateException("phone-producer-field-shape");
    }

    private static void requireCallback(Class<?> owner, Class<?>... types) {
        int count = 0;
        for (Method method : owner.getDeclaredMethods()) {
            if (Modifier.isPrivate(method.getModifiers())
                    && !Modifier.isStatic(method.getModifiers())
                    && method.getReturnType() == Void.TYPE
                    && java.util.Arrays.equals(types, method.getParameterTypes())) count++;
        }
        if (count != 1) throw new IllegalStateException("phone-producer-callback-shape");
    }
}

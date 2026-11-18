package ru.voboost.agents;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import android.app.Application;
import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

/** Generic executor for the closed contract primitives; no scripts or dynamic code are accepted. */
public abstract class AgentContractExecutor implements AgentContractRuntimeProbe {
    private static final Object UNAVAILABLE = new Object();

    public interface ObserverHandle {
        void close();
    }

    public static final class ActionResult {
        private final boolean attempted;
        private final boolean accepted;
        private final boolean retryable;
        private final String resultClass;
        private final Object resultValue;

        private ActionResult(
                boolean attempted,
                boolean accepted,
                boolean retryable,
                String resultClass,
                Object resultValue) {
            this.attempted = attempted;
            this.accepted = accepted;
            this.retryable = retryable;
            this.resultClass = resultClass;
            this.resultValue = resultValue;
        }

        public boolean attempted() {
            return attempted;
        }

        public boolean accepted() {
            return accepted;
        }

        public boolean retryable() {
            return retryable;
        }

        String resultClass() {
            return resultClass;
        }

        Object resultValue() {
            return resultValue;
        }

        static ActionResult pending() {
            return new ActionResult(false, false, true, "not-attempted", "pending");
        }

        static ActionResult terminal() {
            return new ActionResult(false, false, false, "not-attempted", "terminal");
        }

        static ActionResult rejected() {
            return new ActionResult(true, false, false, "unavailable", "unavailable");
        }

        static ActionResult rejected(Object result) {
            return new ActionResult(
                    true,
                    false,
                    false,
                    result == null ? "null" : result.getClass().getSimpleName(),
                    diagnosticScalar(result));
        }

        static ActionResult rejectedFailure(Throwable failure) {
            return new ActionResult(
                    true, false, false, AgentDiagnostics.failureClass(failure), "exception");
        }

        static ActionResult acceptedResult() {
            return new ActionResult(true, true, false, "fixture", "accepted");
        }

        static ActionResult acceptedResult(Object result) {
            return new ActionResult(
                    true,
                    true,
                    false,
                    result == null ? "null" : result.getClass().getSimpleName(),
                    diagnosticScalar(result));
        }
    }

    public static AgentContractExecutor create(AgentContext context) {
        if (context == null) throw new IllegalArgumentException("agent-contract-context-required");
        return new AndroidExecutor(context);
    }

    public abstract ActionResult execute(AgentContractDefinition.ActionDefinition action);

    public ActionResult execute(
            AgentContractDefinition.ActionDefinition action,
            AgentContractResolvedBindings bindings) {
        return execute(action);
    }

    public Object read(
            AgentContractDefinition.ReadDefinition definition,
            AgentContractResolvedBindings bindings) {
        return read(definition);
    }

    long observedAtBootMs() {
        return AgentDiagnostics.bootTimeMs();
    }

    public abstract ObserverHandle observe(
            List<AgentContractDefinition.ReadDefinition> reads, Runnable callback);

    public abstract void close();

    static boolean unavailable(Object value) {
        return value == UNAVAILABLE;
    }

    static Object diagnosticScalar(Object value) {
        if (value instanceof Boolean || value instanceof Number) return value;
        return value == null ? "null" : "redacted";
    }

    protected static Object unavailableValue() {
        return UNAVAILABLE;
    }

    private static final class AndroidExecutor extends AgentContractExecutor {
        private final Object lock = new Object();
        private final AgentContext agentContext;
        private final Map<String, Object> receivers = new HashMap<>();
        private final List<ObserverHandle> observers = new ArrayList<>();
        private boolean closed;

        AndroidExecutor(AgentContext agentContext) {
            this.agentContext = agentContext;
        }

        @Override
        public String packageName() {
            Context context = context();
            if (context != null) return context.getPackageName();
            /* ActivityThread.currentApplication() may return null early in the
             * app lifecycle (before Application.onCreate completes). Fall back
             * to the process name override so contract selection does not fail
             * with package=unavailable on early injection. */
            return processName();
        }

        @Override
        public String processName() {
            String override = agentContext.processNameOverride();
            if (override != null) return override;
            try {
                return Application.getProcessName();
            } catch (Throwable failure) {
                AgentContractFailures.rethrowIfFatal(failure);
                return null;
            }
        }

        @Override
        public AgentRuntimeFacts.Fact runtimeFact(String axis) {
            return agentContext.runtimeFacts().fact(axis);
        }

        @Override
        public boolean hasClass(String name) {
            return resolveClass(name) != null;
        }

        @Override
        public boolean hasResource(String packageName, String type, String name) {
            return resourceId(packageName, type, name) != 0;
        }

        @Override
        public int resourceId(String packageName, String type, String name) {
            Context context = context();
            if (context == null) return 0;
            try {
                return context.getResources().getIdentifier(name, type, packageName);
            } catch (Throwable failure) {
                AgentContractFailures.rethrowIfFatal(failure);
                return 0;
            }
        }

        @Override
        public boolean hasMethod(
                String owner, String name, String descriptor, boolean staticMember) {
            Class<?> type = resolveClass(owner);
            return type != null && declaredMethod(type, name, descriptor, staticMember) != null;
        }

        @Override
        public boolean hasField(
                String owner, String name, String descriptor, boolean staticMember) {
            Class<?> type = resolveClass(owner);
            return type != null && declaredField(type, name, descriptor, staticMember) != null;
        }

        @Override
        public Class<?> resolveClassBinding(String name) {
            return resolveClass(name);
        }

        @Override
        public Constructor<?> resolveConstructorBinding(String owner, String descriptor) {
            Class<?> type = resolveClass(owner);
            return type == null ? null : exactConstructor(type, descriptor);
        }

        @Override
        public Method resolveMethodBinding(
                String owner, String name, String descriptor, boolean staticMember) {
            Class<?> type = resolveClass(owner);
            return type == null ? null : exactMethod(type, name, descriptor, staticMember);
        }

        @Override
        public Method resolveMethodBinding(
                String owner, AgentContractDefinition.MemberSelector selector) {
            Class<?> type = resolveClass(owner);
            return type == null ? null : selectMethod(type, selector);
        }

        @Override
        public Field resolveFieldBinding(
                String owner, String name, String descriptor, boolean staticMember) {
            Class<?> type = resolveClass(owner);
            return type == null ? null : exactField(type, name, descriptor, staticMember);
        }

        @Override
        public Field resolveFieldBinding(
                String owner, AgentContractDefinition.MemberSelector selector) {
            Class<?> type = resolveClass(owner);
            return type == null ? null : selectField(type, selector);
        }

        @Override
        public boolean hasService(String name) {
            Class<?> manager = resolveClass("android.os.ServiceManager");
            if (manager == null) {
                return false;
            }
            try {
                Method check = manager.getDeclaredMethod("checkService", String.class);
                if (!Modifier.isStatic(check.getModifiers())) return false;
                check.setAccessible(true);
                return check.invoke(null, name) != null;
            } catch (Throwable failure) {
                AgentContractFailures.rethrowIfFatal(failure);
                return false;
            }
        }

        @Override
        public Object readStaticFieldMember(
                String owner,
                String name,
                String descriptor,
                String member,
                String memberDescriptor) {
            try {
                Class<?> ownerClass = resolveClass(owner);
                Field field =
                        ownerClass == null ? null : exactField(ownerClass, name, descriptor, true);
                if (field == null) return unavailableValue();
                field.setAccessible(true);
                Object receiver = field.get(null);
                if (receiver == null) return unavailableValue();
                Method getter = exactMethod(receiver.getClass(), member, memberDescriptor, false);
                if (getter == null || getter.getParameterTypes().length != 0) {
                    return unavailableValue();
                }
                getter.setAccessible(true);
                Object result = getter.invoke(receiver);
                return result == null ? unavailableValue() : result;
            } catch (Throwable failure) {
                AgentContractFailures.rethrowIfFatal(failure);
                AgentDiagnostics.debug(
                        "agent-contract",
                        "contract.static-field-member.failure",
                        "UNAVAILABLE",
                        "member",
                        owner + "." + name + "." + member,
                        "failureClass",
                        AgentDiagnostics.failureClass(failure));
                return unavailableValue();
            }
        }

        @Override
        public Object read(AgentContractDefinition.ReadDefinition definition) {
            return read(definition, null);
        }

        @Override
        public Object read(
                AgentContractDefinition.ReadDefinition definition,
                AgentContractResolvedBindings bindings) {
            synchronized (lock) {
                if (closed) return unavailableValue();
            }
            try {
                if (definition.kind == AgentContractDefinition.ReadKind.PROVIDER) {
                    return readProvider(definition);
                }
                if (definition.kind == AgentContractDefinition.ReadKind.INSTANCE_METHOD) {
                    Object receiver =
                            receiver(
                                    definition.receiverOwner,
                                    definition.receiverMethod,
                                    definition.receiverDescriptor,
                                    definition.receiverBinding,
                                    bindings);
                    if (unavailable(receiver)) return unavailableValue();
                    Method method =
                            resolvedMethod(
                                    receiver.getClass(),
                                    definition.invokeMethod,
                                    definition.invokeDescriptor,
                                    false,
                                    definition.invokeBinding,
                                    bindings);
                    if (method == null) return unavailableValue();
                    Object[] arguments = new Object[definition.arguments.size()];
                    for (int index = 0; index < arguments.length; index++) {
                        arguments[index] =
                                resolveArgument(definition.arguments.get(index), bindings);
                        if (unavailable(arguments[index])) return unavailableValue();
                    }
                    method.setAccessible(true);
                    Object result = method.invoke(receiver, arguments);
                    return result == null ? unavailableValue() : result;
                }
                return readStaticField(definition);
            } catch (Throwable failure) {
                AgentContractFailures.rethrowIfFatal(failure);
                AgentDiagnostics.debug(
                        "agent-contract",
                        "contract.read.failure",
                        "UNAVAILABLE",
                        "read",
                        definition.name,
                        "failureClass",
                        AgentDiagnostics.failureClass(failure));
                return unavailableValue();
            }
        }

        @Override
        public ActionResult execute(AgentContractDefinition.ActionDefinition action) {
            return execute(action, null);
        }

        @Override
        public ActionResult execute(
                AgentContractDefinition.ActionDefinition action,
                AgentContractResolvedBindings bindings) {
            synchronized (lock) {
                if (closed) return ActionResult.terminal();
            }
            try {
                Object receiver =
                        receiver(
                                action.receiverOwner,
                                action.receiverMethod,
                                action.receiverDescriptor,
                                action.receiverBinding,
                                bindings);
                if (unavailable(receiver)) return ActionResult.rejected();

                Method method =
                        resolvedMethod(
                                receiver.getClass(),
                                action.invokeMethod,
                                action.invokeDescriptor,
                                false,
                                action.invokeBinding,
                                bindings);
                if (method == null) return ActionResult.rejected();
                Object[] arguments = new Object[action.arguments.size()];
                for (int index = 0; index < action.arguments.size(); index++) {
                    Object argument = resolveArgument(action.arguments.get(index), bindings);
                    if (unavailable(argument)) return ActionResult.rejected();
                    arguments[index] = argument;
                }
                method.setAccessible(true);
                Object result = method.invoke(receiver, arguments);
                boolean accepted = sameScalar(action.acceptedResult, result);
                AgentDiagnostics.debug(
                        "agent-contract",
                        "contract.action.ack",
                        accepted ? "ACCEPTED" : "REJECTED",
                        "action",
                        action.name,
                        "resultClass",
                        result == null ? "null" : result.getClass().getSimpleName(),
                        "result",
                        safeValue(result));
                return accepted
                        ? ActionResult.acceptedResult(result)
                        : ActionResult.rejected(result);
            } catch (Throwable failure) {
                AgentContractFailures.rethrowIfFatal(failure);
                AgentDiagnostics.debug(
                        "agent-contract",
                        "contract.action.failure",
                        "REJECTED",
                        "action",
                        action.name,
                        "failureClass",
                        AgentDiagnostics.failureClass(failure));
                return ActionResult.rejectedFailure(failure);
            }
        }

        @Override
        public ObserverHandle observe(
                List<AgentContractDefinition.ReadDefinition> reads, final Runnable callback) {
            if (reads == null || reads.isEmpty() || callback == null) {
                throw new IllegalArgumentException("agent-contract-observer-input-required");
            }
            final Context context = context();
            if (context == null)
                throw new IllegalStateException("agent-contract-context-unavailable");
            final ContentResolver resolver = context.getContentResolver();
            if (resolver == null)
                throw new IllegalStateException("agent-contract-resolver-unavailable");
            final ContentObserver observer =
                    new ContentObserver(new Handler(Looper.getMainLooper())) {
                        @Override
                        public void onChange(boolean selfChange) {
                            callback.run();
                        }
                    };
            final boolean[] closedHandle = {false};
            final ObserverHandle handle =
                    new ObserverHandle() {
                        @Override
                        public void close() {
                            synchronized (lock) {
                                if (closedHandle[0]) return;
                                resolver.unregisterContentObserver(observer);
                                closedHandle[0] = true;
                                observers.remove(this);
                            }
                        }
                    };
            try {
                for (AgentContractDefinition.ReadDefinition read : reads) {
                    resolver.registerContentObserver(Uri.parse(read.observeUri), false, observer);
                }
                synchronized (lock) {
                    if (closed) {
                        handle.close();
                        throw new IllegalStateException("agent-contract-executor-closed");
                    }
                    observers.add(handle);
                }
                return handle;
            } catch (Throwable failure) {
                AgentContractFailures.rethrowIfFatal(failure);
                try {
                    handle.close();
                } catch (Throwable cleanupFailure) {
                    AgentContractFailures.rethrowIfFatal(cleanupFailure);
                    // The original registration failure remains authoritative.
                }
                throw failure instanceof RuntimeException
                        ? (RuntimeException) failure
                        : new IllegalStateException("agent-contract-observer-failed", failure);
            }
        }

        @Override
        public void close() {
            List<ObserverHandle> owned;
            synchronized (lock) {
                if (closed) return;
                owned = new ArrayList<>(observers);
            }
            RuntimeException failure = null;
            for (ObserverHandle observer : owned) {
                try {
                    observer.close();
                } catch (RuntimeException cleanupFailure) {
                    if (failure == null) failure = cleanupFailure;
                    else failure.addSuppressed(cleanupFailure);
                }
            }
            if (failure == null) {
                synchronized (lock) {
                    receivers.clear();
                    observers.clear();
                    closed = true;
                }
            }
            if (failure != null) throw failure;
        }

        private Context context() {
            synchronized (lock) {
                if (closed) return null;
            }
            return agentContext.androidContext();
        }

        private Class<?> resolveClass(String name) {
            synchronized (lock) {
                if (closed) return null;
            }
            ClassLoader loader = agentContext.targetClassLoader();
            if (loader == null) {
                // Host loader not yet proven: pending, not an unsupported
                // verdict, and never resolved through the system loader.
                return null;
            }
            try {
                return Class.forName(name, false, loader);
            } catch (Throwable failure) {
                AgentContractFailures.rethrowIfFatal(failure);
                return null;
            }
        }

        private Object readProvider(AgentContractDefinition.ReadDefinition provider)
                throws Exception {
            Context context = context();
            if (context == null) return unavailableValue();
            ContentResolver resolver = context.getContentResolver();
            if (resolver == null) return unavailableValue();
            String[] projection = provider.projection.toArray(new String[0]);
            String[] arguments = provider.selectionArgs.toArray(new String[0]);
            Cursor cursor = null;
            try {
                cursor =
                        resolver.query(
                                Uri.parse(provider.uri),
                                projection,
                                provider.selection,
                                arguments,
                                null);
                if (cursor == null || !cursor.moveToFirst()) return unavailableValue();
                int column = cursor.getColumnIndex(provider.resultColumn);
                if (column < 0) return unavailableValue();
                String raw = cursor.getString(column);
                if (raw == null || cursor.moveToNext()) return unavailableValue();
                return parseTyped(raw, provider.type);
            } finally {
                if (cursor != null) cursor.close();
            }
        }

        private Object readStaticField(AgentContractDefinition.ReadDefinition definition)
                throws Exception {
            Class<?> owner = resolveClass(definition.owner);
            Field field =
                    owner == null
                            ? null
                            : exactField(owner, definition.member, definition.descriptor, true);
            if (field == null) return unavailableValue();
            field.setAccessible(true);
            Object value = field.get(null);
            return value == null ? unavailableValue() : value;
        }

        private Object resolveArgument(
                AgentContractDefinition.ArgumentDefinition argument,
                AgentContractResolvedBindings bindings)
                throws Exception {
            if (argument.kind == AgentContractDefinition.ArgumentKind.NULL) return null;
            if (argument.kind == AgentContractDefinition.ArgumentKind.BUNDLE) {
                Bundle bundle = new Bundle();
                for (AgentContractDefinition.BundleEntryDefinition entry : argument.bundleEntries) {
                    Class<?> owner = resolveClass(entry.keyOwner);
                    Field field =
                            owner == null
                                    ? null
                                    : exactField(owner, entry.keyName, entry.keyDescriptor, true);
                    if (field == null) return unavailableValue();
                    field.setAccessible(true);
                    Object key = field.get(null);
                    if (key == null) return unavailableValue();
                    bundle.putInt(key.toString(), entry.value);
                }
                return bundle;
            }
            if (argument.kind != AgentContractDefinition.ArgumentKind.STATIC_FIELD) {
                return argument.accepts(argument.value) ? argument.value : unavailableValue();
            }
            if (argument.bindingRef != null) {
                if (bindings == null) return unavailableValue();
                Field bound = bindings.field(argument.bindingRef);
                if (!argument.descriptor.equals(typeDescriptor(bound.getType()))
                        || !Modifier.isStatic(bound.getModifiers())) return unavailableValue();
                bound.setAccessible(true);
                Object value = bound.get(null);
                return value == null ? unavailableValue() : value;
            }
            Class<?> owner = resolveClass(argument.owner);
            Field field =
                    owner == null
                            ? null
                            : exactField(owner, argument.name, argument.descriptor, true);
            if (field == null) return unavailableValue();
            field.setAccessible(true);
            Object value = field.get(null);
            return value == null ? unavailableValue() : value;
        }

        private Object receiver(
                String ownerName,
                String methodName,
                String descriptor,
                String bindingRef,
                AgentContractResolvedBindings bindings)
                throws Exception {
            String key =
                    bindingRef == null
                            ? ownerName + "#" + methodName + descriptor
                            : "@" + bindingRef;
            synchronized (lock) {
                Object cached = receivers.get(key);
                if (cached != null) return cached;
            }
            Class<?> owner = resolveClass(ownerName);
            Method factory =
                    owner == null
                            ? null
                            : resolvedMethod(
                                    owner, methodName, descriptor, true, bindingRef, bindings);
            if (factory == null) return unavailableValue();
            factory.setAccessible(true);
            Object value = factory.invoke(null);
            if (value == null) return unavailableValue();
            synchronized (lock) {
                if (closed) return unavailableValue();
                receivers.put(key, value);
            }
            return value;
        }

        private Method resolvedMethod(
                Class<?> owner,
                String name,
                String descriptor,
                boolean staticMember,
                String bindingRef,
                AgentContractResolvedBindings bindings) {
            if (bindingRef == null) return exactMethod(owner, name, descriptor, staticMember);
            if (bindings == null) return null;
            Method method = bindings.method(bindingRef);
            boolean valid =
                    descriptor.equals(methodDescriptor(method))
                            && Modifier.isStatic(method.getModifiers()) == staticMember
                            && method.getDeclaringClass().isAssignableFrom(owner);
            AgentDiagnostics.debug(
                    "agent-contract",
                    "contract.binding.reuse",
                    valid ? "MATCH" : "MISMATCH",
                    "binding",
                    bindingRef,
                    "kind",
                    "method",
                    "descriptor",
                    descriptor,
                    "declaringClass",
                    method.getDeclaringClass().getName());
            return valid ? method : null;
        }

        private static Object parseTyped(String raw, AgentContractDefinition.ValueType type) {
            if (type == AgentContractDefinition.ValueType.STRING) return raw;
            if (type == AgentContractDefinition.ValueType.BOOLEAN) {
                if ("true".equals(raw)) return Boolean.TRUE;
                if ("false".equals(raw)) return Boolean.FALSE;
                return unavailableValue();
            }
            if (!raw.matches("-?(?:0|[1-9][0-9]*)")) return unavailableValue();
            try {
                return Integer.valueOf(raw);
            } catch (NumberFormatException failure) {
                return unavailableValue();
            }
        }

        private static Object safeValue(Object value) {
            if (value instanceof Number || value instanceof Boolean) return value;
            return value == null ? "null" : "present-" + value.getClass().getSimpleName();
        }
    }

    static Method exactMethod(
            Class<?> owner, String name, String descriptor, boolean staticMember) {
        Method found = null;
        for (Class<?> type = owner; type != null; type = type.getSuperclass()) {
            for (Method method : type.getDeclaredMethods()) {
                if (!name.equals(method.getName())) continue;
                if (Modifier.isStatic(method.getModifiers()) != staticMember) continue;
                if (!descriptor.equals(methodDescriptor(method))) continue;
                if (found != null) return null;
                found = method;
            }
        }
        return found;
    }

    static Method declaredMethod(
            Class<?> owner, String name, String descriptor, boolean staticMember) {
        for (Method method : owner.getDeclaredMethods()) {
            if (!name.equals(method.getName())) continue;
            if (Modifier.isStatic(method.getModifiers()) != staticMember) continue;
            if (descriptor.equals(methodDescriptor(method))) return method;
        }
        return null;
    }

    static Method selectMethod(Class<?> owner, AgentContractDefinition.MemberSelector selector) {
        Method found = null;
        int candidates = 0;
        for (Class<?> type = owner;
                type != null;
                type =
                        selector.hierarchy == AgentContractDefinition.HierarchyPolicy.SUPERCLASSES
                                ? type.getSuperclass()
                                : null) {
            for (Method method : type.getDeclaredMethods()) {
                if (selector.namePolicy == AgentContractDefinition.NamePolicy.EXACT
                        && !selector.name.equals(method.getName())) continue;
                if (Modifier.isStatic(method.getModifiers()) != selector.staticMember) continue;
                if (!selector.descriptor.equals(methodDescriptor(method))) continue;
                if ((method.getModifiers() & selector.requiredModifiers)
                        != selector.requiredModifiers) continue;
                if ((method.getModifiers() & selector.forbiddenModifiers) != 0) continue;
                candidates++;
                found = method;
            }
        }
        AgentDiagnostics.debug(
                "agent-contract",
                "contract.member.resolve",
                candidates == 1 ? "MATCH" : candidates == 0 ? "MISMATCH" : "AMBIGUOUS",
                "kind",
                "method",
                "owner",
                owner.getName(),
                "namePolicy",
                selector.namePolicy.name(),
                "descriptor",
                selector.descriptor,
                "static",
                selector.staticMember,
                "hierarchy",
                selector.hierarchy.name(),
                "candidates",
                candidates);
        return candidates == 1 ? found : null;
    }

    static Constructor<?> exactConstructor(Class<?> owner, String descriptor) {
        Constructor<?> found = null;
        for (Constructor<?> constructor : owner.getDeclaredConstructors()) {
            if (!descriptor.equals(constructorDescriptor(constructor))) continue;
            if (found != null) return null;
            found = constructor;
        }
        return found;
    }

    static String constructorDescriptor(Constructor<?> constructor) {
        StringBuilder descriptor = new StringBuilder("(");
        for (Class<?> parameter : constructor.getParameterTypes()) {
            descriptor.append(typeDescriptor(parameter));
        }
        return descriptor.append(")V").toString();
    }

    static Field exactField(Class<?> owner, String name, String descriptor, boolean staticMember) {
        Field found = null;
        for (Class<?> type = owner; type != null; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (!name.equals(field.getName())) continue;
                if (Modifier.isStatic(field.getModifiers()) != staticMember) continue;
                if (!descriptor.equals(typeDescriptor(field.getType()))) continue;
                if (found != null) return null;
                found = field;
            }
        }
        return found;
    }

    static Field declaredField(
            Class<?> owner, String name, String descriptor, boolean staticMember) {
        for (Field field : owner.getDeclaredFields()) {
            if (!name.equals(field.getName())) continue;
            if (Modifier.isStatic(field.getModifiers()) != staticMember) continue;
            if (descriptor.equals(typeDescriptor(field.getType()))) return field;
        }
        return null;
    }

    static Field selectField(Class<?> owner, AgentContractDefinition.MemberSelector selector) {
        Field found = null;
        int candidates = 0;
        for (Class<?> type = owner;
                type != null;
                type =
                        selector.hierarchy == AgentContractDefinition.HierarchyPolicy.SUPERCLASSES
                                ? type.getSuperclass()
                                : null) {
            for (Field field : type.getDeclaredFields()) {
                if (selector.namePolicy == AgentContractDefinition.NamePolicy.EXACT
                        && !selector.name.equals(field.getName())) continue;
                if (Modifier.isStatic(field.getModifiers()) != selector.staticMember) continue;
                if (!selector.descriptor.equals(typeDescriptor(field.getType()))) continue;
                if ((field.getModifiers() & selector.requiredModifiers)
                        != selector.requiredModifiers) continue;
                if ((field.getModifiers() & selector.forbiddenModifiers) != 0) continue;
                candidates++;
                found = field;
            }
        }
        AgentDiagnostics.debug(
                "agent-contract",
                "contract.member.resolve",
                candidates == 1 ? "MATCH" : candidates == 0 ? "MISMATCH" : "AMBIGUOUS",
                "kind",
                "field",
                "owner",
                owner.getName(),
                "namePolicy",
                selector.namePolicy.name(),
                "descriptor",
                selector.descriptor,
                "static",
                selector.staticMember,
                "hierarchy",
                selector.hierarchy.name(),
                "candidates",
                candidates);
        return candidates == 1 ? found : null;
    }

    static String methodDescriptor(Method method) {
        StringBuilder descriptor = new StringBuilder("(");
        for (Class<?> parameter : method.getParameterTypes()) {
            descriptor.append(typeDescriptor(parameter));
        }
        return descriptor.append(')').append(typeDescriptor(method.getReturnType())).toString();
    }

    static String typeDescriptor(Class<?> type) {
        if (type.isArray()) return type.getName().replace('.', '/');
        if (!type.isPrimitive()) return "L" + type.getName().replace('.', '/') + ";";
        if (type == void.class) return "V";
        if (type == boolean.class) return "Z";
        if (type == byte.class) return "B";
        if (type == char.class) return "C";
        if (type == short.class) return "S";
        if (type == int.class) return "I";
        if (type == long.class) return "J";
        if (type == float.class) return "F";
        return "D";
    }

    private static boolean sameScalar(Object expected, Object actual) {
        if (expected instanceof Integer && actual instanceof Number) {
            return ((Integer) expected).longValue() == ((Number) actual).longValue();
        }
        return expected != null && expected.equals(actual);
    }
}

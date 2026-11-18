package ru.voboost.agents;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Immutable typed declaration compiled from the authored agent-contract source. */
public final class AgentContractDefinition {
    public enum NamePolicy {
        EXACT,
        IGNORE
    }

    public enum HierarchyPolicy {
        DECLARED_ONLY,
        SUPERCLASSES
    }

    /** Raw-DEX member shape. The source hint is never used when names are ignored. */
    public static final class MemberSelector {
        public final NamePolicy namePolicy;
        public final String name;
        public final String descriptor;
        public final boolean staticMember;
        public final HierarchyPolicy hierarchy;
        public final int requiredModifiers;
        public final int forbiddenModifiers;
        public final boolean requireUnique;

        public MemberSelector(
                NamePolicy namePolicy,
                String name,
                String descriptor,
                boolean staticMember,
                HierarchyPolicy hierarchy,
                int requiredModifiers,
                int forbiddenModifiers,
                boolean requireUnique) {
            this.namePolicy = require(namePolicy, "member-name-policy");
            if (namePolicy == NamePolicy.EXACT && (name == null || name.isEmpty())) {
                throw new IllegalArgumentException("exact-member-name-required");
            }
            if (namePolicy == NamePolicy.IGNORE && name != null) {
                throw new IllegalArgumentException("ignored-member-name-forbidden");
            }
            if (!requireUnique) throw new IllegalArgumentException("unique-member-required");
            if ((requiredModifiers & forbiddenModifiers) != 0) {
                throw new IllegalArgumentException("conflicting-member-modifiers");
            }
            this.name = name;
            this.descriptor = require(descriptor, "member-descriptor");
            this.staticMember = staticMember;
            this.hierarchy = require(hierarchy, "member-hierarchy");
            this.requiredModifiers = requiredModifiers;
            this.forbiddenModifiers = forbiddenModifiers;
            this.requireUnique = true;
        }

        public static MemberSelector exact(String name, String descriptor, boolean staticMember) {
            return new MemberSelector(
                    NamePolicy.EXACT,
                    name,
                    descriptor,
                    staticMember,
                    HierarchyPolicy.DECLARED_ONLY,
                    0,
                    0,
                    true);
        }
    }

    public enum MatchKind {
        ALL_OF,
        ANY_OF,
        NOT,
        PACKAGE,
        PROCESS,
        CLASS,
        METHOD,
        STATIC_METHOD,
        FIELD,
        STATIC_FIELD,
        STATIC_FIELD_VALUE,
        SERVICE,
        RESOURCE,
        PROVIDER_VALUE,
        RUNTIME_FACT
    }

    public enum ReadKind {
        PROVIDER,
        STATIC_FIELD,
        INSTANCE_METHOD
    }

    public enum ValueType {
        INTEGER,
        BOOLEAN,
        STRING
    }

    public enum ArgumentKind {
        STATIC_FIELD,
        INTEGER,
        BOOLEAN,
        STRING,
        NULL,
        BUNDLE
    }

    public enum BindingKind {
        CLASS,
        CONSTRUCTOR,
        METHOD,
        STATIC_METHOD,
        FIELD,
        STATIC_FIELD,
        STATIC_CONSTANT,
        STATIC_STRING_CONSTANT
    }

    /** An allowlisted exact runtime handle requested by an authored contract. */
    public static final class BindingDefinition {
        public final String name;
        public final BindingKind kind;
        public final String owner;
        public final String member;
        public final String descriptor;
        public final Object expected;
        public final String expectedString;
        public final MemberSelector selector;

        public BindingDefinition(
                String name,
                BindingKind kind,
                String owner,
                String member,
                String descriptor,
                Object expected) {
            this.name = require(name, "binding-name");
            this.kind = require(kind, "binding-kind");
            this.owner = require(owner, "binding-owner");
            this.member = member;
            this.descriptor = descriptor;
            this.expected = expected;
            this.expectedString = expected instanceof String ? (String) expected : null;
            this.selector =
                    member == null || descriptor == null
                            ? null
                            : MemberSelector.exact(
                                    member,
                                    descriptor,
                                    kind == BindingKind.STATIC_METHOD
                                            || kind == BindingKind.STATIC_FIELD
                                            || kind == BindingKind.STATIC_CONSTANT
                                            || kind == BindingKind.STATIC_STRING_CONSTANT);
        }

        public BindingDefinition(
                String name,
                BindingKind kind,
                String owner,
                MemberSelector selector,
                Object expected) {
            this.name = require(name, "binding-name");
            this.kind = require(kind, "binding-kind");
            this.owner = require(owner, "binding-owner");
            this.selector = require(selector, "binding-selector");
            this.member = selector.name;
            this.descriptor = selector.descriptor;
            this.expected = expected;
            this.expectedString = expected instanceof String ? (String) expected : null;
        }
    }

    public static final class MatchNode {
        public final MatchKind kind;
        public final List<MatchNode> children;
        public final String owner;
        public final String name;
        public final String descriptor;
        public final String member;
        public final String memberDescriptor;
        public final String read;
        public final Object expected;

        public MatchNode(
                MatchKind kind,
                MatchNode[] children,
                String owner,
                String name,
                String descriptor,
                String member,
                String memberDescriptor,
                String read,
                Object expected) {
            this.kind = require(kind, "match-kind");
            this.children = immutable(children);
            this.owner = owner;
            this.name = name;
            this.descriptor = descriptor;
            this.member = member;
            this.memberDescriptor = memberDescriptor;
            this.read = read;
            this.expected = expected;
        }
    }

    public static final class ReadDefinition {
        public final String name;
        public final ReadKind kind;
        public final String owner;
        public final String member;
        public final String descriptor;
        public final String uri;
        public final List<String> projection;
        public final String selection;
        public final List<String> selectionArgs;
        public final String resultColumn;
        public final ValueType type;
        public final List<Object> allowedValues;
        public final boolean observe;
        public final String observeUri;
        public final String receiverOwner;
        public final String receiverMethod;
        public final String receiverDescriptor;
        public final String invokeMethod;
        public final String invokeDescriptor;
        public final List<ArgumentDefinition> arguments;
        public final String receiverBinding;
        public final String invokeBinding;

        public ReadDefinition(
                String name,
                ReadKind kind,
                String owner,
                String member,
                String descriptor,
                String uri,
                String[] projection,
                String selection,
                String[] selectionArgs,
                String resultColumn,
                ValueType type,
                Object[] allowedValues,
                boolean observe,
                String observeUri) {
            this(
                    name,
                    kind,
                    owner,
                    member,
                    descriptor,
                    uri,
                    projection,
                    selection,
                    selectionArgs,
                    resultColumn,
                    type,
                    allowedValues,
                    observe,
                    observeUri,
                    null,
                    null,
                    null,
                    null,
                    null,
                    new ArgumentDefinition[0]);
        }

        public ReadDefinition(
                String name,
                ReadKind kind,
                String owner,
                String member,
                String descriptor,
                String uri,
                String[] projection,
                String selection,
                String[] selectionArgs,
                String resultColumn,
                ValueType type,
                Object[] allowedValues,
                boolean observe,
                String observeUri,
                String receiverOwner,
                String receiverMethod,
                String receiverDescriptor,
                String invokeMethod,
                String invokeDescriptor,
                ArgumentDefinition[] arguments) {
            this(
                    name,
                    kind,
                    owner,
                    member,
                    descriptor,
                    uri,
                    projection,
                    selection,
                    selectionArgs,
                    resultColumn,
                    type,
                    allowedValues,
                    observe,
                    observeUri,
                    receiverOwner,
                    receiverMethod,
                    receiverDescriptor,
                    invokeMethod,
                    invokeDescriptor,
                    arguments,
                    null,
                    null);
        }

        public ReadDefinition(
                String name,
                ReadKind kind,
                String owner,
                String member,
                String descriptor,
                String uri,
                String[] projection,
                String selection,
                String[] selectionArgs,
                String resultColumn,
                ValueType type,
                Object[] allowedValues,
                boolean observe,
                String observeUri,
                String receiverOwner,
                String receiverMethod,
                String receiverDescriptor,
                String invokeMethod,
                String invokeDescriptor,
                ArgumentDefinition[] arguments,
                String receiverBinding,
                String invokeBinding) {
            this.name = require(name, "read-name");
            this.kind = require(kind, "read-kind");
            this.owner = owner;
            this.member = member;
            this.descriptor = descriptor;
            this.uri = uri;
            this.projection = immutable(projection);
            this.selection = selection;
            this.selectionArgs = immutable(selectionArgs);
            this.resultColumn = resultColumn;
            this.type = require(type, "read-type");
            this.allowedValues = immutable(allowedValues);
            this.observe = observe;
            this.observeUri = observeUri;
            this.receiverOwner = receiverOwner;
            this.receiverMethod = receiverMethod;
            this.receiverDescriptor = receiverDescriptor;
            this.invokeMethod = invokeMethod;
            this.invokeDescriptor = invokeDescriptor;
            this.arguments = immutable(arguments);
            this.receiverBinding = receiverBinding;
            this.invokeBinding = invokeBinding;
        }
    }

    public static final class SemanticDefinition {
        public final String name;
        public final String read;
        public final List<Object> equalsAny;

        public SemanticDefinition(String name, String read, Object[] equalsAny) {
            this.name = require(name, "semantic-name");
            this.read = require(read, "semantic-read");
            this.equalsAny = immutable(equalsAny);
        }
    }

    public static final class ArgumentDefinition {
        public final ArgumentKind kind;
        public final String owner;
        public final String name;
        public final String descriptor;
        public final Object value;
        public final List<BundleEntryDefinition> bundleEntries;

        /** Closed mutation domain; literals compile to a singleton domain. */
        public final List<Object> allowedValues;

        public final String bindingRef;
        public final Integer minimum;
        public final Integer maximum;

        public ArgumentDefinition(
                ArgumentKind kind, String owner, String name, String descriptor, Object value) {
            this.kind = require(kind, "argument-kind");
            this.owner = owner;
            this.name = name;
            this.descriptor = descriptor;
            this.value = value;
            this.bundleEntries = Collections.emptyList();
            this.allowedValues =
                    kind == ArgumentKind.INTEGER
                                    || kind == ArgumentKind.BOOLEAN
                                    || kind == ArgumentKind.STRING
                            ? Collections.singletonList(value)
                            : Collections.emptyList();
            this.bindingRef = null;
            this.minimum = null;
            this.maximum = null;
        }

        public ArgumentDefinition(
                ArgumentKind kind, String descriptor, BundleEntryDefinition[] entries) {
            this.kind = require(kind, "argument-kind");
            this.owner = null;
            this.name = null;
            this.descriptor = descriptor;
            this.value = null;
            this.bundleEntries = immutable(entries);
            this.allowedValues = Collections.emptyList();
            this.bindingRef = null;
            this.minimum = null;
            this.maximum = null;
        }

        public boolean accepts(Object candidate) {
            boolean listed = allowedValues.isEmpty();
            for (Object allowed : allowedValues) {
                if (AgentContractBinding.sameScalar(allowed, candidate)) listed = true;
            }
            if (!listed) return false;
            if (candidate instanceof Number
                    && minimum != null
                    && ((Number) candidate).longValue() < minimum) return false;
            return !(candidate instanceof Number
                    && maximum != null
                    && ((Number) candidate).longValue() > maximum);
        }

        public ArgumentDefinition(String bindingRef, String descriptor) {
            this.kind = ArgumentKind.STATIC_FIELD;
            this.owner = null;
            this.name = null;
            this.descriptor = require(descriptor, "argument-binding-descriptor");
            this.value = null;
            this.bundleEntries = Collections.emptyList();
            this.allowedValues = Collections.emptyList();
            this.bindingRef = require(bindingRef, "argument-binding-ref");
            this.minimum = null;
            this.maximum = null;
        }

        public ArgumentDefinition(
                ArgumentKind kind,
                Object value,
                Object[] allowedValues,
                Integer minimum,
                Integer maximum,
                boolean enforceDomain) {
            if (!enforceDomain)
                throw new IllegalArgumentException("literal-domain-enforcement-required");
            if (kind != ArgumentKind.INTEGER
                    && kind != ArgumentKind.BOOLEAN
                    && kind != ArgumentKind.STRING) {
                throw new IllegalArgumentException("literal-domain-kind-required");
            }
            if ((minimum != null || maximum != null) && kind != ArgumentKind.INTEGER) {
                throw new IllegalArgumentException("integer-range-required");
            }
            if (minimum != null && maximum != null && minimum > maximum) {
                throw new IllegalArgumentException("invalid-literal-range");
            }
            this.kind = kind;
            this.owner = null;
            this.name = null;
            this.descriptor = null;
            this.value = value;
            this.bundleEntries = Collections.emptyList();
            this.allowedValues = immutable(allowedValues);
            this.bindingRef = null;
            this.minimum = minimum;
            this.maximum = maximum;
            if (!accepts(value)) throw new IllegalArgumentException("literal-outside-domain");
        }
    }

    public static final class BundleEntryDefinition {
        public final String keyOwner;
        public final String keyName;
        public final String keyDescriptor;
        public final int value;

        public BundleEntryDefinition(
                String keyOwner, String keyName, String keyDescriptor, int value) {
            this.keyOwner = require(keyOwner, "bundle-key-owner");
            this.keyName = require(keyName, "bundle-key-name");
            this.keyDescriptor = require(keyDescriptor, "bundle-key-descriptor");
            this.value = value;
        }
    }

    public static final class ActionDefinition {
        public final String name;
        public final String receiverOwner;
        public final String receiverMethod;
        public final String receiverDescriptor;
        public final String invokeMethod;
        public final String invokeDescriptor;
        public final List<ArgumentDefinition> arguments;
        public final Object acceptedResult;
        public final String receiverBinding;
        public final String invokeBinding;

        public ActionDefinition(
                String name,
                String receiverOwner,
                String receiverMethod,
                String receiverDescriptor,
                String invokeMethod,
                String invokeDescriptor,
                ArgumentDefinition[] arguments,
                Object acceptedResult) {
            this(
                    name,
                    receiverOwner,
                    receiverMethod,
                    receiverDescriptor,
                    invokeMethod,
                    invokeDescriptor,
                    arguments,
                    acceptedResult,
                    null,
                    null);
        }

        public ActionDefinition(
                String name,
                String receiverOwner,
                String receiverMethod,
                String receiverDescriptor,
                String invokeMethod,
                String invokeDescriptor,
                ArgumentDefinition[] arguments,
                Object acceptedResult,
                String receiverBinding,
                String invokeBinding) {
            this.name = require(name, "action-name");
            this.receiverOwner = require(receiverOwner, "receiver-owner");
            if (receiverBinding == null) require(receiverMethod, "receiver-method");
            if (invokeBinding == null) require(invokeMethod, "invoke-method");
            this.receiverMethod = receiverMethod;
            this.receiverDescriptor = require(receiverDescriptor, "receiver-descriptor");
            this.invokeMethod = invokeMethod;
            this.invokeDescriptor = require(invokeDescriptor, "invoke-descriptor");
            this.arguments = immutable(arguments);
            this.acceptedResult = acceptedResult;
            this.receiverBinding = receiverBinding;
            this.invokeBinding = invokeBinding;
        }
    }

    public static final class VerificationDefinition {
        public final String name;
        public final String read;
        public final String semantic;
        public final int attempts;
        public final int intervalMs;

        public VerificationDefinition(
                String name, String read, String semantic, int attempts, int intervalMs) {
            this.name = require(name, "verification-name");
            this.read = require(read, "verification-read");
            this.semantic = require(semantic, "verification-semantic");
            this.attempts = attempts;
            this.intervalMs = intervalMs;
        }
    }

    private final String feature;
    private final String id;
    private final MatchNode match;
    private final Map<String, SemanticDefinition> semantics;
    private final Map<String, ReadDefinition> reads;
    private final Map<String, ActionDefinition> actions;
    private final Map<String, VerificationDefinition> verifications;
    private final Map<String, BindingDefinition> bindings;

    public AgentContractDefinition(
            String feature,
            String id,
            MatchNode match,
            SemanticDefinition[] semantics,
            ReadDefinition[] reads,
            ActionDefinition[] actions,
            VerificationDefinition[] verifications) {
        this(
                feature,
                id,
                match,
                semantics,
                reads,
                actions,
                verifications,
                new BindingDefinition[0]);
    }

    public AgentContractDefinition(
            String feature,
            String id,
            MatchNode match,
            SemanticDefinition[] semantics,
            ReadDefinition[] reads,
            ActionDefinition[] actions,
            VerificationDefinition[] verifications,
            BindingDefinition[] bindings) {
        this.feature = require(feature, "feature");
        this.id = require(id, "contract-id");
        this.match = require(match, "contract-match");
        this.semantics = semanticIndex(semantics);
        this.reads = readIndex(reads);
        this.actions = actionIndex(actions);
        this.verifications = verificationIndex(verifications);
        this.bindings = bindingIndex(bindings);
    }

    public String feature() {
        return feature;
    }

    public String id() {
        return id;
    }

    public MatchNode match() {
        return match;
    }

    SemanticDefinition semantic(String name) {
        return require(semantics, name, "semantic");
    }

    ReadDefinition read(String name) {
        return require(reads, name, "read");
    }

    ActionDefinition action(String name) {
        return require(actions, name, "action");
    }

    boolean hasAction(String name) {
        return name != null && actions.containsKey(name);
    }

    VerificationDefinition verification(String name) {
        return require(verifications, name, "verification");
    }

    public Map<String, BindingDefinition> bindings() {
        return bindings;
    }

    List<ReadDefinition> observableReads() {
        List<ReadDefinition> result = new ArrayList<>();
        for (ReadDefinition read : reads.values()) {
            if (read.kind == ReadKind.PROVIDER && read.observe) result.add(read);
        }
        return Collections.unmodifiableList(result);
    }

    private static <T> T require(T value, String reason) {
        if (value == null)
            throw new IllegalArgumentException("agent-contract-" + reason + "-required");
        return value;
    }

    private static <T> T require(Map<String, T> values, String name, String kind) {
        T value = values.get(name);
        if (value == null)
            throw new IllegalArgumentException("unknown-contract-" + kind + ":" + name);
        return value;
    }

    private static Map<String, SemanticDefinition> semanticIndex(SemanticDefinition[] values) {
        LinkedHashMap<String, SemanticDefinition> result = new LinkedHashMap<>();
        for (SemanticDefinition value : values) putUnique(result, value.name, value);
        return Collections.unmodifiableMap(result);
    }

    private static Map<String, ReadDefinition> readIndex(ReadDefinition[] values) {
        LinkedHashMap<String, ReadDefinition> result = new LinkedHashMap<>();
        for (ReadDefinition value : values) putUnique(result, value.name, value);
        return Collections.unmodifiableMap(result);
    }

    private static Map<String, ActionDefinition> actionIndex(ActionDefinition[] values) {
        LinkedHashMap<String, ActionDefinition> result = new LinkedHashMap<>();
        for (ActionDefinition value : values) putUnique(result, value.name, value);
        return Collections.unmodifiableMap(result);
    }

    private static Map<String, VerificationDefinition> verificationIndex(
            VerificationDefinition[] values) {
        LinkedHashMap<String, VerificationDefinition> result = new LinkedHashMap<>();
        for (VerificationDefinition value : values) putUnique(result, value.name, value);
        return Collections.unmodifiableMap(result);
    }

    private static Map<String, BindingDefinition> bindingIndex(BindingDefinition[] values) {
        LinkedHashMap<String, BindingDefinition> result = new LinkedHashMap<>();
        for (BindingDefinition value : values) putUnique(result, value.name, value);
        return Collections.unmodifiableMap(result);
    }

    private static <T> void putUnique(Map<String, T> result, String name, T value) {
        if (result.put(name, value) != null) {
            throw new IllegalArgumentException("duplicate-agent-contract-definition:" + name);
        }
    }

    private static <T> List<T> immutable(T[] values) {
        ArrayList<T> result = new ArrayList<>();
        if (values != null) Collections.addAll(result, values);
        return Collections.unmodifiableList(result);
    }
}

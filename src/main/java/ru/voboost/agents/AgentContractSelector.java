package ru.voboost.agents;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Generic exact-one selector over immutable declarations and read-only runtime probes. */
public final class AgentContractSelector {
    public AgentContractSelection select(
            String feature, AgentContractRuntimeProbe probe, AgentContractCatalog catalog) {
        return select(feature, probe, catalog, true);
    }

    AgentContractSelection revalidate(
            String feature, AgentContractRuntimeProbe probe, AgentContractCatalog catalog) {
        return select(feature, probe, catalog, true);
    }

    private AgentContractSelection select(
            String feature,
            AgentContractRuntimeProbe probe,
            AgentContractCatalog catalog,
            boolean retainResolvedBindings) {
        if (feature == null || probe == null || catalog == null) {
            throw new IllegalArgumentException("contract-selection-input-required");
        }
        AgentDiagnostics.info(
                feature,
                "contract.selection.start",
                "checking",
                "feature",
                feature,
                "sourceSha256",
                catalog.sourceSha256(),
                "contracts",
                catalog.contracts().size());
        if (!feature.equals(catalog.feature())) {
            return finish(
                    feature,
                    new AgentContractSelection(
                            AgentContractSelection.Status.UNSUPPORTED,
                            "contract-feature-mismatch",
                            null,
                            probe,
                            catalog),
                    0,
                    0);
        }
        List<AgentContractDefinition> matches = new ArrayList<>();
        Map<String, AgentContractResolvedBindings> resolvedMatches = new LinkedHashMap<>();
        int pending = 0;
        for (int index = 0; index < catalog.contracts().size(); index++) {
            AgentContractDefinition definition = catalog.contracts().get(index);
            String path = "$.contracts[" + index + "].match";
            AgentDiagnostics.info(
                    feature,
                    "contract.selection.contract",
                    "checking",
                    "contract",
                    definition.id(),
                    "path",
                    path);
            Match result =
                    matches(definition.match(), definition, probe, feature, definition.id(), path);
            AgentDiagnostics.info(
                    feature,
                    "contract.selection.contract",
                    result.name(),
                    "contract",
                    definition.id(),
                    "path",
                    path);
            if (result == Match.MATCH) {
                AgentContractResolvedBindings bindings =
                        resolveBindings(
                                definition,
                                probe,
                                feature,
                                definition.id(),
                                index,
                                retainResolvedBindings);
                if (bindings != null) {
                    matches.add(definition);
                    if (retainResolvedBindings) resolvedMatches.put(definition.id(), bindings);
                }
            } else if (result == Match.PENDING) pending++;
        }
        if (matches.size() > 1) {
            return finish(
                    feature,
                    new AgentContractSelection(
                            AgentContractSelection.Status.AMBIGUOUS,
                            "contract-ambiguous-match",
                            null,
                            probe,
                            catalog),
                    matches.size(),
                    pending);
        }
        if (pending > 0) {
            return finish(
                    feature,
                    new AgentContractSelection(
                            AgentContractSelection.Status.PENDING,
                            "contract-probe-pending",
                            null,
                            probe,
                            catalog),
                    matches.size(),
                    pending);
        }
        if (matches.isEmpty()) {
            return finish(
                    feature,
                    new AgentContractSelection(
                            AgentContractSelection.Status.UNSUPPORTED,
                            "contract-no-match",
                            null,
                            probe,
                            catalog),
                    0,
                    0);
        }
        return finish(
                feature,
                new AgentContractSelection(
                        AgentContractSelection.Status.SELECTED,
                        "contract-selected",
                        matches.get(0),
                        probe,
                        catalog,
                        retainResolvedBindings
                                ? resolvedMatches.get(matches.get(0).id())
                                : new AgentContractResolvedBindings(
                                        java.util.Collections.<String, Object>emptyMap())),
                1,
                0);
    }

    private static AgentContractResolvedBindings resolveBindings(
            AgentContractDefinition definition,
            AgentContractRuntimeProbe probe,
            String feature,
            String contract,
            int contractIndex,
            boolean retainResolvedBindings) {
        Map<String, Object> resolved =
                retainResolvedBindings ? new LinkedHashMap<String, Object>() : null;
        boolean allPassed = true;
        for (AgentContractDefinition.BindingDefinition binding : definition.bindings().values()) {
            Object handle = null;
            boolean passed = false;
            try {
                switch (binding.kind) {
                    case CLASS:
                        handle = probe.resolveClassBinding(binding.owner);
                        passed = handle != null;
                        break;
                    case CONSTRUCTOR:
                        handle = probe.resolveConstructorBinding(binding.owner, binding.descriptor);
                        passed = handle != null;
                        break;
                    case METHOD:
                    case STATIC_METHOD:
                        handle = probe.resolveMethodBinding(binding.owner, binding.selector);
                        passed = handle != null;
                        break;
                    case FIELD:
                    case STATIC_FIELD:
                    case STATIC_CONSTANT:
                    case STATIC_STRING_CONSTANT:
                        boolean staticMember =
                                binding.kind != AgentContractDefinition.BindingKind.FIELD;
                        handle = probe.resolveFieldBinding(binding.owner, binding.selector);
                        passed = handle != null;
                        if (passed
                                && (binding.kind
                                                == AgentContractDefinition.BindingKind
                                                        .STATIC_CONSTANT
                                        || binding.kind
                                                == AgentContractDefinition.BindingKind
                                                        .STATIC_STRING_CONSTANT)) {
                            Field field = (Field) handle;
                            if (!Modifier.isFinal(field.getModifiers())) passed = false;
                            else {
                                field.setAccessible(true);
                                Object value = field.get(null);
                                passed = AgentContractBinding.sameScalar(binding.expected, value);
                            }
                        }
                        break;
                    default:
                        passed = false;
                }
                if (passed && handle instanceof java.lang.reflect.AccessibleObject) {
                    ((java.lang.reflect.AccessibleObject) handle).setAccessible(true);
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                passed = false;
            }
            AgentDiagnostics.info(
                    feature,
                    "contract.selection.binding",
                    passed ? "MATCH" : "MISMATCH",
                    "contract",
                    contract,
                    "binding",
                    binding.name,
                    "path",
                    "$.contracts[" + contractIndex + "].bindings." + binding.name,
                    "kind",
                    binding.kind.name(),
                    "namePolicy",
                    binding.selector == null ? "none" : binding.selector.namePolicy.name(),
                    "descriptor",
                    binding.descriptor,
                    "failureClass",
                    passed ? "none" : "unresolved-or-ambiguous");
            if (passed) {
                if (retainResolvedBindings) resolved.put(binding.name, handle);
            } else {
                allPassed = false;
            }
        }
        return allPassed
                ? new AgentContractResolvedBindings(
                        retainResolvedBindings
                                ? resolved
                                : java.util.Collections.<String, Object>emptyMap())
                : null;
    }

    private static Match matches(
            AgentContractDefinition.MatchNode node,
            AgentContractDefinition definition,
            AgentContractRuntimeProbe probe,
            String feature,
            String contract,
            String path) {
        try {
            return matchesChecked(node, definition, probe, feature, contract, path);
        } catch (RuntimeException failure) {
            return probeFailure(node, feature, contract, path, failure);
        } catch (LinkageError failure) {
            return probeFailure(node, feature, contract, path, failure);
        }
    }

    private static Match matchesChecked(
            AgentContractDefinition.MatchNode node,
            AgentContractDefinition definition,
            AgentContractRuntimeProbe probe,
            String feature,
            String contract,
            String path) {
        switch (node.kind) {
            case ALL_OF:
                boolean allPending = false;
                for (int index = 0; index < node.children.size(); index++) {
                    Match child =
                            matches(
                                    node.children.get(index),
                                    definition,
                                    probe,
                                    feature,
                                    contract,
                                    path + ".allOf[" + index + "]");
                    if (child == Match.MISMATCH) {
                        logSkipped(
                                node.children,
                                index + 1,
                                feature,
                                contract,
                                path + ".allOf",
                                "allOf-prior-mismatch");
                        return logged(
                                feature,
                                contract,
                                path,
                                "allOf",
                                "aggregate",
                                null,
                                Match.MISMATCH);
                    }
                    if (child == Match.PENDING) allPending = true;
                }
                return logged(
                        feature,
                        contract,
                        path,
                        "allOf",
                        "aggregate",
                        null,
                        allPending ? Match.PENDING : Match.MATCH);
            case ANY_OF:
                boolean anyPending = false;
                for (int index = 0; index < node.children.size(); index++) {
                    Match child =
                            matches(
                                    node.children.get(index),
                                    definition,
                                    probe,
                                    feature,
                                    contract,
                                    path + ".anyOf[" + index + "]");
                    if (child == Match.MATCH) {
                        logSkipped(
                                node.children,
                                index + 1,
                                feature,
                                contract,
                                path + ".anyOf",
                                "anyOf-prior-match");
                        return logged(
                                feature, contract, path, "anyOf", "aggregate", null, Match.MATCH);
                    }
                    if (child == Match.PENDING) anyPending = true;
                }
                return logged(
                        feature,
                        contract,
                        path,
                        "anyOf",
                        "aggregate",
                        null,
                        anyPending ? Match.PENDING : Match.MISMATCH);
            case NOT:
                Match child =
                        matches(
                                node.children.get(0),
                                definition,
                                probe,
                                feature,
                                contract,
                                path + ".not");
                Match negated =
                        child == Match.PENDING
                                ? Match.PENDING
                                : child == Match.MATCH ? Match.MISMATCH : Match.MATCH;
                return logged(feature, contract, path, "not", "aggregate", null, negated);
            case PACKAGE:
                String packageName = probe.packageName();
                return logged(
                        feature,
                        contract,
                        path,
                        "package",
                        node.name,
                        safeValue(packageName),
                        result(node.name.equals(packageName)));
            case PROCESS:
                String processName = probe.processName();
                return logged(
                        feature,
                        contract,
                        path,
                        "process",
                        node.name,
                        safeValue(processName),
                        result(node.name.equals(processName)));
            case CLASS:
                Match classResult = result(probe.hasClass(node.name));
                return logged(
                        feature,
                        contract,
                        path,
                        "class",
                        node.name,
                        classResult == Match.MATCH,
                        classResult);
            case METHOD:
            case STATIC_METHOD:
                boolean staticMethod = node.kind == AgentContractDefinition.MatchKind.STATIC_METHOD;
                Match methodResult =
                        result(
                                probe.hasMethod(
                                        node.owner, node.name, node.descriptor, staticMethod));
                return logged(
                        feature,
                        contract,
                        path,
                        staticMethod ? "staticMethod" : "method",
                        member(node),
                        methodResult == Match.MATCH,
                        methodResult);
            case FIELD:
            case STATIC_FIELD:
                boolean staticField = node.kind == AgentContractDefinition.MatchKind.STATIC_FIELD;
                Match fieldResult =
                        result(probe.hasField(node.owner, node.name, node.descriptor, staticField));
                return logged(
                        feature,
                        contract,
                        path,
                        staticField ? "staticField" : "field",
                        member(node),
                        fieldResult == Match.MATCH,
                        fieldResult);
            case SERVICE:
                Match serviceResult = probe.hasService(node.name) ? Match.MATCH : Match.PENDING;
                return logged(
                        feature,
                        contract,
                        path,
                        "service",
                        node.name,
                        serviceResult == Match.MATCH,
                        serviceResult);
            case RESOURCE:
                int resourceId = probe.resourceId(node.owner, node.descriptor, node.name);
                Match resourceResult =
                        result(
                                node.expected == null
                                        ? resourceId != 0
                                        : AgentContractBinding.sameScalar(
                                                node.expected, Integer.valueOf(resourceId)));
                return logged(
                        feature,
                        contract,
                        path,
                        "resource",
                        node.owner
                                + ":"
                                + node.descriptor
                                + "/"
                                + node.name
                                + (node.expected == null ? " present" : "=" + node.expected),
                        resourceId,
                        resourceResult);
            case STATIC_FIELD_VALUE:
                Object fieldValue =
                        probe.readStaticFieldMember(
                                node.owner,
                                node.name,
                                node.descriptor,
                                node.member,
                                node.memberDescriptor);
                Match valueResult =
                        result(AgentContractBinding.sameScalar(node.expected, fieldValue));
                return logged(
                        feature,
                        contract,
                        path,
                        "staticFieldValue",
                        node.name + "." + node.member + "=" + node.expected,
                        safeValue(fieldValue),
                        valueResult);
            case PROVIDER_VALUE:
                AgentContractDefinition.ReadDefinition read = definition.read(node.read);
                Object observed = probe.read(read);
                if (observed == null || AgentContractExecutor.unavailable(observed)) {
                    return logged(
                            feature,
                            contract,
                            path,
                            "providerValue",
                            node.read,
                            "unavailable",
                            Match.PENDING);
                }
                Match providerResult = result(AgentContractBinding.isAllowed(read, observed));
                return logged(
                        feature,
                        contract,
                        path,
                        "providerValue",
                        node.read,
                        safeValue(observed),
                        providerResult);
            case RUNTIME_FACT:
                AgentRuntimeFacts.Fact fact = probe.runtimeFact(node.name);
                if (fact == null || !fact.isKnown()) {
                    return logged(
                            feature,
                            contract,
                            path,
                            "runtimeFact",
                            node.name + "=" + node.expected,
                            fact == null ? "invalid-axis" : fact.unknownReason().wireName(),
                            Match.PENDING);
                }
                Match factResult =
                        result(AgentContractBinding.sameScalar(node.expected, fact.value()));
                return logged(
                        feature,
                        contract,
                        path,
                        "runtimeFact",
                        node.name + "=" + node.expected,
                        safeValue(fact.value()),
                        factResult);
            default:
                return logged(
                        feature,
                        contract,
                        path,
                        node.kind.name(),
                        "closed-kind",
                        null,
                        Match.MISMATCH);
        }
    }

    private static Match probeFailure(
            AgentContractDefinition.MatchNode node,
            String feature,
            String contract,
            String path,
            Throwable failure) {
        AgentDiagnostics.info(
                feature,
                "contract.selection.exception",
                "PENDING",
                "contract",
                contract,
                "path",
                path,
                "kind",
                node.kind.name(),
                "failureClass",
                AgentDiagnostics.failureClass(failure));
        return Match.PENDING;
    }

    private static Match result(boolean matches) {
        return matches ? Match.MATCH : Match.MISMATCH;
    }

    private static AgentContractSelection finish(
            String feature, AgentContractSelection selection, int matches, int pending) {
        AgentDiagnostics.info(
                feature,
                "contract.selection.finish",
                selection.status().name(),
                "reason",
                selection.reason(),
                "matches",
                matches,
                "pending",
                pending,
                "selected",
                selection.selectedId() == null ? "none" : selection.selectedId());
        return selection;
    }

    private static Match logged(
            String feature,
            String contract,
            String path,
            String kind,
            Object expected,
            Object actual,
            Match result) {
        AgentDiagnostics.info(
                feature,
                "contract.selection.predicate",
                result.name(),
                "contract",
                contract,
                "path",
                path,
                "kind",
                kind,
                "expected",
                expected,
                "actual",
                actual);
        return result;
    }

    private static void logSkipped(
            List<AgentContractDefinition.MatchNode> children,
            int start,
            String feature,
            String contract,
            String path,
            String cause) {
        for (int index = start; index < children.size(); index++) {
            AgentContractDefinition.MatchNode child = children.get(index);
            AgentDiagnostics.info(
                    feature,
                    "contract.selection.predicate",
                    "SKIPPED",
                    "contract",
                    contract,
                    "path",
                    path + "[" + index + "]",
                    "kind",
                    child.kind.name(),
                    "cause",
                    cause);
        }
    }

    private static String member(AgentContractDefinition.MatchNode definition) {
        return definition.owner + "." + definition.name + definition.descriptor;
    }

    private static Object safeValue(Object value) {
        if (value == null || AgentContractExecutor.unavailable(value)) return "unavailable";
        if (value instanceof Number || value instanceof Boolean) return value;
        if (value instanceof String)
            return ((String) value).length() <= 96 ? value : "present-String";
        return "present-" + value.getClass().getSimpleName();
    }

    private enum Match {
        MATCH,
        MISMATCH,
        PENDING
    }
}

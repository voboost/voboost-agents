package ru.voboost.agents.launcher.apps;

import ru.voboost.agents.*;

/** Scoped after-result projection for owned installed-package tokens. */
public final class LauncherAppsBeanFactoryHook {
    public interface IconReadiness {
        boolean ready(String packageName, int screen, long generation);
    }

    public interface BeanCreator {
        Object createInstalledBean(String packageName) throws Throwable;
    }

    private final LauncherAppsLoadScope loadScope;
    private final LauncherAppsItemRegistry registry;
    private final BeanCreator beanCreator;
    private final IconReadiness icons;
    private final LauncherAppsFirstProjectionEvidence evidence;
    private final LauncherAppsFirstEmittedEvidence emittedEvidence;

    public LauncherAppsBeanFactoryHook(
            LauncherAppsLoadScope loadScope,
            LauncherAppsItemRegistry registry,
            BeanCreator beanCreator) {
        this(loadScope, registry, null, beanCreator);
    }

    public LauncherAppsBeanFactoryHook(
            LauncherAppsLoadScope loadScope,
            LauncherAppsItemRegistry registry,
            IconReadiness icons,
            BeanCreator beanCreator) {
        this(loadScope, registry, icons, beanCreator, new LauncherAppsFirstProjectionEvidence());
    }

    LauncherAppsBeanFactoryHook(
            LauncherAppsLoadScope loadScope,
            LauncherAppsItemRegistry registry,
            IconReadiness icons,
            BeanCreator beanCreator,
            LauncherAppsFirstProjectionEvidence evidence) {
        this(
                loadScope,
                registry,
                icons,
                beanCreator,
                evidence,
                new LauncherAppsFirstEmittedEvidence());
    }

    LauncherAppsBeanFactoryHook(
            LauncherAppsLoadScope loadScope,
            LauncherAppsItemRegistry registry,
            IconReadiness icons,
            BeanCreator beanCreator,
            LauncherAppsFirstProjectionEvidence evidence,
            LauncherAppsFirstEmittedEvidence emittedEvidence) {
        if (loadScope == null
                || registry == null
                || beanCreator == null
                || evidence == null
                || emittedEvidence == null) {
            throw new IllegalArgumentException("factory-hook-input-required");
        }
        this.loadScope = loadScope;
        this.registry = registry;
        this.beanCreator = beanCreator;
        this.icons = icons;
        this.evidence = evidence;
        this.emittedEvidence = emittedEvidence;
    }

    public Object project(String token, int screenId, Object oemResult) throws Throwable {
        LauncherAppsSnapshot snapshot = loadScope.current();
        if (snapshot == null || token == null || screenId < 0) return oemResult;

        if (snapshot.ownsToken(screenId, token)) {
            LauncherAppsInstalledAppDescriptor descriptor = snapshot.catalog().get(token);
            if (descriptor == null) return null;
            // Claim before any readiness, creation or registration call can throw.
            boolean first = evidence.claim(snapshot, descriptor.packageName(), screenId);
            boolean ready = false;
            try {
                ready =
                        icons != null
                                && icons.ready(
                                        descriptor.packageName(), screenId, snapshot.generation());
                if (icons != null && !ready) {
                    if (first)
                        evidence.report(
                                descriptor.packageName(),
                                screenId,
                                snapshot.generation(),
                                false,
                                false,
                                "deferred");
                    return null;
                }
                Object installed =
                        oemResult == null ? beanCreator.createInstalledBean(token) : oemResult;
                if (installed != null)
                    registry.register(installed, descriptor, snapshot.generation(), screenId);
                if (first)
                    evidence.report(
                            descriptor.packageName(),
                            screenId,
                            snapshot.generation(),
                            ready,
                            installed != null,
                            installed == null ? "deferred" : "emitted");
                if (installed != null
                        && emittedEvidence.claim(snapshot, descriptor.packageName(), screenId))
                    emittedEvidence.report(
                            descriptor.packageName(), screenId, snapshot.generation(), ready);
                return installed;
            } catch (Throwable failure) {
                if (first)
                    evidence.report(
                            descriptor.packageName(),
                            screenId,
                            snapshot.generation(),
                            ready,
                            false,
                            "failed");
                throw failure;
            }
        }

        return oemResult;
    }
}

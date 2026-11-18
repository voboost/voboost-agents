package ru.voboost.agents.launcher.apps;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import org.json.JSONObject;

import ru.voboost.agents.Agent;
import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.agents.AgentEntry;
import ru.voboost.agents.AgentEvents;
import ru.voboost.agents.AgentScheduler;
import ru.voboost.agents.AgentStopMode;
import ru.voboost.ui.ButtonSpec;
import ru.voboost.ui.CheckboxSpec;
import ru.voboost.ui.Events;
import ru.voboost.ui.Lang;
import ru.voboost.ui.Panel;
import ru.voboost.ui.RadioSpec;
import ru.voboost.ui.Registration;
import ru.voboost.ui.SectionSpec;

/** Applications contribution; native inventory reads and ACK polling never block the UI. */
public final class LauncherApplicationsAgent implements Agent {
    private static final long ACK_TIMEOUT_MS = 10000L;
    private static final long INVENTORY_TIMEOUT_MS = 30000L;

    interface Clock {
        long now();
    }

    private final Clock clock;

    public LauncherApplicationsAgent() {
        this(
                new Clock() {
                    @Override
                    public long now() {
                        return android.os.SystemClock.elapsedRealtime();
                    }
                });
    }

    LauncherApplicationsAgent(Clock clock) {
        this.clock = clock;
    }

    private final Map<String, Pending> pending = new HashMap<>();
    private AgentContext context;
    private LauncherAppsConfig config;
    private LauncherApplicationsInventory.Snapshot inventory;
    private AgentScheduler.Task worker;
    private Registration registration;
    private Registration languageListener;
    private boolean running;
    private String rendered;
    private Pending pendingDensity;
    private int requestedDensity;
    private long inventoryWaitStarted;
    private boolean inventoryFailed;
    private long inventoryAttempt;
    private final java.util.Set<String> expanded = new java.util.HashSet<>();
    private final Map<String, PreferencePending> pendingPreferences = new HashMap<>();

    static final class PreferencePending {
        final Pending operation;
        final int density;
        final String display;
        final String key;

        PreferencePending(long request, int density, String display, long deadline) {
            this(request, density, display, "densityDpi", deadline);
        }

        PreferencePending(long request, int density, String display, String key, long deadline) {
            this.operation = new Pending(request, true, deadline);
            this.density = density;
            this.display = display;
            this.key = key;
        }

        LauncherAppsConfig.AppPreference overlay(LauncherAppsConfig.AppPreference current) {
            return new LauncherAppsConfig.AppPreference(
                    "densityDpi".equals(key)
                            ? LauncherAppsConfig.Density.fromDpi(density)
                            : current.density(),
                    "displayMode".equals(key)
                            ? LauncherAppsConfig.DisplayMode.fromWire(display)
                            : current.displayMode());
        }

        boolean matches(LauncherAppsConfig.AppPreference current) {
            return "densityDpi".equals(key)
                    ? current.densityDpi() == density
                    : current.displayMode().wireName().equals(display);
        }
    }

    static final class Pending {
        long request;
        long deadline;
        final boolean visible;
        boolean confirmed;
        long savedRevision;

        void saved(String receipt) {
            if (receipt == null) return;
            try {
                JSONObject value = new JSONObject(receipt);
                if (value.getLong("requestId") == request
                        && ("saved".equals(value.getString("disposition"))
                                || "replayed".equals(value.getString("disposition"))))
                    savedRevision = Math.max(savedRevision, value.getLong("userRevision"));
            } catch (org.json.JSONException invalid) {
                // A malformed response cannot establish owner durability.
            }
        }

        boolean completed;
        boolean failed;
        boolean notified;
        long retryAt;
        long backoff = 15000L;
        long completedGeneration = -1L;
        long acknowledgementGeneration = -1L;
        int attempts = 1;
        String sectionKind;
        String identity;

        Pending(long request, boolean visible) {
            this(request, visible, android.os.SystemClock.elapsedRealtime() + ACK_TIMEOUT_MS);
        }

        Pending(long request, boolean visible, long deadline) {
            this.request = request;
            this.visible = visible;
            this.deadline = deadline;
        }

        boolean supersededBy(long generation) {
            return completed
                    && !failed
                    && completedGeneration >= 0L
                    && generation > completedGeneration;
        }

        PendingState state(boolean current, boolean rejected, long now) {
            if (confirmed && current == visible) return PendingState.APPLIED;
            return rejected || now >= deadline ? PendingState.FAILED : PendingState.WAIT;
        }
    }

    enum PendingState {
        WAIT,
        APPLIED,
        FAILED
    }

    @Override
    public synchronized void start(final AgentContext value) {
        if (running) throw new IllegalStateException("launcher-applications-already-started");
        config = LauncherAppsConfigParser.parse(value.config());
        context = value;
        running = true;
        inventoryWaitStarted = clock.now();
        inventoryFailed = false;
        inventoryAttempt++;
        languageListener =
                value.ui()
                        .on(
                                "ui-qinggan",
                                "locale-changed",
                                new Consumer<String>() {
                                    @Override
                                    public void accept(String language) {
                                        publish();
                                    }
                                });
        publish();
        value.scheduler()
                .retry(
                        new AgentScheduler.RetryPolicy(Integer.MAX_VALUE, 2000L),
                        new AgentScheduler.RetryStep() {
                            @Override
                            public AgentScheduler.Decision step() {
                                synchronized (LauncherApplicationsAgent.this) {
                                    if (!running) return AgentScheduler.Decision.STOP;
                                }
                                LauncherApplicationsInventory.Snapshot latest =
                                        LauncherApplicationsInventory.read(
                                                LauncherApplicationsInventory.NATIVE);
                                synchronized (LauncherApplicationsAgent.this) {
                                    if (!running) return AgentScheduler.Decision.STOP;
                                    updateInventory(latest);
                                }
                                pollPending();
                                synchronized (LauncherApplicationsAgent.this) {
                                    if (!running) return AgentScheduler.Decision.STOP;
                                    publish();
                                }
                                return AgentScheduler.Decision.RETRY;
                            }
                        },
                        new AgentScheduler.TaskRegistration() {
                            @Override
                            public void registered(AgentScheduler.Task task) {
                                worker = task;
                            }
                        });
    }

    @Override
    public synchronized void onConfigChanged(AgentConfig replacement) {
        LauncherAppsConfig parsed = LauncherAppsConfigParser.parse(replacement);
        if (!running) return;
        long generation = AgentEntry.codeDocumentGeneration();
        java.util.Iterator<Map.Entry<String, Pending>> changes = pending.entrySet().iterator();
        while (changes.hasNext())
            if (changes.next().getValue().supersededBy(generation)) changes.remove();
        config = parsed;
        publish();
    }

    @Override
    public AgentStopMode stopMode() {
        return AgentStopMode.IN_PLACE;
    }

    @Override
    public synchronized void stop() {
        running = false;
        inventoryAttempt++;
        if (languageListener != null) languageListener.close();
        languageListener = null;
        if (worker != null) worker.cancel();
        worker = null;
        pending.clear();
        pendingDensity = null;
        expanded.clear();
        pendingPreferences.clear();
        inventory = null;
        rendered = null;
        context = null;
        if (registration != null) registration.close();
        registration = null;
    }

    private synchronized void publish() {
        if (!running) return;
        if (inventory == null) {
            if (registration != null) registration.close();
            registration = null;
            rendered = null;
            return;
        }
        String language = language();
        String fingerprint =
                language
                        + ":"
                        + config.hashCode()
                        + ":"
                        + expanded.hashCode()
                        + ":"
                        + pending.toString()
                        + ":"
                        + pendingDensity
                        + ":"
                        + requestedDensity
                        + ":"
                        + pendingPreferences
                        + ":"
                        + inventoryFailed
                        + ":"
                        + (inventory == null
                                ? "waiting"
                                : inventory.identity + ":" + inventory.revision);
        if (fingerprint.equals(rendered)) return;
        Panel panel =
                panel(
                        inventory,
                        config,
                        pending,
                        language,
                        new Selection() {
                            @Override
                            public void select(String identity, boolean visible) {
                                submit(identity, visible);
                            }

                            @Override
                            public void expand(String identity, boolean value) {
                                synchronized (LauncherApplicationsAgent.this) {
                                    if (!running) return;
                                    if (value) expanded.add(identity);
                                    else expanded.remove(identity);
                                    publish();
                                }
                            }

                            @Override
                            public void action(String identity, boolean uninstall) {
                                applicationAction(identity, uninstall);
                            }

                            @Override
                            public void selectPreference(
                                    String identity, int density, String display, String key) {
                                submitPreference(identity, density, display, key);
                            }

                            @Override
                            public void selectDensity(int density) {
                                submitDensity(density);
                            }

                            @Override
                            public void selectSection(String kind, boolean visible) {
                                submitSection(kind, visible);
                            }

                            @Override
                            public void reloadInventory() {
                                synchronized (LauncherApplicationsAgent.this) {
                                    inventoryWaitStarted = clock.now();
                                    inventoryFailed = false;
                                    inventoryAttempt++;
                                    publish();
                                }
                            }
                        },
                        expanded,
                        pendingDensity == null ? null : Integer.valueOf(requestedDensity),
                        pendingPreferences,
                        inventoryFailed);
        if (pendingDensity != null && pendingDensity.completed)
            ((RadioSpec) panel.sections().get(0).fields().get(0)).enabled(true);
        Registration previous = registration;
        registration =
                context.ui()
                        .show("settings", "applications")
                        .position(11)
                        .title(
                                localized(
                                        language,
                                        "en",
                                        "Applications",
                                        "ru",
                                        "Приложения",
                                        "zh",
                                        "应用"))
                        .panel(panel)
                        .publish();
        if (previous != null) previous.close();
        rendered = fingerprint;
    }

    interface Selection {
        void select(String identity, boolean visible);

        default void selectSection(String kind, boolean visible) {}

        default void selectDensity(int density) {}

        default void expand(String identity, boolean value) {}

        default void action(String identity, boolean uninstall) {}

        default void selectPreference(String identity, int density, String display) {}

        default void selectPreference(String identity, int density, String display, String key) {
            selectPreference(identity, density, display);
        }

        default void reloadInventory() {}
    }

    static Panel panel(
            LauncherApplicationsInventory.Snapshot snapshot,
            LauncherAppsConfig config,
            final Map<String, Pending> pending,
            String language,
            final Selection selection) {
        return panel(
                snapshot, config, pending, language, selection, Collections.<String>emptySet());
    }

    static Panel panel(
            LauncherApplicationsInventory.Snapshot snapshot,
            LauncherAppsConfig config,
            final Map<String, Pending> pending,
            String language,
            final Selection selection,
            java.util.Set<String> expanded) {
        return panel(
                snapshot,
                config,
                pending,
                language,
                selection,
                expanded,
                null,
                Collections.<String, PreferencePending>emptyMap());
    }

    static Panel panel(
            LauncherApplicationsInventory.Snapshot snapshot,
            LauncherAppsConfig config,
            final Map<String, Pending> pending,
            String language,
            final Selection selection,
            java.util.Set<String> expanded,
            Integer desiredDensity,
            Map<String, PreferencePending> preferences) {
        return panel(
                snapshot,
                config,
                pending,
                language,
                selection,
                expanded,
                desiredDensity,
                preferences,
                false);
    }

    static Panel panel(
            LauncherApplicationsInventory.Snapshot snapshot,
            LauncherAppsConfig config,
            final Map<String, Pending> pending,
            String language,
            final Selection selection,
            java.util.Set<String> expanded,
            Integer desiredDensity,
            Map<String, PreferencePending> preferences,
            boolean inventoryFailed) {
        Panel panel =
                Panel.of()
                        .section(
                                SectionSpec.of("launcher")
                                        .title(
                                                localized(
                                                        language,
                                                        "en",
                                                        "Launcher",
                                                        "ru",
                                                        "Лаунчер",
                                                        "zh",
                                                        "启动器"))
                                        .radio(
                                                RadioSpec.of("applications-density")
                                                        .descriptionAbove(
                                                                localized(
                                                                        language,
                                                                        "en",
                                                                        "Change the scale for all"
                                                                            + " applications. You"
                                                                            + " can override it for"
                                                                            + " an application in"
                                                                            + " its settings"
                                                                            + " below.",
                                                                        "ru",
                                                                        "Изменить масштаб для всех"
                                                                            + " приложений. Можно"
                                                                            + " переопределить его"
                                                                            + " для конкретного"
                                                                            + " приложения в"
                                                                            + " настройках"
                                                                            + " приложений ниже.",
                                                                        "zh",
                                                                        "更改所有应用的显示比例。您可以在下方单独设置每个应用。"))
                                                        .option(
                                                                "160",
                                                                localized(
                                                                        language,
                                                                        "en",
                                                                        "Default",
                                                                        "ru",
                                                                        "По умолчанию",
                                                                        "zh",
                                                                        "默认"))
                                                        .option(
                                                                "210",
                                                                localized(
                                                                        language, "en", "Medium",
                                                                        "ru", "Средний", "zh", "中"))
                                                        .option(
                                                                "240",
                                                                localized(
                                                                        language, "en", "Large",
                                                                        "ru", "Крупный", "zh", "大"))
                                                        .option(
                                                                "300",
                                                                localized(
                                                                        language,
                                                                        "en",
                                                                        "Maximum",
                                                                        "ru",
                                                                        "Максимальный",
                                                                        "zh",
                                                                        "最大"))
                                                        .selected(
                                                                Integer.toString(
                                                                        desiredDensity == null
                                                                                ? config
                                                                                        .densityDpi()
                                                                                : desiredDensity))
                                                        .enabled(desiredDensity == null)
                                                        .onValueChange(
                                                                new BiConsumer<
                                                                        RadioSpec, String>() {
                                                                    @Override
                                                                    public void accept(
                                                                            RadioSpec field,
                                                                            String value) {
                                                                        selection.selectDensity(
                                                                                Integer.parseInt(
                                                                                        value));
                                                                    }
                                                                })));

        SectionSpec installed =
                SectionSpec.of("installed")
                        .title(
                                localized(
                                        language,
                                        "en",
                                        "User applications",
                                        "ru",
                                        "Сторонние приложения",
                                        "zh",
                                        "第三方应用"));
        SectionSpec original =
                SectionSpec.of("original")
                        .title(
                                localized(
                                        language,
                                        "en",
                                        "Original applications",
                                        "ru",
                                        "Оригинальные приложения",
                                        "zh",
                                        "原厂应用"));
        installed.description(
                localized(
                        language,
                        "en",
                        "Choose which user applications appear in the launcher.",
                        "ru",
                        "Выберите сторонние приложения для отображения в лаунчере.",
                        "zh",
                        "选择要在启动器中显示的第三方应用。"));
        if (snapshot == null) {
            installed.button(
                    ButtonSpec.of(
                                    "inventory-loading",
                                    inventoryFailed
                                            ? localized(
                                                    language,
                                                    "en",
                                                    "Reload applications",
                                                    "ru",
                                                    "Загрузить приложения",
                                                    "zh",
                                                    "重新加载应用")
                                            : localized(
                                                    language,
                                                    "en",
                                                    "Loading applications…",
                                                    "ru",
                                                    "Загрузка приложений…",
                                                    "zh",
                                                    "正在加载应用…"))
                            .busy(!inventoryFailed)
                            .busyText(true)
                            .onClick(
                                    new Consumer<ButtonSpec>() {
                                        @Override
                                        public void accept(ButtonSpec button) {
                                            selection.reloadInventory();
                                        }
                                    }));
            return panel.section(installed).section(original);
        }
        List<LauncherApplicationsInventory.Item> rows = new ArrayList<>(snapshot.items);
        final Collator collator = Collator.getInstance(Locale.forLanguageTag(language));
        Collections.sort(
                rows,
                new Comparator<LauncherApplicationsInventory.Item>() {
                    @Override
                    public int compare(
                            LauncherApplicationsInventory.Item a,
                            LauncherApplicationsInventory.Item b) {
                        int label = collator.compare(a.label, b.label);
                        return label == 0 ? a.identity.compareTo(b.identity) : label;
                    }
                });
        for (final LauncherApplicationsInventory.Item item : rows) {
            Pending operation = pending.get(item.identity);
            boolean selected =
                    operation == null ? config.visible(item.identity) : operation.visible;
            CheckboxSpec checkbox =
                    CheckboxSpec.of(rowKey(item.identity), localized(language, "en", item.label))
                            .checked(selected)
                            .enabled(operation == null || operation.completed)
                            .onCheck(
                                    new BiConsumer<CheckboxSpec, Boolean>() {
                                        @Override
                                        public void accept(CheckboxSpec field, Boolean visible) {
                                            selection.select(
                                                    item.identity, Boolean.TRUE.equals(visible));
                                        }
                                    });
            SectionSpec section = "installed".equals(item.kind) ? installed : original;
            if (configurable(item, rows)) {
                checkbox.expanded(expanded.contains(item.identity))
                        .onExpand(
                                new BiConsumer<CheckboxSpec, Boolean>() {
                                    @Override
                                    public void accept(CheckboxSpec field, Boolean value) {
                                        selection.expand(item.identity, Boolean.TRUE.equals(value));
                                    }
                                });
            }
            section.checkbox(checkbox);
            if (expanded.contains(item.identity) && configurable(item, rows)) {
                appendPreferences(
                        section, item, config, language, selection, preferences.get(item.identity));
            }
        }
        installed.headerCheckbox(sectionCheckbox("installed", rows, config, pending, selection));
        original.headerCheckbox(sectionCheckbox("original", rows, config, pending, selection));
        return panel.section(installed).section(original);
    }

    static boolean configurable(
            LauncherApplicationsInventory.Item item,
            List<LauncherApplicationsInventory.Item> rows) {
        return "installed".equals(item.kind);
    }

    private static void appendPreferences(
            SectionSpec section,
            final LauncherApplicationsInventory.Item item,
            LauncherAppsConfig config,
            String language,
            final Selection selection,
            PreferencePending pending) {
        final LauncherAppsConfig.AppPreference preference =
                pending == null
                        ? config.appPreference(item.identity)
                        : pending.overlay(config.appPreference(item.identity));
        String suffix = LauncherApplicationsInventory.digest(item.identity).substring(0, 25);
        section.radio(
                RadioSpec.of("scale-" + suffix)
                        .descriptionBeside(
                                localized(language, "en", "Scale", "ru", "Масштаб", "zh", "显示比例"))
                        .option(
                                "0",
                                localized(
                                        language,
                                        "en",
                                        "No change",
                                        "ru",
                                        "Не менять",
                                        "zh",
                                        "不更改"))
                        .option(
                                "160",
                                localized(language, "en", "Small", "ru", "Мелкий", "zh", "小"))
                        .option(
                                "210",
                                localized(language, "en", "Medium", "ru", "Средний", "zh", "中"))
                        .option(
                                "240",
                                localized(language, "en", "Large", "ru", "Крупный", "zh", "大"))
                        .option(
                                "300",
                                localized(
                                        language,
                                        "en",
                                        "Maximum",
                                        "ru",
                                        "Максимальный",
                                        "zh",
                                        "最大"))
                        .selected(Integer.toString(preference.densityDpi()))
                        .enabled(pending == null || pending.operation.completed)
                        .onValueChange(
                                new BiConsumer<RadioSpec, String>() {
                                    @Override
                                    public void accept(RadioSpec field, String value) {
                                        selection.selectPreference(
                                                item.identity,
                                                Integer.parseInt(value),
                                                preference.displayMode().wireName(),
                                                "densityDpi");
                                    }
                                }));
        section.radio(
                RadioSpec.of("mode-" + suffix)
                        .descriptionBeside(
                                localized(
                                        language,
                                        "en",
                                        "Display mode",
                                        "ru",
                                        "Режим отображения",
                                        "zh",
                                        "显示模式"))
                        .option(
                                "fit",
                                localized(
                                        language,
                                        "en",
                                        "Fit to screen",
                                        "ru",
                                        "Вписать в экран",
                                        "zh",
                                        "适应屏幕"))
                        .option(
                                "left-inset",
                                localized(
                                        language,
                                        "en",
                                        "Left margin",
                                        "ru",
                                        "Отступ слева",
                                        "zh",
                                        "左侧留白"))
                        .option(
                                "fullscreen",
                                localized(
                                        language,
                                        "en",
                                        "Fullscreen",
                                        "ru",
                                        "Полноэкранный",
                                        "zh",
                                        "全屏"))
                        .selected(preference.displayMode().wireName())
                        .enabled(pending == null || pending.operation.completed)
                        .onValueChange(
                                new BiConsumer<RadioSpec, String>() {
                                    @Override
                                    public void accept(RadioSpec field, String value) {
                                        selection.selectPreference(
                                                item.identity,
                                                preference.densityDpi(),
                                                value,
                                                "displayMode");
                                    }
                                }));
        if ("installed".equals(item.kind)) {
            section.button(
                    ButtonSpec.of(
                                    "stop-" + suffix,
                                    localized(
                                            language, "en", "Stop", "ru", "Остановить", "zh", "停止"))
                            .onClick(
                                    new Consumer<ButtonSpec>() {
                                        @Override
                                        public void accept(ButtonSpec field) {
                                            selection.action(item.identity, false);
                                        }
                                    }));
            section.button(
                    ButtonSpec.of(
                                    "remove-" + suffix,
                                    localized(
                                            language,
                                            "en",
                                            "Uninstall",
                                            "ru",
                                            "Удалить",
                                            "zh",
                                            "卸载"))
                            .description(
                                    localized(
                                            language,
                                            "en",
                                            "Stop or uninstall the application",
                                            "ru",
                                            "Остановить или удалить приложение",
                                            "zh",
                                            "停止或卸载应用"))
                            .onClick(
                                    new Consumer<ButtonSpec>() {
                                        @Override
                                        public void accept(ButtonSpec field) {
                                            selection.action(item.identity, true);
                                        }
                                    }));
        }
    }

    private static CheckboxSpec sectionCheckbox(
            final String kind,
            List<LauncherApplicationsInventory.Item> rows,
            LauncherAppsConfig config,
            Map<String, Pending> pending,
            final Selection selection) {
        boolean anyVisible = false;
        boolean busy = false;
        for (LauncherApplicationsInventory.Item item : rows) {
            if (!inSection(kind, item)) continue;
            Pending operation = pending.get(item.identity);
            anyVisible |= operation == null ? config.visible(item.identity) : operation.visible;
            busy |= operation != null && !operation.completed;
        }
        return CheckboxSpec.of("all-" + kind, Lang.of("en", kind))
                .checked(anyVisible)
                .enabled(!busy)
                .onCheck(
                        new BiConsumer<CheckboxSpec, Boolean>() {
                            @Override
                            public void accept(CheckboxSpec field, Boolean visible) {
                                selection.selectSection(kind, Boolean.TRUE.equals(visible));
                            }
                        });
    }

    private static boolean inSection(String kind, LauncherApplicationsInventory.Item item) {
        return "installed".equals(kind) == "installed".equals(item.kind);
    }

    private int activeVisibilityRequests() {
        java.util.Set<Long> active = new java.util.HashSet<>();
        for (Pending operation : pending.values())
            if (!operation.completed) active.add(operation.request);
        return active.size();
    }

    private void splitSectionIntent(String identity) {
        Pending previous = pending.get(identity);
        if (previous == null || previous.sectionKind == null) return;
        for (Map.Entry<String, Pending> entry : pending.entrySet()) {
            if (entry.getValue() != previous || entry.getKey().equals(identity)) continue;
            Pending retained = new Pending(previous.request, previous.visible, previous.deadline);
            retained.identity = entry.getKey();
            retained.completed = previous.completed;
            retained.failed = previous.failed;
            retained.confirmed = previous.confirmed;
            retained.savedRevision = previous.savedRevision;
            retained.acknowledgementGeneration = previous.acknowledgementGeneration;
            retained.attempts = previous.attempts;
            retained.notified = previous.notified;
            retained.retryAt = previous.retryAt;
            retained.backoff = previous.backoff;
            retained.completedGeneration = previous.completedGeneration;
            entry.setValue(retained);
        }
    }

    private void retainFailedIntent(String identity, boolean visible) {
        splitSectionIntent(identity);
        Pending failed = new Pending(-1L, visible, 0L);
        failed.completed = true;
        failed.failed = true;
        failed.identity = identity;
        failed.notified = true;
        failed.retryAt = clock.now() + failed.backoff;
        failed.completedGeneration = AgentEntry.codeDocumentGeneration();
        pending.put(identity, failed);
        rendered = null;
    }

    private void retainFailedSectionIntent(String kind, boolean visible) {
        if (inventory != null)
            for (LauncherApplicationsInventory.Item item : inventory.items)
                if (inSection(kind, item)) retainFailedIntent(item.identity, visible);
    }

    private org.json.JSONArray sectionIdentities(String kind) {
        org.json.JSONArray identities = new org.json.JSONArray();
        for (LauncherApplicationsInventory.Item item : inventory.items)
            if (inSection(kind, item)) identities.put(item.identity);
        return identities;
    }

    private synchronized void submitSection(String kind, boolean visible) {
        if (!running || inventory == null) return;
        try {
            String payload =
                    "section:"
                            + new JSONObject()
                                    .put("snapshot", inventory.identity)
                                    .put("revision", inventory.revision)
                                    .put("identities", sectionIdentities(kind))
                                    .put("kind", kind)
                                    .put("visible", visible)
                                    .toString();
            Pending operation = new Pending(-1L, visible, clock.now() + ACK_TIMEOUT_MS);
            operation.sectionKind = kind;
            for (LauncherApplicationsInventory.Item item : inventory.items)
                if (inSection(kind, item)) pending.put(item.identity, operation);
            if (activeVisibilityRequests() > 16) {
                operation.completed = true;
                operation.failed = true;
                operation.retryAt = clock.now();
                publish();
                return;
            }
            publish();
            long request = AgentEvents.emit("launcher", "launcher-section-visibility", payload);
            operation.request = request;
            if (request < 0L) {
                operation.deadline = clock.now();
                return;
            }
            publish();
        } catch (org.json.JSONException invalid) {
            retainFailedSectionIntent(kind, visible);
            failure();
            publish();
        }
    }

    private synchronized void submit(String identity, boolean visible) {
        if (!running) return;
        if (inventory == null) {
            rendered = null;
            publish();
            return;
        }
        boolean known = false;
        for (LauncherApplicationsInventory.Item item : inventory.items)
            known |= identity.equals(item.identity);
        if (!known) return;
        try {
            String payload =
                    "item:"
                            + new JSONObject()
                                    .put("snapshot", inventory.identity)
                                    .put("revision", inventory.revision)
                                    .put("identity", identity)
                                    .put("visible", visible)
                                    .toString();
            splitSectionIntent(identity);
            Pending operation = new Pending(-1L, visible, clock.now() + ACK_TIMEOUT_MS);
            operation.identity = identity;
            pending.put(identity, operation);
            if (activeVisibilityRequests() > 16) {
                operation.completed = true;
                operation.failed = true;
                operation.retryAt = clock.now();
                publish();
                return;
            }
            publish();
            long request = AgentEvents.emit("launcher", "launcher-item-visibility", payload);
            operation.request = request;
            if (request < 0L) {
                operation.deadline = clock.now();
                return;
            }
            publish();
        } catch (org.json.JSONException invalid) {
            retainFailedIntent(identity, visible);
            failure();
            rendered = null;
            publish();
        }
    }

    private void applicationAction(final String identity, final boolean uninstall) {
        final AgentContext owner;
        synchronized (this) {
            if (!running || inventory == null) return;
            boolean known = false;
            for (LauncherApplicationsInventory.Item item : inventory.items)
                known |= identity.equals(item.identity) && "installed".equals(item.kind);
            if (!known) return;
            owner = context;
        }
        owner.scheduler()
                .submit(
                        new Runnable() {
                            @Override
                            public void run() {
                                synchronized (LauncherApplicationsAgent.this) {
                                    if (!running || context != owner) return;
                                }
                                try {
                                    final android.content.Context host = owner.androidContext();
                                    if (uninstall) {
                                        owner.scheduler()
                                                .runOnMainThread(
                                                        new Runnable() {
                                                            @Override
                                                            public void run() {
                                                                synchronized (
                                                                        LauncherApplicationsAgent
                                                                                .this) {
                                                                    if (!running
                                                                            || context != owner)
                                                                        return;
                                                                }
                                                                try {
                                                                    LauncherApplicationsActions
                                                                            .requestUninstall(
                                                                                    host, identity);
                                                                } catch (RuntimeException failure) {
                                                                    applicationActionFailed(
                                                                            failure);
                                                                }
                                                            }
                                                        });
                                    } else LauncherApplicationsActions.stop(host, identity);
                                    AgentDiagnostics.info(
                                            "launcher",
                                            "applications.action",
                                            uninstall
                                                    ? "confirmation-requested"
                                                    : "stop-requested");
                                } catch (Exception failure) {
                                    applicationActionFailed(failure);
                                }
                            }
                        });
    }

    private synchronized void applicationActionFailed(Exception error) {
        AgentDiagnostics.info(
                "launcher",
                "applications.action",
                "failed",
                "error",
                error.getClass().getSimpleName());
        failure();
    }

    private synchronized void submitPreference(
            String identity, int density, String display, String key) {
        if (!running
                || inventory == null
                || (pendingPreferences.containsKey(identity)
                        && !pendingPreferences.get(identity).operation.completed)
                || activePreferenceRequests() >= 16) return;
        try {
            String payload =
                    "preference:"
                            + new JSONObject()
                                    .put("snapshot", inventory.identity)
                                    .put("revision", inventory.revision)
                                    .put("identity", identity)
                                    .put("key", key)
                                    .put("densityDpi", density)
                                    .put("displayMode", display)
                                    .toString();
            long request = AgentEvents.emit("launcher", "launcher-app-preference", payload);
            PreferencePending operation =
                    new PreferencePending(
                            request, density, display, key, clock.now() + ACK_TIMEOUT_MS);
            if (request < 0L) {
                operation.operation.completed = true;
                operation.operation.failed = true;
                failure();
            }
            pendingPreferences.put(identity, operation);
            publish();
        } catch (org.json.JSONException invalid) {
            failure();
        }
    }

    private int activePreferenceRequests() {
        int active = 0;
        for (PreferencePending value : pendingPreferences.values())
            if (!value.operation.completed) active++;
        return active;
    }

    private void pollPreferences() {
        Map<String, PreferencePending> snapshot;
        synchronized (this) {
            snapshot = new HashMap<>(pendingPreferences);
        }
        for (Map.Entry<String, PreferencePending> entry : snapshot.entrySet()) {
            PreferencePending value = entry.getValue();
            Pending operation = value.operation;
            if (operation.completed) continue;
            operation.saved(AgentEvents.takeSaved(operation.request));
            String ack =
                    operation.confirmed ? null : AgentEvents.pollMutationAck(operation.request);
            boolean rejected = false;
            if (ack != null) {
                operation.confirmed = AgentEntry.confirmMutationSnapshot(ack);
                rejected = !operation.confirmed;
            }
            synchronized (this) {
                if (!running || pendingPreferences.get(entry.getKey()) != value) continue;
                LauncherAppsConfig.AppPreference current = config.appPreference(entry.getKey());
                PendingState state = operation.state(value.matches(current), rejected, clock.now());
                if (state == PendingState.WAIT) continue;
                if (state == PendingState.APPLIED) pendingPreferences.remove(entry.getKey());
                else operation.completed = true;
                rendered = null;
                if (state == PendingState.FAILED && operation.savedRevision == 0L) failure();
            }
        }
    }

    private synchronized void submitDensity(int density) {
        if (!running || (pendingDensity != null && !pendingDensity.completed)) return;
        if (density != 160 && density != 210 && density != 240 && density != 300) return;
        long request = AgentEvents.emit("launcher", "launcher-density", "density:" + density);
        requestedDensity = density;
        pendingDensity = new Pending(request, true, clock.now() + ACK_TIMEOUT_MS);
        if (request < 0L) {
            pendingDensity.completed = true;
            pendingDensity.failed = true;
            failure();
        }
        publish();
    }

    private void pollDensity() {
        Pending operation;
        synchronized (this) {
            operation = pendingDensity;
        }
        if (operation == null || operation.completed) return;
        operation.saved(AgentEvents.takeSaved(operation.request));
        String ack = operation.confirmed ? null : AgentEvents.pollMutationAck(operation.request);
        boolean rejected = false;
        if (ack != null) {
            operation.confirmed = AgentEntry.confirmMutationSnapshot(ack);
            rejected = !operation.confirmed;
        }
        synchronized (this) {
            if (!running || pendingDensity != operation) return;
            PendingState state =
                    operation.state(config.densityDpi() == requestedDensity, rejected, clock.now());
            if (state == PendingState.WAIT) return;
            if (state == PendingState.APPLIED) pendingDensity = null;
            else operation.completed = true;
            if (state == PendingState.FAILED && operation.savedRevision == 0L) failure();
            rendered = null;
        }
    }

    private void pollPending() {
        pollDensity();
        pollPreferences();
        Map<String, Pending> snapshot;
        synchronized (this) {
            snapshot = new HashMap<>(pending);
        }
        java.util.Set<Pending> observed = new java.util.HashSet<>();
        for (Map.Entry<String, Pending> row : snapshot.entrySet()) {
            Pending operation = row.getValue();
            if (!observed.add(operation)) continue;
            if (operation.completed) continue;
            operation.saved(AgentEvents.takeSaved(operation.request));
            String ack =
                    operation.confirmed ? null : AgentEvents.pollMutationAck(operation.request);
            boolean rejected = false;
            if (ack != null) {
                operation.confirmed = AgentEntry.confirmMutationSnapshot(ack);
                rejected = !operation.confirmed;
                if (operation.confirmed) {
                    try {
                        operation.acknowledgementGeneration =
                                new JSONObject(ack).getLong("documentGeneration");
                    } catch (org.json.JSONException invalid) {
                        rejected = true;
                    }
                }
            }
            synchronized (this) {
                if (!running || pending.get(row.getKey()) != operation) continue;
                boolean matches = operationMatches(operation);
                long generation = AgentEntry.codeDocumentGeneration();
                PendingState state =
                        operation.state(
                                matches ? operation.visible : !operation.visible,
                                rejected,
                                clock.now());
                if (state == PendingState.WAIT) continue;
                if (state == PendingState.FAILED) {
                    boolean notify = !operation.notified;
                    operation.notified = true;
                    operation.completed = true;
                    operation.failed = true;
                    operation.retryAt = clock.now() + operation.backoff;
                    operation.backoff = Math.min(60000L, operation.backoff * 2L);
                    rendered = null;
                    if (notify && operation.savedRevision == 0L) failure();
                } else {
                    operation.completed = true;
                    operation.failed = false;
                    operation.notified = false;
                    operation.completedGeneration = generation;
                    rendered = null;
                }
            }
        }
    }

    private boolean operationMatches(Pending operation) {
        for (Map.Entry<String, Pending> entry : pending.entrySet())
            if (entry.getValue() == operation
                    && config.visible(entry.getKey()) != operation.visible) return false;
        return true;
    }

    private void failure() {
        if (!running) return;
        final String message =
                Lang.of(
                                "en",
                                "Could not save the change. Try again.",
                                "ru",
                                "Не удалось сохранить изменение. Попробуйте ещё раз.",
                                "zh",
                                "无法保存更改，请重试。")
                        .resolve(language());
        context.scheduler()
                .runOnMainThread(
                        new Runnable() {
                            @Override
                            public void run() {
                                Events.get().emit("ui-qinggan", "toast", message);
                            }
                        });
        AgentDiagnostics.info("launcher", "applications.mutation", "unconfirmed");
    }

    private void updateInventory(LauncherApplicationsInventory.Snapshot latest) {
        inventory = latest;
        if (latest != null) {
            inventoryWaitStarted = clock.now();
            inventoryFailed = false;
            inventoryAttempt++;
        } else if (!inventoryFailed && clock.now() - inventoryWaitStarted >= INVENTORY_TIMEOUT_MS) {
            inventoryFailed = true;
            if (registration != null) inventoryFailure();
        }
    }

    private void inventoryFailure() {
        final long attempt = inventoryAttempt;
        final String message =
                Lang.of(
                                "en",
                                "Could not load the launcher applications. Check that the launcher"
                                        + " agent is enabled, then reload.",
                                "ru",
                                "Не удалось загрузить приложения лаунчера. Проверьте, что агент"
                                        + " лаунчера включён, и повторите загрузку.",
                                "zh",
                                "无法加载启动器应用。请确认启动器代理已启用，然后重新加载。")
                        .resolve(language());
        context.scheduler()
                .runOnMainThread(
                        new Runnable() {
                            @Override
                            public void run() {
                                synchronized (LauncherApplicationsAgent.this) {
                                    if (!running || !inventoryFailed || inventoryAttempt != attempt)
                                        return;
                                    Events.get().emit("ui-qinggan", "toast", message);
                                }
                            }
                        });
        AgentDiagnostics.info("launcher", "applications.inventory", "unavailable");
    }

    static String rowKey(String identity) {
        return "app-" + LauncherApplicationsInventory.digest(identity).substring(0, 28);
    }

    private static String language() {
        return ru.voboost.ui.SystemLanguage.current();
    }

    static String language(Locale locale) {
        return ru.voboost.ui.SystemLanguage.resolve(locale);
    }

    private static Lang localized(String language, String... pairs) {
        return Lang.of("en", Lang.of(pairs).resolve(language));
    }
}

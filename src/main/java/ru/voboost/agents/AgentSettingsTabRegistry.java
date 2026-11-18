package ru.voboost.agents;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Process-local registry of catalog-declared tabs hosted by the settings agent. */
public final class AgentSettingsTabRegistry {
    public interface FragmentFactory {
        Object create();
    }

    public interface Registration {
        boolean close();
    }

    public interface Listener {
        void onChanged();
    }

    static final class Declaration {
        final String tag;
        final int order;

        Declaration(String tag, int order) {
            this.tag = requireToken(tag, "tab tag", true);
            if ("voboost".equals(tag)) throw new IllegalArgumentException("reserved tab tag");
            if (order < 1 || order > 64) throw new IllegalArgumentException("tab order invalid");
            this.order = order;
        }
    }

    public static final class Tab {
        private final String ownerId;
        private final Declaration declaration;
        private final String title;
        private final FragmentFactory factory;

        private Tab(
                String ownerId, Declaration declaration, String title, FragmentFactory factory) {
            this.ownerId = requireToken(ownerId, "tab owner", true);
            if (declaration == null || title == null || title.isEmpty() || factory == null) {
                throw new IllegalArgumentException("tab content required");
            }
            this.declaration = declaration;
            this.title = title;
            this.factory = factory;
        }

        public String ownerId() {
            return ownerId;
        }

        public String tag() {
            return declaration.tag;
        }

        public String title() {
            return title;
        }

        public int order() {
            return declaration.order;
        }

        public Object createFragment() {
            Object fragment = factory.create();
            if (fragment == null) throw new IllegalStateException("settings tab fragment missing");
            return fragment;
        }
    }

    private static final Map<String, Tab> TABS = new LinkedHashMap<>();
    private static final List<Listener> LISTENERS = new ArrayList<>();

    private AgentSettingsTabRegistry() {}

    static AgentSettingsTabs forAgent(String agentId) {
        GeneratedAgentCatalog.Entry entry = GeneratedAgentCatalog.find(agentId);
        GeneratedAgentCatalog.SettingsTab tab = entry == null ? null : entry.settingsTab;
        Declaration declaration = tab == null ? null : new Declaration(tab.tag, tab.order);
        String title = entry == null || entry.title == null ? null : entry.title.get("en");
        return new AgentSettingsTabs(agentId, declaration, title);
    }

    static Registration register(
            final String ownerId,
            final Declaration declaration,
            final String title,
            final FragmentFactory factory) {
        if (declaration == null) {
            throw new IllegalStateException("agent has no declared settings tab");
        }
        final Tab tab = new Tab(ownerId, declaration, title, factory);
        List<Listener> listeners;
        synchronized (AgentSettingsTabRegistry.class) {
            if (TABS.containsKey(tab.tag())) {
                throw new IllegalStateException("duplicate settings tab");
            }
            for (Tab existing : TABS.values()) {
                if (existing.order() == tab.order()) {
                    throw new IllegalStateException("duplicate settings tab order");
                }
            }
            TABS.put(tab.tag(), tab);
            listeners = new ArrayList<>(LISTENERS);
        }
        if (!notifyListeners(listeners)) {
            synchronized (AgentSettingsTabRegistry.class) {
                TABS.remove(tab.tag());
            }
            notifyListeners(listeners);
            throw new IllegalStateException("settings tab attach failed");
        }
        return new Registration() {
            private boolean closed;

            @Override
            public synchronized boolean close() {
                if (closed) return true;
                List<Listener> listeners;
                synchronized (AgentSettingsTabRegistry.class) {
                    if (TABS.get(tab.tag()) != tab) return false;
                    TABS.remove(tab.tag());
                    listeners = new ArrayList<>(LISTENERS);
                }
                if (!notifyListeners(listeners)) {
                    synchronized (AgentSettingsTabRegistry.class) {
                        TABS.put(tab.tag(), tab);
                    }
                    notifyListeners(listeners);
                    return false;
                }
                closed = true;
                return true;
            }
        };
    }

    /**
     * Direct registration of the Voboost settings tab owned by the settings agent
     * itself. Unlike {@link #register}, this does not require a catalog-declared
     * SettingsTab — the settings agent is the host and cannot declare one, so it
     * registers its own panel entry here.
     */
    public static Registration registerVoboostTab(
            final String ownerAgentId,
            final String tag,
            final int order,
            final String title,
            final FragmentFactory factory) {
        if (ownerAgentId == null || ownerAgentId.isEmpty()) {
            throw new IllegalArgumentException("voboost tab owner required");
        }
        if (tag == null || tag.isEmpty() || factory == null || title == null || title.isEmpty()) {
            throw new IllegalArgumentException("voboost tab content required");
        }
        final Declaration declaration = new Declaration(tag, order);
        final Tab tab = new Tab(ownerAgentId, declaration, title, factory);
        List<Listener> listeners;
        synchronized (AgentSettingsTabRegistry.class) {
            if (TABS.containsKey(tab.tag())) {
                throw new IllegalStateException("duplicate settings tab");
            }
            for (Tab existing : TABS.values()) {
                if (existing.order() == tab.order()) {
                    throw new IllegalStateException("duplicate settings tab order");
                }
            }
            TABS.put(tab.tag(), tab);
            listeners = new ArrayList<>(LISTENERS);
        }
        if (!notifyListeners(listeners)) {
            synchronized (AgentSettingsTabRegistry.class) {
                TABS.remove(tab.tag());
            }
            notifyListeners(listeners);
            throw new IllegalStateException("settings tab attach failed");
        }
        return new Registration() {
            private boolean closed;

            @Override
            public synchronized boolean close() {
                if (closed) return true;
                List<Listener> listeners;
                synchronized (AgentSettingsTabRegistry.class) {
                    if (TABS.get(tab.tag()) != tab) return false;
                    TABS.remove(tab.tag());
                    listeners = new ArrayList<>(LISTENERS);
                }
                if (!notifyListeners(listeners)) {
                    synchronized (AgentSettingsTabRegistry.class) {
                        TABS.put(tab.tag(), tab);
                    }
                    notifyListeners(listeners);
                    return false;
                }
                closed = true;
                return true;
            }
        };
    }

    public static synchronized Tab find(String tag) {
        return TABS.get(tag);
    }

    public static synchronized void subscribe(Listener listener) {
        if (listener != null && !LISTENERS.contains(listener)) LISTENERS.add(listener);
    }

    public static synchronized void unsubscribe(Listener listener) {
        LISTENERS.remove(listener);
    }

    public static synchronized List<Tab> snapshot() {
        List<Tab> result = new ArrayList<>(TABS.values());
        Collections.sort(
                result,
                new Comparator<Tab>() {
                    @Override
                    public int compare(Tab left, Tab right) {
                        int order = Integer.compare(left.order(), right.order());
                        return order != 0 ? order : left.tag().compareTo(right.tag());
                    }
                });
        return Collections.unmodifiableList(result);
    }

    static synchronized void resetForTest() {
        TABS.clear();
        LISTENERS.clear();
    }

    private static boolean notifyListeners(List<Listener> listeners) {
        boolean complete = true;
        for (Listener listener : listeners) {
            try {
                listener.onChanged();
            } catch (Throwable failure) {
                complete = false;
            }
        }
        return complete;
    }

    private static String requireToken(String value, String label, boolean hyphen) {
        if (value == null || value.isEmpty() || value.length() > 64) {
            throw new IllegalArgumentException(label + " required");
        }
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            boolean accepted =
                    character >= 'a' && character <= 'z'
                            || character >= '0' && character <= '9'
                            || hyphen && character == '-'
                            || !hyphen && character == '_';
            if (!accepted || index == 0 && !(character >= 'a' && character <= 'z')) {
                throw new IllegalArgumentException(label + " invalid");
            }
        }
        return value;
    }
}

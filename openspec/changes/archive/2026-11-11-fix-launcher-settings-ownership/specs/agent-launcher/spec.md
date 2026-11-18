## ADDED Requirements

### Requirement: Applications publication requires current inventory

The Applications contribution SHALL publish only after reading complete current-generation inventory and SHALL withdraw when no such inventory is available. Absence of a producer SHALL NOT expose an unusable tab.

#### Scenario: Inventory is absent or invalidated

- **WHEN** complete current-generation inventory is absent, arrives, or is invalidated
- **THEN** the Applications mount is respectively absent, published, or withdrawn

# Gate: ./gradlew :test --tests 'ru.voboost.agents.launcher.apps.LauncherApplicationsPanelTest.applicationsMountRequiresCurrentGenerationInventory'

Gate contract: Maps: Requirement `Applications publication requires current inventory`; Scenario `Inventory is absent or invalidated`. Preconditions: A running contribution and its complete-inventory boundary. Observable result: No registration exists before inventory, a mount exists after inventory, and invalidation closes it. Evidence boundary: Host UI publication; target producer delivery remains separate.

### Requirement: Completed preferences do not consume live capacity

Completed preference failures SHALL NOT consume live operation capacity. Retrying one SHALL replace only that identity's request and preserve other failure presentation.

#### Scenario: Failed requests fill the presentation map

- **WHEN** sixteen preference requests have failed and completed
- **THEN** a fresh operation and an explicit retry can still be submitted while unrelated failures remain available

# Gate: ./gradlew :test --tests 'ru.voboost.agents.launcher.apps.LauncherApplicationsPanelTest.completedPreferenceFailuresDoNotConsumeLiveQueueOrPreventFreshRetry'

Gate contract: Maps: Requirement `Completed preferences do not consume live capacity`; Scenario `Failed requests fill the presentation map`. Preconditions: Sixteen retained completed failures and a capturing native emit boundary. Observable result: A fresh operation and an explicit retry each emit once and remain pending; an unrelated failure remains unchanged. Evidence boundary: Host contribution and native emission seam; daemon application remains separate.

### Requirement: Application locale override requires trusted Russian enablement

The window executor SHALL override locales only when daemon-derived `i18nRuEnabled` is true and the primary system locale is Russian. Removing this condition SHALL restore only a locale value still owned by that executor. The derived flag SHALL affect system_server desired semantics and SHALL NOT become a persisted user option or affect other process slices.

#### Scenario: Russian locale ownership ends

- **WHEN** Russian enablement is removed, the primary system locale changes, or the current override belongs to another writer
- **THEN** only the still-owned locale override is restored while another writer's locale remains unchanged

# Unverified: Live conditional launcher locale

Supporting host checks: `launcherWindowReplayTest` executes production replay, apply, cold attach, delivery and restoration on API28/API30-shaped fixtures with ON/OFF and RU/EN/ZH; `LauncherWindowLocaleTest` exercises real Android LocaleList values under Robolectric. The daemon test `plan::tests::launcher_window_locale_flag_is_derived_and_changes_desired_semantics` checks ON/OFF projection, semantic refresh, runtime fences, Hidden/None and process scope. These checks do not observe system_server on a target.

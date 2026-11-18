# English language

Agent: i18n-en
Status: stable
Target processes: com.qinggan.app.setting | com.qinggan.app.launcher | com.qinggan.systemui | com.qinggan.media

## Compatibility

chip = 8155
vehicle = free
android = 9 | 11
powertrain = ev | hybrid
market = china

## Purpose

Corrects prepared Chinese leftovers in the native English interface. Already English native wording stays unchanged, including English elements of mixed arrays. Enabling the agent does not select a language. English and Russian support can be enabled together; choose the display language in the native system settings.

## Implementation

The existing `english.xml` dictionaries under `src/i18n/ru` supply only corrections selected against effective native English. `english-native.xml` and `english-delta-ledger.json` retain bounded source baselines and native English witnesses. Local default/English aliases are resolved; unverified configuration qualifiers or external references are excluded. Strings, textual arrays and English one/other plurals use compiled exact readback. Six nonempty profiles contain 102 correction resources: Setting A11 (1), Launcher A9/A11 (18/22), SystemUI A9 (13), Media A9/A11 (25/23). Eight empty profiles produce no overlay. A missing or incompatible owner does not block another owner.

Each correction overlay has separate EN artifact, package and journal identities. Russian outputs contain only `values-ru`, retaining their prepared English fallback inside that configuration. They do not install the full English dictionary. Root owns signed delivery, compatibility probes, enable and cleanup; agent activation alone does not admit resources. Before EN enable or fresh rebind root disables its own EN candidates, and the agent checks actual unoverlaid English values against the exact immutable ledger. Still-cached applied corrections remain pending and cannot become native proof. Current English readback requires the actual owner locale to be English.

Setting A9 has no prepared resource delta and can report explicit `handler-only` readiness for the locale guard and system observation. SystemUI A11 and other zero matches have no prepared delta; this makes no claim that their whole native English interface is free of Chinese text. Resource readiness and handler readiness are separate.

Both language agents share one owner for the exact Settings locale entry and presenter methods. Known selected Chinese and English remain native choices; admitted Russian retains English fallback. Unsupported language entries use English rather than the OEM Chinese default. Registration never calls a locale setter, and English stop preserves the selected locale and Russian support. Launcher separately owns the locale applied to launched applications and follows the selected system locale independently of language agent activation.

## Verification boundary

Host tests and source metadata do not establish A9/A11 OMS/idmap, skin resource lookup, actual Binder configuration delivery, cached screen refresh, restart or cleanup. These need the delivered artifact and separate runtime verification. QNX English remains native; this agent does not replace its English slot.

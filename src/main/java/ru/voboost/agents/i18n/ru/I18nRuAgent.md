# Russian language

Agent: i18n-ru
Status: stable
Target processes: com.qinggan.app.setting | com.qinggan.app.launcher | com.qinggan.app.vehiclesetting | com.qinggan.app.settingnewwork | com.qinggan.systemui | com.qinggan.bluetoothphone | com.qinggan.media

## Compatibility

chip = 8155
vehicle = free
android = 9 | 11
powertrain = ev | hybrid
market = china

## Purpose

Adds Russian to the native language selection only after root-owned resource admission. It does not choose Russian automatically. English and Chinese remain native choices; an unknown locale falls back to English.

## Current implementation

Resource components and completion ledgers are prepared for seven Android owners on A9/A11; exact inputs and commands are in the [translation tooling guide](../../../../../../../../../voboost/docs-dev/translation-tooling.md). Compatibility uses actual controller methods, resource types, format contracts and resource readback, never an APK or firmware fingerprint. Root owns signed overlay delivery, idmap, context readback and early cleanup. Delivered-artifact integrity remains separate from compatibility. The agent reads its immutable registered coverage ledger and probes target resources without opening package files or accepting artifact fingerprints in admission; root verifies the delivered overlay before enable and resource readback. A five-key admission probe cannot publish Russian. Native controls retain OEM geometry, typography and animation.

Locale changes use the platform controller; readback directly queries ActivityManager configuration without LocalePicker's JVM fallback. Actual known locale observations use an authenticated generation-fenced event for root and QNX. No CAN language extension or English QNX slot replacement is performed.

Production RU overlays contribute only `values-ru`, including prepared English fallback where Russian is untranslated. They do not replace native English with the full prepared dictionary. Independently enabled `i18n-en` contributes only admitted corrections to Chinese leftovers in native English; both may remain enabled. RU English observation uses unchanged native English witness strings. The exact Settings controller, presenter and signal hooks share one process-local owner with EN and the existing native fallback. Registration does not select a locale. Existing RU disable behavior leaves selected Russian for English; EN disable preserves the current locale.

If an Android resource owner restarts while the system remains Russian, root keeps its unique enabled signed RU overlay and issues a new readback bound to the new process epoch. The restarted agent checks controller capabilities, the full native English resource contract and Russian readback again before admission. A missing, changed or ambiguously enabled overlay cannot reuse the old admission. New RU activation and English deltas retain the ordinary native-baseline preflight.

On QNX, stopping before any private `addKzbFile` attempt detaches the view selector while preserving the confirmed EN/ZH selection, so the next ON can initialize it again. A failed detach or an attempted private pack load still requires an owner restart; selecting a builtin dictionary does not prove private packs were unloaded.

## Limitations

Metadata classifies the agent as stable; this does not establish runtime admission. Completion ledgers retain admission=unverified and runtimeApplied=false. Host checks do not prove RRO admission, ordinary/skin readback, early cleanup or QNX acknowledgement. A9/A11 need separate runtime checks. Removing injection needs a fresh target process; root cleanup remains a separate acknowledged transaction.

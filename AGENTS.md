# Inheritance

- Follow [common Voboost rules](../voboost-codestyle/AGENTS.md).
- Use the [common Russian glossary](../voboost/GLOSSARY.ru.md) for Russian prose.

# Architecture

- Production Java lives in `src/main/java/ru/voboost/agents`, `src/main/java/ru/voboost/reflect`, and `src/main/java/ru/voboost/ui`. Agent unit tests are colocated in `Agent.test/`, use `*TestUnit.java`, and retain the production package; existing shared and unmigrated tests remain in `src/test/java`.
- Keep subject-oriented Java packages. Do not introduce source roots named `hosts` or `features`.
- The root Java project builds `agent-common.dex` and one canonical `agent-<id>.dex` per logical module with Android targets. Those targets share its exact file, size, SHA-256, and entry class. QNX-only agents keep their logical metadata and native descriptor together in `src/main/cpp/agents` and ship only a native module.
- `stubs/` owns compile-only OEM APIs and Android fixture applications. Stubs never enter production DEX or the release catalog.
- Settings has one process-local surface host and one contribution registry. Contributions do not hook the OEM menu independently.
- OEM UI discovery is structural and symbolic. Reject missing or ambiguous capabilities without partial mutation.
- Do not add numeric OEM resource profiles, Voboost-owned geometry, padding, fallback UI, resource APKs, or `src/main/oem`.
- Keep Java 8 source and bytecode compatibility and compile production against Android SDK `android.jar`. Do not use Java lambdas in production.

# OEM evidence

- Use the retained corpus `/Users/vitaly/Yandex.Disk.localized/voyah-source` for OEM research; do not pull and decompile device APKs again. Start with `docs/00-index.md`; retrieval uses `tools/rag/voyah_rag.py`, with generated indexes in `rag/`.
- For Free Android 9 6.0.3 CN Settings, the primary source is `decompiled/Setting-93ecb87389b6-free-09-chinese-20260106-6.0.3` under that corpus. Verify artifact identity through `APK_ORIGIN.md`; critical decompiled control flow requires retained bytecode evidence.
- `decompiled/Setting-0845f65e4b03-free-09-chinese-20230712-evr8155` is an older 8155 EV reference, not hybrid evidence. Prefer the 6.0.3 baseline when they differ, record the difference, and do not infer cross-firmware compatibility.
- The shared UI ABI lives in `src/main/java/ru/voboost/ui`; the Qinggan OEM implementation lives in its `qinggan/` package. Verify geometry against the target OEM layouts and `docs/07-ui` in the corpus; preserve the existing prohibition on Voboost-owned geometry and fallback UI.

# Catalog and signing

- `agents.json` contains semantic agent data. `file` and `entryClass` belong to each target row, not to the logical agent row.
- The release profile declares stable agents and explicit development candidates. Every build is release-only: `voboostAgentSet` accepts `release` only, candidates retain nonstable metadata and may live with their tests and specs in this tree without entering the payload, and `buildRelease` builds the stable release set.
- The stable `vehicle-drive-pedestrian-warning` agent ships its QNX `light` module in every release. `runQnxPwModuleBuild` compiles `libagent-vehicle-drive-pedestrian-warning.so` from `src/main/cpp/agents/vehicle/drive/pedestrianwarning`, and `generateManifest` catalogues the `light` target when `-PpwNativeModuleDirectory` names the compiled module; the product release closure passes that directory in every build.
- `agents.json.sig` is a raw 64-byte Ed25519 signature over exact `agents.json` bytes. Signing keys come only from protected environment inputs.

# Commands

- `./gradlew check`: Java tests, formatting, DEX/catalog/stub checks, direct OpenSpec validation, and forbidden-layout/resource checks.
- Complete OEM matrix prerequisites: prebuild with `./gradlew runOemTestDriverBuild -PoemTestDriverInjectProjectDir=/absolute/inject -PoemTestDriverOut=/absolute/project-local-receipt.json` and pass its actual receipt SHA as `-PoemDriverSha=<sha256>` plus `-PoemInjectProjectDir=<absolute-inject-path>` to `./gradlew check`; preserve the Cargo build environment between both commands.
- `./gradlew build`: build and verify the agent bundle and all stubs.
- `./gradlew buildRelease`: build the unsigned or disposable-signed component artifacts used by product release orchestration.

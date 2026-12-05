# Agents release

## Purpose

Define the independently built Voboost agent component closure.
## Requirements
### Requirement: Production source uses the root Java layout

Production Java SHALL live only below `src/main/java/ru/voboost/agents` and `src/main/java/ru/voboost/reflect`. Production tests SHALL live below `src/test/java`. The repository SHALL NOT contain top-level `agents`, `reflect`, `ui`, or `ui-res`, `src/main/oem`, `package.json`, or `package-lock.json`.

#### Scenario: The repository layout is verified

- **WHEN** the component verification runs
- **THEN** every forbidden legacy path and Node manifest is absent

# Gate: ./gradlew verifyRepositoryLayout

Gate contract: Maps: Requirement `Production source uses the root Java layout`; Scenario `The repository layout is verified`. Preconditions: The complete target checkout is present. Observable result: The named Gradle task rejects every forbidden path or manifest. Evidence boundary: Host repository structure only; DEX behavior is separate.

### Requirement: The Gradle 8.9 wrapper supports Windows checkout

The repository SHALL contain the canonical POSIX launcher, a real CRLF Windows batch launcher, wrapper JAR, Gradle 8.9 distribution URL, and pinned distribution SHA-256. `gradlew.bat` SHALL invoke `java.exe` and `GradleWrapperMain` and SHALL NOT contain a POSIX shebang.

#### Scenario: Wrapper files are inspected on the host

- **WHEN** repository verification reads `gradlew.bat` and wrapper properties
- **THEN** the Windows launcher grammar and pinned Gradle 8.9 identity are present

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentWindowsGradleWrapperTest.gradlewBatIsTheGradle89WindowsLauncher'

Gate contract: Maps: Requirement `The Gradle 8.9 wrapper supports Windows checkout`; Scenario `Wrapper files are inspected on the host`. Preconditions: Generated wrapper files are present. Observable result: The named test checks CRLF batch syntax, Java resolution, wrapper main invocation, Gradle 8.9 URL, and distribution digest. Evidence boundary: Static cross-platform launcher evidence only; execution under Windows remains unverified.

### Requirement: OEM binary identity is not applicability authority

Agent metadata, contract catalogs, and runtime selection SHALL NOT use OEM APK paths, versions, certificates, file stamps, firmware names, or artifact hashes as target authority. Exact binary SHA-256 values MAY remain only in an owned byte-patch contract whose input and output identities are the behavior being verified.

#### Scenario: Agent source and metadata are audited

- **WHEN** repository verification scans every production Java and JSON input
- **THEN** OEM binary selectors are absent and SHA terminology remains in its explicit integrity owners

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentTargetingRejectsOemBinaryIdentityTest.runtimeApplicabilityUsesContractsInsteadOfApkIdentity'

Gate contract: Maps: Requirement `OEM binary identity is not applicability authority`; Scenario `Agent source and metadata are audited`. Preconditions: The complete production source and metadata tree are present. Observable result: The named test rejects OEM package archive, version, certificate, path, file-stamp, and unauthorized fixed-digest selectors. Evidence boundary: Host source and metadata policy only; live structural contract observation remains separate.

### Requirement: The release closure is shared per logical module and versionless

The component SHALL produce `agent-common.dex`, one canonical `agent-<id>.dex` for each selected logical module with Android targets, `agents.json`, and `agents.json.sig`. Every Android target process of a logical module SHALL reference the same exact DEX file, size, SHA-256, and entry class. Process, boot policy, and applicability SHALL remain target semantics rather than shared binary identity. Schema 2 SHALL retain all Android target rows and add target-scoped `platform`, `domain`, and `entryAbi`. The tuple SHALL be `android/android/android-java-v1` or `qnx/cluster/voboost-agent3-v1`. Native targets SHALL omit `entryClass`; a catalog containing native targets SHALL include `clusterRuntime` identity. A QNX-only logical agent SHALL carry a native module target and its Settings metadata, with no Android target, Android registry entry, or DEX. Shared filenames SHALL be accepted only within one logical module with identical identity; conflicting identity, cross-module reuse, and case-folded filename collisions SHALL be rejected. A logical agent row SHALL NOT contain `file` or `entryClass`; each Android target row SHALL contain its exact `process`, `file`, `size`, `sha256`, `entryClass`, and `boot` values. Every declared DEX SHALL exist exactly once in the generated closure, and no additional DEX SHALL be accepted.

#### Scenario: A multi-target catalog is generated

- **WHEN** the default component catalog is generated from current metadata
- **THEN** every logical target retains one target row, all Android rows of one logical module share one versionless DEX, and the common runtime is `agent-common.dex`

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentManifestSchemaTest.manifestUsesVersionlessCoreAndTargetLevelModuleIdentity'

Gate contract: Maps: Requirement `The release closure is shared per logical module and versionless`; Scenario `A multi-target catalog is generated`. Preconditions: Production classes and DEX files have been generated. Observable result: The named host test compares catalog fields, target processes, DEX filenames, sizes, hashes, and exact inventory. Evidence boundary: Host generation and DEX bytes only; injection into OEM processes remains unverified.

#### Scenario: Shared file declarations are validated

- **WHEN** two targets of one logical module reference a shared file
- **THEN** identical full identities coalesce, and different per-target boot policies remain valid, and a different size, SHA-256, entry class, logical owner, or case-folded filename alias is rejected

# Gate: ./gradlew verifyAgentBundleManifestContract

Gate contract: Maps: Requirement `The release closure is shared per logical module and versionless`; Scenario `Shared file declarations are validated`. Preconditions: The production bundle manifest parser is available. Observable result: The named task accepts shared same-module identities with different per-target boot policies and legacy distinct files, then rejects conflicting size, SHA-256, entry class, cross-module ownership, case-folded filenames, and aliases of common. Evidence boundary: Host catalog admission only; target loading requires separate evidence.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentManifestSchemaTest.multiTargetAgentsReuseOneExactDexIdentityAndRetainEveryFontProcess'

Gate contract: Maps: Requirement `The release closure is shared per logical module and versionless`; Scenario `A multi-target catalog is generated`. Preconditions: The current generated catalog is available. Observable result: The named test verifies identical full DEX identity across every multi-target module and preserves all 42 font processes. Evidence boundary: Host catalog projection only; runtime applicability and process loading remain separate.

### Requirement: Beta1 release payload contains only stable agents

The source baseline SHALL contain the `stableAgents` from `release-profile.json` and the Settings-only `ui-qinggan` executor. Nonstable feature metadata, implementations, helper packages, and their tests MAY be present only for explicitly declared `developmentCandidates`; those candidates SHALL retain nonstable status until accepted. The default `agents.json` SHALL contain exactly the stable selected closure. The default generated Android registry and DEX inventory SHALL contain only the stable modules with Android targets. The explicit `development` agent set MAY include declared unstable candidates for verification, but `buildRelease` SHALL reject that set.

#### Scenario: The beta1 baseline is built

- **WHEN** the beta1 source baseline and release profile are built
- **THEN** stable metadata matches the stable profile, nonstable source agents are explicitly declared candidates, no candidate appears in the default release catalog, and the declared and actual DEX inventories agree exactly

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentMetadataSelectedBuildSetTest.defaultGeneratedRuntimeSetIsExactlyTheReleaseProfileSelection'

Gate contract: Maps: Requirement `Beta1 release payload contains only stable agents`; Scenario `The beta1 baseline is built`. Preconditions: The beta1 metadata tree, release profile, and generated registry are present. Observable result: The named test checks authored candidate declarations and compares stable IDs and default generated registry IDs with the stable profile. Evidence boundary: Host source and registry inventory only.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentManifestSchemaTest.plannedAgentsAreAbsentFromCatalogAndDexClosure'

Gate contract: Maps: Requirement `Beta1 release payload contains only stable agents`; Scenario `The beta1 baseline is built`. Preconditions: The generated manifest and DEX descriptor placement are present. Observable result: The named test rejects deferred payload content and compares declared and actual DEX inventories exactly. Evidence boundary: Host catalog and DEX placement only; target loading requires separate evidence.

### Requirement: The catalog has an independent Ed25519 signature

`agents.json.sig` SHALL be a raw 64-byte Ed25519 signature over the exact bytes of `agents.json`. Ordinary local verification MAY generate a disposable in-memory identity, SHALL verify its signature before discarding the key pair, and SHALL NOT persist private material.

#### Scenario: A local component closure is built without protected signing input

- **WHEN** `VOBOOST_AGENTS_SIGNING_KEY` is absent and the signing task runs
- **THEN** it writes a self-verified 64-byte `agents.json.sig` without writing private key material

# Gate: ./gradlew signAgents

Gate contract: Maps: Requirement `The catalog has an independent Ed25519 signature`; Scenario `A local component closure is built without protected signing input`. Preconditions: JDK 17 provides Ed25519 and no protected key environment value is set. Observable result: The named task signs exact catalog bytes, verifies the disposable signature in memory, and emits a 64-byte detached signature. Evidence boundary: Local disposable signing only; protected CI identity and publication remain unverified.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentReleaseBuildSecurityContractTest.signingSecretIsExecutionOnlyAndReleaseBuildVerifiesTheBundle'

Gate contract: Maps: Requirement `The catalog has an independent Ed25519 signature`; Scenario `A local component closure is built without protected signing input`. Preconditions: The root Gradle source is present. Observable result: The named test proves the signing key is read only at task execution, key bytes are cleared, disposable private material is not written, and `buildRelease` includes bundle verification. Evidence boundary: Host build-source policy only; protected signing remains unverified.

### Requirement: Protected signing uses the catalog trust role

A protected component build SHALL read the PKCS#8 signing key only from `VOBOOST_AGENTS_SIGNING_KEY` and SHALL publish the exact `agents.json` and `agents.json.sig` pair verified under the product catalog trust role.

#### Scenario: The protected component closure is signed and published

- **WHEN** protected release orchestration requests the agent closure
- **THEN** the final exact catalog bytes and detached signature verify under the configured agent catalog trust root

# Unverified: Protected catalog signing and publication

### Requirement: Production DEX descriptor placement is closed

Each production class SHALL be assigned to `agent-common.dex` or to the single DEX of exactly one selected logical agent or executor. Shared runtime classes SHALL appear only in `agent-common.dex`. A root-package helper with one logical consumer SHALL have explicit ownership and SHALL be placed with that consumer; `AgentBinaryPatchPlan` belongs to `font-cyrillic` and SHALL be absent from common. The build SHALL NOT create per-process copies of the same logical module DEX. Missing definitions, duplicate ownership, unexpected classes, and extra DEX files SHALL fail verification.

#### Scenario: The current production closure is inspected

- **WHEN** descriptor verification reads every generated DEX
- **THEN** actual descriptors equal the generated placement table and all project references resolve within the closure

#### Scenario: Common and every logical module use separate classloaders

- **WHEN** `agent-common.dex` is represented by a parent loader and each of the eight logical modules is represented by its own child in turn
- **THEN** common loads without module definitions, every child resolves common plus its own module, and a sibling module remains unavailable

# Gate: ./gradlew verifyProductionDexOwnership

Gate contract: Maps: Requirement `Production DEX descriptor placement is closed`; Scenario `The current production closure is inspected`. Preconditions: Android build-tools provide D8 and dexdump. Observable result: The named task compares exact descriptors and project references for every DEX, checks the post-D8 `AgentEntry` ABI methods, and checks each target entry constructor and `Agent.start` descriptor. Evidence boundary: Host DEX inspection only; ART classloading and target runtime behavior remain unverified.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentLoaderTopologyTest.commonLoadsWithoutModulesAndEveryChildSeesOnlyItsModule'

Gate contract: Maps: Requirement `Production DEX descriptor placement is closed`; Scenario `Common and every logical module use separate classloaders`. Preconditions: Generated class placement and compiled class bytes are available. Observable result: The named test creates strict parent/child loader pairs for all eight logical modules, resolves every owned class, rejects a sibling class, and proves the static test registry is absent from common. Evidence boundary: Host `.class` loader topology only; Android DexClassLoader and implant integration remain unverified.

### Requirement: Release coverage is measured against the DEX closure

The repository SHALL merge root JVM and every non-empty OEM-stub unit-test execution into one JaCoCo report over the unique class descriptors selected by `descriptor-placement.tsv`. It SHALL publish separate release, common, and module reports and SHALL enforce non-regression floors for lines and branches. Planned classes SHALL remain outside the release denominator. Production classes, Android adapters, anonymous classes, and generated Java that ships in a DEX SHALL NOT be excluded. Runtime classes loaded without a filesystem location SHALL be instrumented; only JDK-internal generated classes MAY be excluded from instrumentation. Critical Android seams whose behavior is executed through Robolectric SHALL also have an exact mandatory testcase inventory because host coverage does not prove ART, JNI, LSPlant, device, or vehicle behavior.

#### Scenario: The complete host suite records release coverage

- **WHEN** the release coverage gate runs from the current source and generated DEX placement
- **THEN** every host test task executes, release/common/module line and branch floors hold, every critical class floor holds, and every named Android seam testcase is present and successful

# Gate: ./gradlew verifyReleaseCoverage

Gate contract: Maps: Requirement `Release coverage is measured against the DEX closure`; Scenario `The complete host suite records release coverage`. Preconditions: Production classes, DEX placement, root tests, OEM fixture tests, and JaCoCo 0.8.12 are available. Observable result: The named task derives class sets from exact DEX placement, merges all host execution data, enforces release/common/module and critical-class floors, and requires the exact critical semantic test inventory. Evidence boundary: Pre-D8 host JVM and Robolectric coverage only; generated DEX execution under ART, native registration, LSPlant, device, and vehicle behavior remain unverified.

### Requirement: OEM acceptance pins the executable actually launched

Every host OEM driver launch in acceptance SHALL require the canonical `oemDriverSha` input and compare it with SHA-256 of the actual executable bytes before starting a process. Nested Gradle invocations SHALL forward the same pin to every driver consumer. A missing, malformed or mismatching pin SHALL fail rather than execute an unbound driver or produce accepted evidence.

#### Scenario: A different executable is substituted under the driver path

- **WHEN** the resolved executable bytes differ from the acceptance pin
- **THEN** the client SHALL reject them before process launch

#### Scenario: The executable matches the canonical pin

- **WHEN** the actual executable matches one full lowercase SHA-256 and the input is forwarded to the consumer
- **THEN** the identity check SHALL permit that executable and SHALL reject later byte mutation or a missing or malformed pin

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentOemDriverIdentityTest.rejectsWrongHashBeforeStartingAProcess'

Gate contract:
Maps: `OEM acceptance pins the executable actually launched`; `A different executable is substituted under the driver path`.
Preconditions: A temporary executable writes a launch marker; the caller supplies a different canonical pin.
Observable result: The production host-test client rejects the digest mismatch and the launch marker is absent.
Evidence boundary: Host harness executable admission only; no device process or shipped daemon is launched.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentOemDriverIdentityTest.acceptsExactBytesAndRejectsMutationAndInvalidPins'

Gate contract:
Maps: `OEM acceptance pins the executable actually launched`; `The executable matches the canonical pin`.
Preconditions: A known executable fixture, its exact digest, changed bytes and missing or malformed expected identities.
Observable result: Exact bytes pass verification; mutations and invalid identities fail before launch.
Evidence boundary: Host byte-identity validation only; the full offline acceptance gate separately exercises the forwarded pin through its nested suites.

### Requirement: Generated spacing classes retain exact DEX source ownership

The DEX source inventory SHALL include only the declared generated `ComponentSpacing.java` accessor output. Its compiled class SHALL belong to `agent-ui-qinggan.dex` and SHALL NOT enter `agent-common.dex`. Other compiled classes without a declared source SHALL be rejected before D8 publication; adding one generated source SHALL NOT broaden admission to arbitrary generated directories.

#### Scenario: The declared accessor is compiled

- **WHEN** the verified spacing generator output reaches the actual split DEX build
- **THEN** the class is partitioned only into the Qinggan executor DEX and its placement survives post-D8 verification

#### Scenario: An undeclared compiled source is encountered

- **WHEN** the exact ownership resolver receives an unknown generated class
- **THEN** the build rejects it rather than inferring ownership from its package

# Gate: ./gradlew verifyProductionDexOwnership

Gate contract: Maps: Requirement `Generated spacing classes retain exact DEX source ownership`; Scenarios `The declared accessor is compiled` and `An undeclared compiled source is encountered`. Preconditions: Actual compiled sources and declared generator output are available. Observable result: The build resolver checks the declared accessor owner, executes an unknown-generated-class rejection mutation fixture using the production lookup, then D8 placement is compared with the exact ownership inventory. Evidence boundary: Local component DEX build and post-D8 ownership only; this does not prove loading on a running vehicle.

### Requirement: Startup priority is explicit signed agent metadata

Each beta1 agent and executor description SHALL declare startupPriority as vehicle, interface, applications or background. Release catalog generation SHALL preserve that field in the signed catalog independently of UI order. Vehicle-state agents SHALL declare vehicle, Settings and its executor interface, font background, and other beta1 agents applications. Missing and unknown authored values SHALL stop generation.

#### Scenario: Beta1 metadata declares the startup stages

- **WHEN** the component validates its authored descriptions
- **THEN** all seven stable agents and the executor declare their assigned stage and malformed values are rejected

# Gate: ./gradlew verifyStartupPriorityMetadata

Gate contract: Maps: Requirement `Startup priority is explicit signed agent metadata`; Scenario `Beta1 metadata declares the startup stages`. Preconditions: Eight authored descriptions and malformed missing, unknown, uppercase and numeric variants. Observable result: Production metadata validator accepts assigned stages and rejects malformed variants. Evidence boundary: Host authored metadata; signed catalog projection and runtime restoration remain separate validation.

### Requirement: Every user-facing agent starts disabled

The generated agent catalog SHALL set `activation.default` to `false` for every checkbox agent.

#### Scenario: The release catalog is generated

- **WHEN** the release catalog is generated from current agent metadata
- **THEN** every checkbox agent has the boolean activation default `false`, including `vehicle-drive-pedestrian-warning` and `vehicle-drive-forced-ev`

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentManifestSchemaTest.allCheckboxAgentsAreDisabledByDefault'

Gate contract: Maps: Requirement `Every user-facing agent starts disabled`; Scenario `The release catalog is generated`. Preconditions: The production catalog generator runs against the selected release agents. Observable result: The test verifies the boolean default of every generated checkbox agent and requires both vehicle agents in the tested inventory. Evidence boundary: Host-generated catalog defaults only. First installation and the native Settings widget require target evidence.

## Unverified

### Unverified: Protected catalog signing and publication

Affected Requirement: `Protected signing uses the catalog trust role`; Scenario: `The protected component closure is signed and published`. Unavailable observation: signature verification under the protected release trust root and immutable publication bytes. Reason: protected CI keys and product release authority are not available in the local lane. Closure evidence: one protected workflow run that verifies and republishes the exact catalog and signature bytes.


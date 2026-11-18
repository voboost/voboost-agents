# Agent Font Cyrillic specification

## Purpose

Define how `font-cyrillic` is admitted to exact stock processes, intercepts font loading across those processes, verifies the semibold bytes, and returns to stock behavior when disabled.

## Requirements

### Requirement: Font injection authority is an exact 42-process set

The signed agent metadata SHALL contain exactly the committed 42-process China target set. It SHALL NOT contain wildcards, dynamically discovered packages, secondary processes, or `com.qinggan.app.driving`. A process absent from a particular vehicle SHALL simply remain undiscovered; its absence SHALL NOT weaken or expand authority for another process.

#### Scenario: Metadata and generated manifest preserve the audited set

- **WHEN** the authored metadata is compiled into the signed agent manifest
- **THEN** both representations contain the same 42 unique process names, every target is non-boot, and `com.qinggan.app.driving` is absent

# Gate: ./gradlew :test --tests 'ru.voboost.agents.font.cyrillic.FontCyrillicTargetSetTest.metadataAndGeneratedManifestPreserveExactAuditedProcessAuthority'

Gate contract: Maps: Requirement `Font injection authority is an exact 42-process set`; Scenario `Metadata and generated manifest preserve the audited set`. Preconditions: The real metadata and generated signed-input manifest are available. Observable result: The named tests compare both representations with the complete audited set and prove that runtime contracts do not duplicate package or process authority. Evidence boundary: Host metadata and manifest evidence only; process discovery, UID and SELinux identity checks, injection, and rendering on a device remain separate.

### Requirement: Font applicability is the complete China candidate matrix

The `font-cyrillic` applicability filter SHALL admit chip `[8155,nxp]`, vehicle `[free,dreamer]`, Android `[9,11]`, powertrain `[ev,hybrid]`, and market `china`. These axes SHALL only decide whether runtime probing is attempted. They SHALL NOT select firmware, APK, process, Java contract, or font bytes.

#### Scenario: A supported China profile is evaluated

- **WHEN** any declared Free or Dreamer China profile with Android 9 or 11 and 8155 or NXP reaches agent selection
- **THEN** the candidate passes the metadata filter and support remains conditional on exact signed process authority, runtime method contracts, and font-byte identity

# Gate: ./gradlew :test --tests 'ru.voboost.agents.font.cyrillic.FontCyrillicTargetSetTest.metadataCarriesTheExactChinaApplicabilityMatrix'

Gate contract: Maps: Requirement `Font applicability is the complete China candidate matrix`; Scenario `A supported China profile is evaluated`. Preconditions: The real stable metadata is available. Observable result: The named test compares every applicability axis with the complete exact China candidate matrix. Evidence boundary: Host metadata evidence only; daemon-side applicability evaluation, runtime support, and vehicle behavior are not established.

### Requirement: Runtime selection uses public framework contracts and an optional OEM guard

The required runtime contract SHALL match the exact public method descriptors for `Resources.getFont(int)`, `TypedArray.getFont(int)`, `TypedArray.getResourceId(int,int)`, `TypedArray.getResources()`, and static `Typeface.createFromAsset(AssetManager,String)`. The exact public static `BoldTextView.getTypeface(Context,int)` contract SHALL be selected independently and MAY add a fourth hook when present. Absence of the optional OEM method SHALL NOT weaken or disable the three required framework hooks. Firmware names, APK hashes, resource names, and decompiler-generated one-letter names SHALL NOT select either Java contract.

#### Scenario: Required framework methods are available

- **WHEN** all required public framework methods have the declared names, owners, arguments, and return types
- **THEN** the core contract binds without requiring the OEM helper

#### Scenario: The exact OEM helper is available

- **WHEN** the process also exposes public static `BoldTextView.getTypeface(Context,int)` with the declared descriptor
- **THEN** the optional contract binds separately and the agent adds its guarded hook

# Gate: ./gradlew :test --tests 'ru.voboost.agents.font.cyrillic.FontCyrillicContractCatalogTest.publicFrameworkHooksAndOptionalExactOemGetterAreTypedSeparately'

Gate contract: Maps: Requirement `Runtime selection uses public framework contracts and an optional OEM guard`; Scenarios `Required framework methods are available` and `The exact OEM helper is available`. Preconditions: The generated core and optional contract catalogs are loaded. Observable result: The tests assert the complete typed binding set, separation of the optional OEM contract, and absence of firmware, package, process, resource-name, or font-hash predicates. Evidence boundary: Host contract-definition evidence only; reflection and hook installation in target processes require device evidence.

### Requirement: Font hooks preserve stock execution and install transactionally

Every font hook SHALL run after the stock loader. The agent SHALL replace the result only after the requested resource resolves to the exact accepted font bytes; stock exceptions, unknown resources, and failed processing SHALL preserve the stock outcome. Installation SHALL commit only after all three required hooks and, when selected, the optional hook are installed. Partial installation SHALL unhook acquired handles in reverse order. Failed unhook SHALL retain cleanup authority and block a new start until cleanup succeeds.

#### Scenario: All selected hooks install

- **WHEN** the three required hooks and an available optional hook install successfully
- **THEN** the lifecycle becomes active and later stop removes all four hooks in reverse order

#### Scenario: A later hook fails to install

- **WHEN** installation fails after an earlier hook was acquired
- **THEN** the transaction rolls back the earlier hook and does not publish an active lifecycle

#### Scenario: Physical unhook fails

- **WHEN** stop cannot remove one owned hook
- **THEN** cleanup remains pending, a fresh start is rejected, and a later stop retries the retained handle

# Gate: ./gradlew :test --tests 'ru.voboost.agents.font.cyrillic.FontCyrillicLifecycleTest.assetHookCommitsWithAllSelectedHooksAndRollsBackWithThem'

Gate contract: Maps: Requirement `Font hooks preserve stock execution and install transactionally`; Scenarios `All selected hooks install` and `A later hook fails to install`. Preconditions: The host fixture supplies deterministic hook handles and callbacks for the real four-hook lifecycle transaction. Observable result: The named test asserts AFTER-only callbacks, commit, reverse stop order and rollback when the asset or optional OEM hook fails. Evidence boundary: Host lifecycle behavior only; LSPlant installation and removal on Android 9 or 11 remain unverified.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.font.cyrillic.FontCyrillicLifecycleTest.failedUnhookBlocksStartUntilCleanupRetrySucceeds'

Gate contract: Maps: Requirement `Font hooks preserve stock execution and install transactionally`; Scenario `Physical unhook fails`. Preconditions: An owned hook refuses its first physical unhook. Observable result: Cleanup debt blocks restart and a later successful unhook clears the debt. Evidence boundary: Host lifecycle ownership only; actual native unhook requires Android evidence.

### Requirement: Semibold patching accepts only the exact font byte identity

The agent SHALL decide eligibility from the bytes read for the requested resource, not from its resource name. The compiled patch plan SHALL require input size 1,644,272 and SHA-256 `305f942097a1b65d1dca1c357c0197acf62346eea83e2fbe95cc55f62821f000`, verify every expected operation and the structural transformation, and require output SHA-256 `e8e460cdb59f41367d7c345aa1004f7d65c14c27685e60da5646a1385e846777`. After first qualification, the lifecycle MAY reuse the compact decision for the same weakly held Resources instance and resource ID without retaining font bytes; if the weak corrected `Typeface` value is collected, rebuilding it SHALL repeat byte verification. Unknown, malformed, already corrected, or otherwise unsupported bytes SHALL return the stock result without partial mutation.

#### Scenario: The exact defective font is requested

- **WHEN** the requested resource contains the accepted input bytes and passes every structural precondition
- **THEN** the agent creates a corrected in-memory `Typeface` only from the fully verified output

#### Scenario: The requested bytes do not match

- **WHEN** size, input SHA-256, operation bytes, structure, or output identity differs
- **THEN** no corrected `Typeface` is published and the stock result is preserved

#### Scenario: A qualified resource is requested again

- **WHEN** the same Resources instance and resource ID already have a byte-qualified stock or live corrected result
- **THEN** the agent reuses that compact decision without retaining or rereading font bytes; a collected corrected value requires a new byte-qualified build

# Gate: ./gradlew :test --tests 'ru.voboost.agents.font.cyrillic.FontCyrillicTrueTypeAdvanceFixTest.exactAndHostileFixturesProveTheCompleteTransformationBoundary'

Gate contract: Maps: Requirement `Semibold patching accepts only the exact font byte identity`; Scenarios `The exact defective font is requested` and `The requested bytes do not match`, structural and rejection scope only. Preconditions: Committed synthetic defective and corrected fonts and malformed and unknown byte samples are available. Observable result: The named test checks the structural transformation against the synthetic corrected fixture, idempotence, fail-closed behavior for hostile inputs, and rejection of synthetic fonts by the exact OEM patch plans without input mutation. Evidence boundary: Host structural transformation and rejection only; admission and output identity of the exact OEM font remain unverified by this gate, as do Android `Typeface.Builder` output and visible rendering.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.font.cyrillic.FontCyrillicIdentityCacheTest.qualifiedResourceReusesItsByteIdentityWithoutRetainingFontBytes'

Gate contract: Maps: Requirement `Semibold patching accepts only the exact font byte identity`; Scenario `A qualified resource is requested again`. Preconditions: The real weak owner-scoped cache contains a compact qualification key for one resource identity. Observable result: The named test proves that a repeated stock decision is returned without a new qualification attempt and that lifecycle clear removes the compact index. Evidence boundary: Host cache behavior only; Android resource immutability, I/O counts, garbage collection timing, and `Typeface` rebuilding require target or dedicated integration evidence.

### Requirement: Exact regular asset loading and existing SERIF ownership

The agent SHALL intercept `Typeface.createFromAsset(AssetManager,String)` after stock execution for `font/regular.ttf`. It SHALL correct only input size 1,697,868 and SHA-256 `b90b145194f1206b3d515e05d2bc2f27f2411aa0b6897f61755d7b812fe083c1`, expand compressed horizontal metrics while preserving unrelated glyphs and advances, and require output size 1,712,864 and SHA-256 `4f03e27101265730adf4634746350eb44aef725e8d8601a48a366a03cf8b6bd0`. Unknown or already corrected bytes, other asset paths, and stock exceptions SHALL preserve stock behavior. Startup SHALL replace an existing SERIF alias only when it equals the stock qualified asset Typeface. Stop SHALL restore the prior alias only while the corrected instance remains assigned. Style selection SHALL continue through the stock framework; existing views MAY retain their old Typeface until recreation.

#### Scenario: Compressed regular metrics are repaired exactly

- **WHEN** the exact supported regular bytes are requested
- **THEN** the output equals the committed corrected fixture and a drifted or corrected input is rejected without mutation

#### Scenario: Startup repairs an owned stock alias

- **WHEN** SERIF already refers to the stock qualified regular asset
- **THEN** startup assigns the corrected instance and stop restores the original alias

#### Scenario: An unrelated alias is retained

- **WHEN** SERIF refers to an unrelated Typeface
- **THEN** startup and stop preserve that alias while future exact asset requests receive the correction

#### Scenario: Stock asset failures and unrelated loads pass through

- **WHEN** the stock loader throws or another asset path is requested
- **THEN** the original result or throwable is preserved

# Gate: ./gradlew :test --tests 'ru.voboost.agents.font.cyrillic.FontCyrillicTrueTypeAdvanceFixTest.syntheticRegularFontProducesTheIndependentCorrectedFont'

Gate contract: Maps: Requirement `Exact regular asset loading and existing SERIF ownership`; Scenario `Compressed regular metrics are repaired exactly`, structural transformation scope only. Preconditions: Original synthetic regular and independently corrected fixtures are available. Observable result: Corrected metrics, source immutability and idempotence hold; exact OEM plans reject synthetic input. Evidence boundary: Host structural transformation only; compressed exact OEM bytes need separately supplied retained inputs and are not redistributed as fixtures.

# Unverified: Regular asset Android callback integration

Supporting host callback tests: `./gradlew :stubs:settings:testReleaseUnitTest --tests 'ru.voboost.agents.font.cyrillic.FontCyrillicAssetCallbackTest'` exercises real asset reads, alias identity fencing/restoration, future exact requests, other paths, stock exceptions and stopped callbacks with a writable fixture alias field. This does not prove Android native rendering or mutation of the final framework SERIF field.

### Requirement: Callback failures are lifecycle-fenced and bounded

Read, patch, and platform-build failures SHALL share one three-attempt budget per weakly held Resources and resource-ID lineage. A retryable failure SHALL keep the lifecycle active. The third cumulative failure SHALL disable further replacement attempts, preserve the stock result, and publish `failed` with reason `font-cyrillic-breaker-exhausted`. Late callbacks from an older lifecycle SHALL NOT replace a current result or repopulate cleared state.

#### Scenario: A recoverable callback succeeds after retry

- **WHEN** a processing attempt fails below the budget and a later owned attempt succeeds
- **THEN** status remains `active` with reason `font-cyrillic-patch-retryable` while retry is pending and the owned success clears that fault

#### Scenario: A callback exhausts its budget

- **WHEN** the third cumulative processing failure occurs for one lineage
- **THEN** further replacement attempts stop, the stock result is preserved, and state becomes `failed` with reason `font-cyrillic-breaker-exhausted`

# Gate: ./gradlew :test --tests 'ru.voboost.agents.font.cyrillic.FontCyrillicIdentityCacheTest.readAndExactIdentityFailuresShareOneThreeFailureBudget'

Gate contract: Maps: Requirement `Callback failures are lifecycle-fenced and bounded`; Scenarios `A recoverable callback succeeds after retry` and `A callback exhausts its budget`. Preconditions: The real cache and breaker are exercised with deterministic time and lifecycle owners. Observable result: The named tests assert shared budgets, bounded retry, recovery, terminal exhaustion, weak ownership, exact identity scoping, and stop-time clearing. Evidence boundary: Host cache and breaker behavior only; Android callback timing and memory pressure remain unverified.

### Requirement: Disabling the agent restores future stock font loading

Stop SHALL deactivate callbacks before removing hooks, clear weak cache and breaker state, and remove every owned hook in reverse order. It SHALL NOT modify system or APK files and SHALL NOT require a multimedia reboot. Font objects already assigned to existing views MAY remain visible until those views are recreated or their application restarts naturally.

#### Scenario: The agent is disabled successfully

- **WHEN** all owned hooks are removed
- **THEN** future font requests use stock loaders and stock bytes while no persistent font mutation remains

# Gate: ./gradlew :test --tests 'ru.voboost.agents.font.cyrillic.FontCyrillicLifecycleTest.assetHookCommitsWithAllSelectedHooksAndRollsBackWithThem'

Gate contract: Maps: Requirement `Disabling the agent restores future stock font loading`; Scenario `The agent is disabled successfully`. Preconditions: The host lifecycle has installed all four selected hooks. Observable result: The named test proves successful stop removes every hook in reverse order, clears the owned hook set, and leaves the lifecycle inactive. Evidence boundary: Host lifecycle state only; visible stock rendering of recreated views and actual LSPlant unhook require device evidence.

### Requirement: Physical system-wide font integration requires device evidence

Host unit, contract, catalog, and manifest gates SHALL NOT be treated as proof that all 42 target processes accept injection, that framework hooks work on both Android 9 and 11, that corrected glyph metrics render visibly, or that disabling the agent restores future stock rendering on a vehicle.

#### Scenario: Host font gates pass

- **WHEN** no rooted target-device run with correlated logs and visual comparison has been recorded
- **THEN** process coverage, live hook behavior, rendered metrics, cache behavior, and visible disable behavior remain unverified

# Unverified: Target system-wide font integration

### Requirement: Raw font reads expose bounded operation frontier

Font qualification SHALL preserve its byte, identity, cache, patch and exception semantics while emitting bounded DEBUG enter and returned/failure records for raw resource open, bounded reading and close, including qualified-cache rereads. Records SHALL NOT expose paths, contents or exception messages.

#### Scenario: A raw font operation blocks
- **WHEN** open, reading or close blocks
- **THEN** its enter record exists without a terminal record until the operation finishes

#### Scenario: Reading and closing both fail
- **WHEN** reading throws and close also throws
- **THEN** the read exception remains primary and the close exception remains suppressed

Supporting named gates: `FontCyrillicReadDiagnosticsTest.blockedOpenReadAndCloseExposeOnlyTheirUnreturnedOperation` and `FontCyrillicReadDiagnosticsTest.readAndCloseFailuresKeepOriginalPrimaryAndSuppressedExceptions`. Host frontier localization does not establish target AssetManager lock ownership.

### Requirement: One logical font checkbox owns both target implementations

The `font-cyrillic` logical agent SHALL retain its Android Java targets and one QNX Cluster native target in schema 2. Settings SHALL retain one canonical checkbox whose description contains only the localized catalog description of functionality. Cluster observations SHALL remain available independently and SHALL NOT change the checkbox value or add status or errors to its description.

#### Scenario: Cluster observation changes

- **WHEN** a Cluster observation is absent, applied, or failed
- **THEN** the panel retains the canonical checkbox and localized catalog description, while the independently published observation retains its actual state

# Gate: ./gradlew :test --tests 'ru.voboost.agents.settings.SettingsPanelDescriptionTest.panelKeepsOnlyCatalogDescriptionWithoutClusterRuntimeStatus'

Gate contract: Maps: Requirement `One logical font checkbox owns both target implementations`; Scenario `Cluster observation changes`. Preconditions: A confirmed font entry and independently admitted native snapshots are supplied. Observable result: One checked canonical control retains its EN/RU/ZH catalog descriptions; the separately published applied and failed states remain observable. Evidence boundary: Host panel composition and snapshot storage only; target OEM pixels remain unverified.

#### Scenario: Invalid target evidence is supplied

- **WHEN** target evidence contradicts the agent observation or identifies another agent
- **THEN** the invalid snapshot is rejected and valid target evidence remains admissible

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentClusterStateTest.rejectsInvalidTargetEvidence'

Gate contract: Maps: Requirement `One logical font checkbox owns both target implementations`; Scenario `Invalid target evidence is supplied`. Preconditions: Snapshots with contradictory target state or identity and a valid snapshot are supplied. Observable result: Contradictory snapshots are rejected and the valid snapshot is accepted. Evidence boundary: Host snapshot validation only.

### Requirement: Native metric transformation matches the Java structural algorithm

The native transformer SHALL preserve input bytes and produce the same corrected SFNT bytes as Java for the synthetic defective regular and semibold fixtures, including final checksums. Corrected, malformed, truncated and unsupported fonts SHALL pass unchanged. Production exact transformation SHALL require admitted input and output SHA-256 identities.

#### Scenario: Synthetic format 4 and format 12 fonts are corrected

- **WHEN** native and Java transform the original synthetic fixtures
- **THEN** both outputs equal the independently generated expected bytes and a second transform is unchanged

# Gate: ./gradlew testNativeFontParity

Gate contract: Maps: Requirement `Native metric transformation matches the Java structural algorithm`; Scenario `Synthetic format 4 and format 12 fonts are corrected`. Preconditions: C compiler and JDK are available. Observable result: Exact Java/native/independent expected bytes agree, with 63 and 64 repaired metrics and idempotence. Evidence boundary: Host synthetic fonts only; exact OEM admission and loader selection need external inputs.

#### Scenario: Invalid or unknown native input is rejected

- **WHEN** native transformation receives malformed, truncated, unsupported or undersized-capacity input
- **THEN** it returns unchanged without mutating input

# Gate: ./gradlew testNativeFontRejection

Gate contract: Maps: Requirement `Native metric transformation matches the Java structural algorithm`; Scenario `Invalid or unknown native input is rejected`. Preconditions: Original synthetic fixtures and bounded output capacity. Observable result: Malformed/truncated/null/unknown exact identity and insufficient capacity produce no transformation and input bytes remain unchanged. Evidence boundary: Host input admission only.

#### Scenario: Native SHA-256 handles padding boundaries

- **WHEN** exact identity hashing receives empty, short, block-boundary and long buffers
- **THEN** every digest equals the independent host SHA-256 implementation

# Gate: ./gradlew testNativeFontSha256

Gate contract: Maps: Requirement `Native metric transformation matches the Java structural algorithm`; Scenario `Native SHA-256 handles padding boundaries`. Preconditions: Host native SHA implementation and hashlib. Observable result: Exact digests agree for the named vectors and 55/56/63/64/65 byte boundaries. Evidence boundary: Host hashing only.

### Requirement: Native font buffers survive callback removal

The Agent3 implementation SHALL require the exact loader capability and admitted OEM image, stop future transformation when disabled, and retain admitted output buffers for the process lifetime. Once a transformed buffer has been supplied, stop SHALL return reload-required rather than restored.

#### Scenario: Callback admission and removal preserve live face buffers

- **WHEN** the loader capability is missing, then available, and the agent is enabled and stopped before and after a transformed buffer is supplied
- **THEN** unavailable admission fails, unknown bytes pass through, stop before transformation reports restored, and stop after transformation reports reload-required while the retained buffer stays readable

# Gate: ./gradlew testNativeFontLifecycle

Gate contract: Maps: Requirement `Native font buffers survive callback removal`; Scenario `Callback admission and removal preserve live face buffers`. Preconditions: Real Agent3 code runs with a host capability and isolated deterministic transform seam. Observable result: Admission fails closed, callback cache is reused without rewriting, removal blocks future transformations, retained bytes remain valid, and stop outcomes distinguish untouched and transformed lifetimes. Evidence boundary: Host module ownership only; exact QNX loader and FreeType faces remain unverified.

### Requirement: Exact QNX font loading remains gated by loader evidence

An admitted native font load SHALL invoke the OEM original exactly once with an admitted transformed buffer. Disabling SHALL remove future transformation without claiming existing faces have been restored.

#### Scenario: A retained OEM font reaches the actual QNX loader

- **WHEN** an admitted font is loaded through the exact QNX loader capability
- **THEN** the original receives one retained transformed buffer and disable reports the resource reload boundary honestly

# Unverified: Exact QNX font loading

## Unverified

### Unverified: Actual Navi focused Paint and visible Cyrillic spacing

Maps: Requirement `Physical system-wide font integration requires device evidence`; Scenario `Host font gates pass`.

Unavailable observation: Actual `com.pateonavi.naviapp` focused editor identity, corrected native Typeface-to-Paint binding, transported receipt tuple and visible glyph spacing under the exact root profile, process start and generation.

Why unavailable: These require the target runtime and correlated UI hierarchy and PNG. The current conditional Application observer owns only future resumed Activities, scoped focused TextView listeners and coalesced one-shot layout captures. It emits linked view/layout/Paint/fixed-public-sample records, never arbitrary focused text or its hash. Already-live unobserved Activities, unsupported renderers and derived or unknown Typeface identities remain unknown. Paint samples alone do not establish span/fallback shaping or rasterized rendering.

Supporting host evidence: `FontCyrillicPaintObserverTest.lifecycleFocusAndCoalescedTextCaptureUseActualPaintAndFinalLength` uses a real API28 Application, Activity and TextView to check final coalesced length, symbolic identity, actual Paint settings and fixed sample measurements. `focusSwitchDetachesOldTextWatcherAndReplacementEpochCannotEmitStaleCapture`, `unknownTypefaceAndPauseDestroyCleanupStayHonest`, `stopCancelsPendingRegistrationCaptureAndOldEpoch`, `lateRegistrationDoesNotInventExistingActivityAndRetriesAreBounded`, and `stopRemovesOneShotPreDrawAndNeverCapturesItsLaterDispatch` check the scoped ownership branches. These run with `./gradlew :stubs:settings:testReleaseUnitTest --tests 'ru.voboost.agents.font.cyrillic.FontCyrillicPaintObserverTest'`; they are host evidence, not a runtime rendering gate.

Supporting provenance evidence: `FontCyrillicAndroidCallbackTest.exactDefectiveRawFontRunsStructuralPatchBuilderAndFixedIdentityCache` qualifies real resource bytes, asserts exact corrected bytes at its deterministic builder and checks exact returned-object weak registry descriptors. Family/style/equality/object descriptions are not provenance. The deterministic builder is not native rendering. `api28SandboxNativeBuilderFailureLeavesProvenanceUnknown` records Robolectric 4.11.1 API28 FileDescriptor builder returning null and verifies stock Paint remains unknown. Both run with `./gradlew :stubs:settings:testReleaseUnitTest --tests 'ru.voboost.agents.font.cyrillic.FontCyrillicAndroidCallbackTest'`.

Closure evidence: Join complete actual view/layout/Paint/three-sample records by the verified native envelope and observer epoch/capture ID, bind them to the actual focused editor and controlled test input through UI hierarchy, and review correlated visible before/after PNG. Corrected provenance requires reference identity with a weak registry object created by an existing byte-qualified loader. Unknown provenance, incomplete captures and stale lifecycle do not close the runtime observation.

### Unverified: Target system-wide font integration

Maps: Requirement `Physical system-wide font integration requires device evidence`; Scenario `Host font gates pass`.

Unavailable observation: The host suite cannot observe injection and hooks inside the 42 target processes, visible glyph metrics, LSPlant cleanup, Android framework caches, or already-created views on a target vehicle.

Why unavailable: These observations require rooted Android 9 and 11 target devices with the signed beta1 artifacts and stock applications running under their real SELinux domains.

Closure evidence: Enable the agent on representative Free and Dreamer China vehicles, retain correlated daemon and agent debug logs for target discovery, identity verification, contract matching, every hook and font-identity step, compare visible Cyrillic text before and after activation, disable the agent, and verify future requests and recreated views use the stock font without a multimedia reboot.

### Unverified: Regular asset Android callback integration

Maps: Requirement `Exact regular asset loading and existing SERIF ownership`; Scenarios `Startup repairs an owned stock alias`, `An unrelated alias is retained`, and `Stock asset failures and unrelated loads pass through`.

Unavailable observation: Native AFTER interception, existing final SERIF alias mutation/restoration, stock style derivation and visible recreated-editor rendering are not covered by the host fixture field.

Why unavailable: The host fixture uses a writable alias field and a deterministic Typeface builder; target Android field access, native hooks and rasterization require a running emulator or device.

Closure evidence: Repeat real RU soft-key input on the retained Navi application after activation, record exact editable codepoints and editor screenshots, verify recreated views after stop, and separately retain physical vehicle acceptance.

### Unverified: Exact QNX font loading

Maps: Requirement `Exact QNX font loading remains gated by loader evidence`; Scenario `A retained OEM font reaches the actual QNX loader`. The native exact transformer has a separate host check against external retained KZB inputs; OEM font bytes are not shipped. Actual QNX loader resolution, FreeType face ownership, original-call counts and resource reload require an executed exact guest trace and physical acceptance. No guest or vehicle execution occurred in this task.

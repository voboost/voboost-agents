# Agent Launcher specification

## Purpose

Define how `launcher` exposes installed apps, controls native launcher visibility, and applies application-local window configuration.
## Requirements
### Requirement: OEM invocation diagnostics retain failures without success traces

Successful OEM reflection invocations SHALL emit zero per-invocation success diagnostic records. Every nonfatal target or reflection failure SHALL retain its target, outcome, error type, message, and stack diagnostic. VM-fatal failures SHALL escape unchanged.

#### Scenario: One thousand OEM invocations succeed

- **WHEN** one thousand OEM invocations return successfully
- **THEN** their results are preserved and no success diagnostic records are emitted

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentBoundedLoggingTest.oemSuccessIsBounded'

Gate contract: Maps OEM invocation diagnostics, One thousand OEM invocations succeed. Preconditions: exact production invoke method compiled with actual diagnostic formatting and a recording log boundary. Observable result: one thousand results and zero records. Evidence boundary: host JVM method slice, not Android reflection integration.

#### Scenario: Repeated OEM failures preserve detailed evidence

- **WHEN** repeated target failures, reflection failures, and a VM-fatal failure occur
- **THEN** every nonfatal failure emits its detailed record and the fatal error escapes unchanged

# Gate: ./gradlew :test --tests 'ru.voboost.agents.AgentBoundedLoggingTest.oemFailuresAndFatalPropagationRemain'

Gate contract: Maps OEM invocation diagnostics, Repeated OEM failures preserve detailed evidence. Preconditions: exact production invoke and runtimeFailure methods with actual diagnostic formatting and fatal classifier. Observable result: three target and three reflection failures retain all five fields and the fatal error escapes. Evidence boundary: host JVM method slice, not OEM or device execution.

### Requirement: Repeated account loading preserves dragged application order

After native OEM drag commits an account and screen order, an account update or reload that resolves to the same captured account identity and preferences handle SHALL preserve every positioned token. A fresh launcher runtime SHALL reconstruct that order from the same OEM preferences. A different account or preferences handle SHALL restore only the previous captured scope's owned tokens before reconciliation; stopping the agent SHALL remove its owned additions without changing stock, unknown or duplicate tokens.

#### Scenario: The same account loads again after drag

- **WHEN** an installed application moves from last to first, the same captured account updates and reloads, and a fresh runtime reads its persisted order
- **THEN** the application remains first on both screens and final stop restores the stock order and clears owned metadata

#### Scenario: The account identity changes

- **WHEN** an account update resolves to another account
- **THEN** only the captured previous scope is restored and the next scope preserves its stock, unknown and duplicate order through reconciliation and stop

#### Scenario: The preferences handle changes under the same account identity

- **WHEN** an account update resolves to the same ID with another preferences handle
- **THEN** only the captured previous scope is restored and no previous order is written into the new scope

# Gate: ./gradlew verifyLauncherOrderPersistence

Gate contract: Maps: Requirement `Repeated account loading preserves dragged application order`; Scenarios `The same account loads again after drag`, `The account identity changes`, `The preferences handle changes under the same account identity`. Preconditions: The named `LauncherAppsOrderPersistenceTest.sameAccountUpdateAndReloadRetainDraggedFirstPositionInNewRuntime` drives a source-faithful native move followed by captured production account update/reload and new Runtime; `differentAccountRestoresOnlyOldOwnershipAndStopsCleanly` and `sameAccountWithDifferentHandleRestoresOnlyCapturedOldScope` independently drive changed ID and changed handle. Observable result: Actual persisted CSV and reconstructed first beans preserve drag across same-scope loading; changed scopes restore only the captured previous ownership and stop preserves next stock/unknown/duplicate sequence while clearing metadata. The task requires all three successful named JUnit receipts without skips. Evidence boundary: Robolectric production Runtime and real SharedPreferences; target account login and guest reboot require separate evidence.

### Requirement: Managed icons preserve native fallback frame and colored silhouette

Outside the validated figural transparency, confident flat-background and authored adaptive branches defined below, managed application binding SHALL render the complete current application Drawable, including adaptive mask and layers, without changing OEM View geometry. With the complete symbolic OEM `folder_hotseat`, `ic_app_cloudapp_main` and `ic_app_cloudapp` resource set, Classic main screen `0` with a retained background SHALL preserve the native metal frame canvas, extent, lit rim and top reflection without resizing or recentering the frame. For that retained-background fallback, the native Cloud Space surface SHALL retain its original alignment inside that frame. Application luminance supplies recognizable detail without luminance inversion. Speedy Dash main screen and every secondary screen SHALL preserve application colors within the native Cloud Space colored tile body and rounded silhouette, excluding faint shadow from the fitting extent. Complete application content SHALL be fitted proportionally, preserving source bounds. Missing or partial native style resources, including unsupported NXP resources, SHALL preserve the original application Drawable without a partial style or imported artwork. Rebinding SHALL obtain current themed references; state and level changes SHALL invalidate rendered pixels. Owned raster caches SHALL be released on invalidation, replacement and failed render; a currently consumed frame SHALL remain valid until Canvas consumption completes.

#### Scenario: An adaptive or legacy application is bound

- **WHEN** managed binding receives a current adaptive or legacy icon with its own transparent margins and intrinsic size
- **THEN** the complete final Drawable uses the measured standalone-icon envelope for frameless figures, retained-background native frame or colored silhouette while keeping the accepted center while source bounds and OEM geometry/padding remain unchanged

#### Scenario: Theme or drawable state changes

- **WHEN** a managed holder is rebound after a native theme change or the bound Drawable state changes
- **THEN** final pixels follow the current reference and state without retaining the previous holder image

#### Scenario: Steel styling reuses native material

- **WHEN** a colored managed application with an unseparated opaque background is rendered with the complete current native style resource set
- **THEN** its symbol remains recognizable over the actual native frame pixels, lit rim and top reflection at the original native frame geometry

#### Scenario: A confident light application field is removed

- **WHEN** a managed icon has a confidently uniform light field and a darker two-color symbol
- **THEN** matte removes the field and frame, the symbol uses native steel material and opposite polarities retain equivalent alpha within the accepted standalone-icon envelope

#### Scenario: The native style resource set is incomplete

- **WHEN** one or more symbolic frame, surface or right silhouette resources are absent, or their active theme provider is temporarily unavailable
- **THEN** managed binding preserves the original application Drawable without a partial native style

#### Scenario: A stock item is bound

- **WHEN** a bean is not registered as a current managed application
- **THEN** the original OEM binder retains its native Drawable without normalization

For the existing stock pass-through scenario, bounded runtime diagnostics observe the exact unregistered bean, its declared OEM token and icon resource, and the native holder immediately before and after the managed binder boundary. They separately observe the real themed Drawable returned during the original OEM bind and compare that object with the completed holder background. Observation failures leave native binding operational; diagnostics never replace a Drawable, resolve an owned fallback, or suppress the OEM original. Fresh code generation, target process/PID, launcher generation and uniquely observed screen identity correlate the records. A complete observed stock inventory identifies every native bean/token/resource on each screen; a changed inventory invalidates its previous evidence, and successful provenance requires completed binding coverage for every inventory entry on both screens. Ambiguous, oversized or unavailable identity is not successful provenance.

# Gate: ./gradlew verifyLauncherStockBindProvenance

Gate contract: Maps: Requirement `Managed icons preserve native fallback frame and colored silhouette`; Scenario `A stock item is bound`. Preconditions: Named `LauncherAppsStockBindProvenanceTest.stockCallbacksRetainNativeBoundaryAndObserveOriginalThemeDrawableOnBothScreens` drives captured production bind and theme callbacks that wrap the real fixture OEM binder and current themed resource getter on both screen lists, starting from recycled native Views. Observable result: Actual bean token/resource and holder state are identical across the managed boundary; original dispatch completes, the exact returned theme Drawable becomes the holder background, and no managed wrapper enters stock binding. Missing original dispatch or any native token, resource or boundary mutation fails the named test. Evidence boundary: Robolectric API28 captured production callbacks and real Android Views/resources; fresh emulator provenance and final vehicle appearance remain separate evidence.

# Gate: ./gradlew verifyLauncherIconRendering

Gate contract: Maps: Requirement `Managed icons preserve native fallback frame and colored silhouette`; Scenarios `An adaptive or legacy application is bound`, `Theme or drawable state changes`, `Steel styling reuses native material`, `A confident light application field is removed`, `The native style resource set is incomplete`, `A stock item is bound`. Preconditions: Named `LauncherAppsIconRenderingTest` cases exercise retained native frame and Cloud silhouette and application assets through production registry/metadata/binding on native API28 Canvas: `adaptiveAndLegacyDrawablesUseNativeShapeGeometryWithoutChangingViews`, `rebindUsesCurrentNativeFrameAndStateChangesInvalidateRenderedPixels`, `unregisteredNativeBeanKeepsTheActualOemDrawable`, `nonSquareBoundaryContentAndTransparentIconsRemainUncropped`, `repeatedDrawsCachePixelsAndLevelChangesRefreshWithoutLeakingSourceBounds`, `steelRenderingReusesNativeFrameRimAndTopLightWithRecognizableDetail`, `nativeFrameLightingDoesNotDependOnMusic`, `flatBackgroundMattePreservesPolarityAndOmitsFrame`, `rightScreenUsesLargerNativeRadiusWithoutChangingApplicationRgb`, and `incompleteNativeStylePreservesOriginalDrawable`, `unavailableNativeThemePreservesOriginalAppDrawable`, and `missingOrChangedMusicDoesNotAffectNativeFrameOrColoredIcons`. Observable result: Actual output pixels retain native frame/rim/top light for the unseparated-background branch, omit the frame for successful matte/figural extraction with recognizable native-material detail, preserve right RGB with native rounding, follow the measured standalone-icon envelope or native fallback/colored geometry, restore private source bounds, refresh theme/state, release owned bitmaps and retain OEM pass-through. Evidence boundary: Host native Canvas with Free A9 6.0.3 resources; final vehicle appearance and native Cloud/HiCar material on NXP are not established.

### Requirement: Metal frame presence follows the retained background

With current native stock material available on the Classic primary screen, validated authored monochrome, figural adaptive, successful matte and original figural transparent raster/vector sources SHALL render as frameless steel symbols. Output alpha SHALL contain only the projected figure, including its antialiased edges and holes; no Cloud Space rim, background, circle or rectangular coverage SHALL be added. Only frameless authored metal coverage classified as black monochrome with discrete stable interior alpha plateaus SHALL reinterpret interior alpha tonality as luminance detail: inferred body alpha SHALL normalize to coverage, higher interior opacity SHALL produce darker detail within the light figure, and outer antialiasing and transparent holes SHALL remain continuous. This cause-based correction SHALL NOT select packages or resource names, restore global luminance inversion, or modify ordinary opaque, colored, uniformly translucent or smooth-shadow sources; colored-screen rendering SHALL remain unchanged. The measured principal envelope of all standalone OEM icons, 127 by 120 within the 150 by 150 native canvas, SHALL bound foreground normalization using the smaller width or height ratio capped at one. The envelope SHALL exclude faint halos using the measured alpha-128 principal bounds; retained-background frame geometry SHALL remain unchanged. Joint stock RGB samples grouped by luminance with equal per-icon regional contribution SHALL supply steel palette and light while preserving accepted figure coverage and internal brightness detail. A separate stock-color lookup row SHALL use joint per-icon RGB representatives from local luminance populations, retaining the cold body representative and transitioning smoothly to nearly white silver for bright details. This color row SHALL remain separate from the unchanged four brightness rows; no global chroma multiplier SHALL replace those stock representatives. The selected body-color adjustment SHALL increase cold chroma by 20 percent at or below luminance 160, fade that increase linearly to zero by luminance 230, and preserve the bright silver band without changing the brightness rows. Material tint SHALL retain the prepared luminance and coverage without multiplying blue chroma with brightness or combining independent channel quantiles. Bright authored detail SHALL reach the stock p98 luminance band, flat monochrome figures SHALL use the stock p65 baseline, and upper glint SHALL use the stock upper p99 band. A soft upper-only light and stronger upper alpha-edge rim SHALL leave the lower half without added glare; accepted figure coverage and holes SHALL remain intact. Constant black, white and gray glyphs SHALL remain visible. A background that cannot be separated confidently SHALL retain the current Cloud Space/HiCar framed renderer. Right-screen and Speedy Dash original colors, geometry and source selection SHALL remain unchanged. Cache identity SHALL distinguish this two-branch policy from previous always-frame derivatives and keep changed source identities separate.

#### Scenario: A validated alpha figure or matte is rendered

- **WHEN** an original figural alpha raster/vector, authored monochrome/adaptive figure or successful flat-field matte is rendered in Classic
- **THEN** only its antialiased figure alpha remains, holes and outside pixels stay transparent, native material supplies palette/light and no frame is added

#### Scenario: The opaque background is ambiguous

- **WHEN** the source retains an opaque ambiguous gradient or another unseparated background
- **THEN** the previous Cloud Space frame remains at native geometry

#### Scenario: Stock light or cached policy changes

- **WHEN** the stock material changes light direction, a changed source identity switches framed to frameless, or an old framed-policy disk entry exists
- **THEN** current light follows the native material without changing figure alpha and no old or other-source framed pixels leak into the frameless result

# Gate: ./gradlew verifyLauncherIconRendering

Gate contract: Maps: Requirement `Metal frame presence follows the retained background`; Scenarios `A validated alpha figure or matte is rendered`, `The opaque background is ambiguous`, `Stock light or cached policy changes`. Preconditions: All eight named `LauncherAppsFramelessIconTest` cases `originalFiguralAlphaKeepsEveryEdgeAndHoleWithoutNativeFrame`, `successfulFlatFieldMatteRemovesFrameAndPreservesAntialias`, `opaqueAmbiguousBackgroundRetainsTheCurrentCloudSpaceFrame`, `nativeRegionalGlareChangesDirectionWithoutChangingFigureAlpha`, `colorRenderingDoesNotAdoptFramelessMetalPolicy`, `diskCacheCannotReuseAnActualV2FramedPolicyKey`, `framedAndFramelessSourceIdentitiesDoNotAliasPreparedPixels`, `standaloneTransparentRasterAndVectorBecomeValidatedCoverage` execute production Drawable/RenderPlan, static resource selection and real atomic disk cache under API28 native Canvas. Observable result: Original/matted figure coverage and holes are preserved without a painted frame outside the separately classified authored alpha-tonality correction, opaque-gradient fallback retains the native border, regional native-light reversal changes RGB without alpha changes, original colored rendering stays byte-identical, changed source identities do not alias and the actual frozen-v2 cache key cannot return its framed pixels under the new policy. Evidence boundary: Host pixels and real project-local cache; installed FMPlay and final vehicle appearance need separate evidence. Plain transparent padding around an opaque ambiguous rectangle is not claimed as confidently removed background.

Host checks for the current palette are `LauncherAppsMetalPaletteTest.brighterFigureUsesStockSilverInsteadOfMultiplyingBlueChroma` and `LauncherAppsMetalPaletteTest.luminanceQuantilesKeepJointStockColorsInsteadOfMixingChannels`. They observe host RGB and alpha, not installed launcher appearance. Geometry is observed by the five named `LauncherAppsFramelessGeometryTest` cases `youtubeAspectUsesStandaloneWidthWithoutStretching`, `tallFigureUsesHeightLimitWithoutClipping`, `squareFigureUsesSmallerEnvelopeAxis`, `smallAuthoredRasterIsNotUpscaled` and `retainedBackgroundKeepsNativeFrameGeometry`. The selected cold-body adjustment and upper-only light have separate host evidence; the current alpha-tonality correction still requires fresh integrated and installed-candidate observation. Its classifier fixtures do not establish universal intent recognition for arbitrary translucent authored artwork.

### Requirement: Full-icon fallback clears authored coverage state

Every metal source load SHALL clear previous authored coverage and retained-background state before selection, then clear authored coverage and explicitly mark retained background immediately before invoking the original full-icon loader. A selection, resource or user-badge failure SHALL NOT label original full-icon pixels as validated authored coverage. Platform-mask transparency in that original full-icon fallback SHALL NOT bypass the retained-background framed branch. An eligible nonfatal optional metal source or render failure SHALL retry the validated normal source with explicit retained-background state; security failures, wrapped security failures and VM-fatal failures SHALL NOT trigger fallback. Revoked publication SHALL NOT load or publish fallback pixels, and an unavailable normal source SHALL NOT produce a false ready result. A prepared screen variant SHALL remain available while the other variant follows bounded retry. Failure diagnostics SHALL retain screen, stage, allowlisted reason and bounded launcher-owned failure site without printing arbitrary exception messages.

#### Scenario: User badging fails after authored selection

- **WHEN** a resource exception occurs during user badging after a valid authored selection, including after an earlier successful load
- **THEN** the original loader is used with authored coverage false and its unseparated background retains the native frame

#### Scenario: Full adaptive fallback has unrelated platform transparency

- **WHEN** foreground extraction is rejected and the original full icon carries a circular OEM/platform mask
- **THEN** that mask is not accepted as successful background removal and the explicit retained-background branch keeps the native frame

# Gate: ./gradlew verifyLauncherIconRendering

Gate contract: Maps: Requirement `Full-icon fallback clears authored coverage state`; Scenarios `User badging fails after authored selection`, `Full adaptive fallback has unrelated platform transparency`. Preconditions: Named `LauncherAppsIconSourceFallbackTest.badgeResourceExceptionClearsAuthoredStateBeforeOriginalLoader` drives the production source factory with actual monochrome resources and a PackageManager badging resource exception; `LauncherAppsIconSourceFallbackTest.failedAdaptiveExtractionCannotTreatPlatformMaskAsRemovedBackground` drives rejected gradient extraction with original artwork under a real Canvas circular mask. Observable result: Original bitmap identity and false authored state are returned on initial failure and success-to-failure reload; its opaque gradient keeps a frame through real RenderPlan, including when a native circular mask contributes unrelated transparency. The reset test fails on the prior missing-final-reset implementation. Evidence boundary: Host API28 production exception path; no stock su or device mutation.

The optional-failure host observations are `LauncherAppsOptionalMatteFallbackTest.optionalLoadFailureRetainsNormalFramedPixels`, `blankAndRecycledOptionalPixelsUseNormalSource`, `cancelledPublicationCannotLoadFallback`, `securityAndFatalFailuresNeverLoadFallback` and `absentNormalPixelsRemainUnavailable`. These controlled exception paths do not establish the original APKPure runtime failure site. The separate candidate 198 APKPure theme cycle passed; that observation does not accept the revised metal palette or close every partial-variant lifecycle and structured-diagnostic branch.

### Requirement: Confident flat backgrounds become metal foreground coverage

Classic primary-screen managed raster icons with the current native material metric SHALL use a separate alpha-coverage foreground only when their unscaled, bounded raw pixels prove an opaque uniform perimeter and a sufficiently contrasted two-color symbol with antialiased mixtures. Successful background removal SHALL omit the Cloud Space/HiCar frame; only retained-background fallback SHALL retain that frame, rim and top light at their current resource geometry. The measured standalone-icon envelope SHALL exclude low-alpha halos and bound foreground normalization; a smaller raw foreground SHALL remain smaller rather than being upscaled. Available raw density variants SHALL be selected independently of the existing colored-screen source, using the largest supported raster up to 1024 pixels per dimension. Unsupported, unavailable or ambiguous raster sources SHALL retain the previous rendering path. Secondary-screen and Speedy Dash application colors SHALL remain on that previous colored rendering path. The cache identity SHALL distinguish the new algorithm and current metal glyph resource pixels.

#### Scenario: A confident two-color background is removed

- **WHEN** a supported raw raster has a uniform field, a contrasted two-color symbol, antialiased edges and an enclosed field-colored hole
- **THEN** the field becomes transparent coverage, the hole remains transparent, partial edge coverage remains and the original source pixels are not changed

#### Scenario: Artwork or the glyph metric is unavailable or ambiguous

- **WHEN** author transparency is ambiguous rather than figural, a multicolor field is unsupported, or the native material metric is unavailable
- **THEN** the previous metal rendering path remains and colored screens do not change

#### Scenario: The available raw density resources differ

- **WHEN** the package supplies supported raw density variants or only a small raster
- **THEN** the largest supported raw variant is selected without density decoding upscale, a small foreground remains small and the native frame geometry does not grow

# Gate: ./gradlew verifyLauncherIconRendering

Gate contract: Maps: Requirement `Confident flat backgrounds become metal foreground coverage`; Scenarios `A confident two-color background is removed`, `Artwork or the glyph metric is unavailable or ambiguous`, `The available raw density resources differ`. Preconditions: Named `LauncherAppsIconMatteRenderingTest` cases `matteUsesGlyphExtentWithoutFrameAndKeepsHoleAndAntialias`, `coloredScreensDoNotRemoveBackgroundOrDependOnMusic`, `missingMetricOrAmbiguousArtworkRetainsPreviousMetalPath`, `changingMusicMetricChangesOnlyFramelessForeground`, `realNativeResourcesOmitFrameAndUseVisibleMusicCore`, `resolutionSelectionUsesLargestRawVariantWithoutDensityUpscaling` , `onlySmallRawRasterStaysSmallInsteadOfBeingUpscaled` , `glyphResourceChangesInvalidateOnlyMetalStyleIdentity` and `coloredWrapperDoesNotAdoptMetalMetricStateOrCallbacks` use production Drawable/Canvas and raw Android density fixtures. Observable result: Alpha holes and partial edges survive without source mutation, the symbol remains visible without the old luminance inversion, successful extraction leaves no native frame behind the symbol, colored output remains byte-identical across glyph changes, the 128-pixel raw variant wins over the 32-pixel variant and a four-pixel foreground is not enlarged. Evidence boundary: Host API28 native Canvas with retained Free A9 OEM artwork and real resource selection; full installed-package integration, compressed raw asset fallback and final vehicle appearance need separate evidence; authored extraction and frameless disk-policy checks have their own named gates.

### Requirement: Authored adaptive foreground is separated conservatively for metal

Classic primary-screen adaptive icons with the current native material metric SHALL preserve validated resource-backed authored coverage independently of decorative background artwork or absence. For the currently implemented non-gradient-removal paths, a validated resource-backed authored monochrome layer SHALL take precedence over the unseparated foreground; a rejected optional monochrome layer SHALL fall back to a separately validated foreground and retain its rejection reason in diagnostics. These layers SHALL be read through API28 XML/resources without an API33 getMonochrome call. The selected layer SHALL use the largest supported unscaled raw resource variant or a genuine static VectorDrawable rendered directly at a bounded resolution up to 1024 pixels per dimension. A confident opaque flat field inside that foreground SHALL pass the same conservative two-color matte before it becomes coverage. Existing authored holes, nonrectangular alpha coverage and internal brightness detail SHALL remain intact under the native metal normalization. When adaptive XML separately declares an opaque flat background, a supported static foreground with transparent margins of at least one eighth of its authored canvas on every side and substantial nonrectangular alpha beyond a one-sixteenth cropped border envelope SHALL be preserved in full as authored coverage. This explicit layer policy SHALL preserve the foreground body and internal fields or controls, including equally structured decorative foreground artwork, without a second Cloud Space frame. It SHALL NOT apply to standalone bitmap/vector sources, opaque foregrounds, thin antialias rims, unsupported backgrounds or foregrounds without the proven inset; monochrome priority SHALL remain unchanged. A foreground that remains a filled rectangle, including a rectangle with only an antialiased outer rim, SHALL retain the previous full-icon render when no confident matte is available; authored-layer membership alone SHALL NOT prove a silhouette. Unsupported or ambiguous foreground XML/layers and a layered or density-scaled user-badge result SHALL retain the original full-icon loader instead of creating a small intermediate raster for extraction. The separate metal coverage SHALL omit the native Cloud Space/HiCar frame and preserve the no-upscale bound; right-screen and Speedy Dash source selection SHALL remain unchanged. The metal cache algorithm identity SHALL distinguish the authored-monochrome preference policy from the previous foreground-only and legacy-render policies.

#### Scenario: Adaptive XML declares a uniform background and a supported raster foreground

- **WHEN** real adaptive XML references a uniform background and a foreground with authored holes or a confidently removable opaque flat field
- **THEN** the largest raw variant supplies preserved holes and antialiased alpha, the metal renderer preserves the source brightness structure, constant-color coverage stays visible and the original colored source remains unchanged

#### Scenario: Decorative background does not override validated authored coverage

- **WHEN** a decorative background is nonuniform or absent, or the foreground itself is an ambiguous opaque gradient without validated monochrome
- **THEN** validated author-separated alpha and monochrome remain available independently of the decorative background, while the ambiguous opaque foreground publishes no extracted coverage and retains the normal loader

#### Scenario: The foreground is vector or only a small raw raster exists

- **WHEN** a supported authored vector or a single small raster foreground is selected
- **THEN** vector paths are rendered directly at bounded high resolution while the small raster is never enlarged, and both preserve their authored holes without adding a native frame

#### Scenario: Declared monochrome is preferred without changing the colored icon

- **WHEN** API28 adaptive XML declares a valid monochrome and an opaque-gradient foreground, or the optional monochrome is rejected
- **THEN** the valid authored monochrome supplies preserved coverage without guessed gradient removal, a rejected monochrome falls back to validated foreground with a reason, black and white constant glyphs remain equally visible and the original colored source stays unchanged

# Gate: ./gradlew verifyLauncherIconRendering

Gate contract: Maps: Requirement `Authored adaptive foreground is separated conservatively for metal`; Scenarios `Adaptive XML declares a uniform background and a supported raster foreground`, `Decorative background does not override validated authored coverage`, `The foreground is vector or only a small raw raster exists`, `Declared monochrome is preferred without changing the colored icon`. Preconditions: All thirteen named `LauncherAppsAdaptiveForegroundTest` cases `realAdaptiveXmlSelectsLargestRawForegroundAndPreservesAuthoredHoles`, `authoredOpaqueFieldIsMattedBeforeItCanBecomeCoverage`, `decorativeGradientBackgroundCannotInvalidateAuthorSeparatedAlpha`, `missingDecorativeBackgroundCannotHideAuthoredMonochrome`, `realFmplayMonochromeKeepsEveryAuthoredAlphaAndHole`, `vectorForegroundRendersDirectlyAtBoundedHighResolution`, `preparedMetalConsumesAuthoredCoverageWithoutAddingNativeFrame`, `extractingAdaptiveMetalSourceDoesNotMutateOriginalColoredDrawable`, `onlySmallAuthoredRasterRemainsSmallWithoutNativeFrame`, `layeredOrDensityScaledSourceCannotSilentlyBecomeAuthoredRaw`, `declaredMonochromeWinsOverOpaqueGradientOnApi28AndKeepsColorSource`, `rejectedMonochromeFallsBackToValidatedForegroundWithReason`, `blackAndWhiteDeclaredMonochromeRemainVisibleWithIdenticalCoverage` run with actual Android adaptive XML, color, mipmap density and vector resources under API28 native Canvas, production resource selection, RenderPlan and Drawable. Observable result: The 128-pixel raw variant preserves author holes/partial alpha, an opaque inner flat field passes matte, an opaque foreground gradient remains ambiguous without guessed stripping, decorative nonuniform or missing backgrounds do not hide authored coverage, and the real FMPlay monochrome fixture preserves every authored alpha and hole with pixel-identical metal output, vector paths are rendered at more than 512 and at most 1024 pixels per dimension without raster upscale, a small raster stays inside its existing footprint and transparent symbol holes and colored source pixels remain unchanged. Evidence boundary: Host resource/Canvas fixtures; actual FMPlay APK metadata, opaque foreground gradient and valid authored monochrome pixels are researched separately. Its gradient is not removed; its monochrome is the expected preferred source. Actual installed-APK PackageManager extraction is not established by these fixture receipts. Compressed raw foregrounds, user-badge layers, refreshed on-device disk cache and vehicle appearance need separate evidence.

### Requirement: Managed icon styling follows the OEM screen identity

The managed bean registration SHALL retain the screen identity supplied by the OEM factory. Classic main screen `0` SHALL select steel rendering; Speedy Dash main screen `0` and secondary screen `1` SHALL select original application colors with the current native rounded silhouette. Each screen SHALL use its measured standalone-icon envelope for frameless figures, retained-background native frame or colored silhouette geometry while preserving its existing native View geometry. Reusing a holder across screens SHALL select the current registration style and discard the previous background. Unregistered OEM beans SHALL retain their original binder behavior.

#### Scenario: One holder is rebound between the two screen styles

- **WHEN** a managed application is bound with the Classic theme on main screen `0`, then secondary screen `1`, then main screen `0` using the same icon View
- **THEN** the main bindings use steel rendering and the secondary binding preserves the original colored pixels

# Gate: ./gradlew verifyLauncherIconRendering

Gate contract:
Maps: Requirement `Managed icon styling follows the OEM screen identity`; Scenario `One holder is rebound between the two screen styles`.
Preconditions: The production captured OEM bind receives registered beans for screen `0` and screen `1` and reuses the same View with a red source Drawable.
Observable result: The primary background is the steel wrapper, the secondary background matches the secondary native colored silhouette extent and remains red, and returning to the primary screen restores the steel wrapper.
Evidence boundary: Native Robolectric API28 binding and pixels; final vehicle appearance requires target review.

#### Scenario: Factory projection preserves independent screen registrations

- **WHEN** the OEM factory projects the same installed package into both owned screen buckets
- **THEN** each resulting bean registration retains its own OEM screen identity

# Gate: ./gradlew :test --tests 'ru.voboost.agents.launcher.apps.LauncherAppsBeanFactoryHookTest.eachProjectedBeanRetainsItsOemScreenIdentity'

Gate contract:
Maps: Requirement `Managed icon styling follows the OEM screen identity`; Scenario `Factory projection preserves independent screen registrations`.
Preconditions: A current snapshot owns the installed package in both screen buckets and factory projection creates one bean per screen.
Observable result: The two registrations retain screen identities `0` and `1` independently.
Evidence boundary: Host JVM production factory and registry; final OEM screen rendering remains target evidence.

# Unverified: Screen-specific styling on the final OEM displays

The updated Android bundle has not yet been installed in Voyemu or reviewed on both final displays. The host pixel and registration checks do not establish target appearance.

### Requirement: Launcher fatal failures remain process-fatal

Every launcher boundary that catches `Throwable`, including contract startup, OEM reflection, package scanning, click launch, readiness-detail construction, and cleanup, SHALL rethrow fatal VM failures before wrapping, logging, retrying, or suppressing them. An `InvocationTargetException` SHALL be classified by its unwrapped cause.

#### Scenario: Reflected OEM method throws a fatal cause

- **WHEN** an OEM method invoked through reflection throws a fatal VM error
- **THEN** the exact fatal cause propagates and is not converted into a recoverable launcher lifecycle failure

# Gate: ./gradlew :test --tests 'ru.voboost.agents.launcher.apps.LauncherAppsOriginalInvocationTest.reflectiveOemInvocationRethrowsFatalInvocationTargetCause'

Gate contract: Maps: Requirement `Launcher fatal failures remain process-fatal`; Scenario `Reflected OEM method throws a fatal cause`. Preconditions: The host fixture invokes the production reflection boundary with a method that throws `ThreadDeath`. Observable result: The exact fatal cause escapes the reflection wrapper. Evidence boundary: Host JVM fatal classification only; Android process behavior remains target-only evidence.

### Requirement: Launcher catalog decisions preserve identity and existing order

Given an immutable typed list of enabled launchable application descriptors, `launcher-apps` SHALL exclude the launcher package and packages present in the supplied stock-package set. A package SHALL identify at most one candidate; duplicate package descriptors SHALL reject the catalog snapshot instead of choosing one nondeterministically. The catalog SHALL retain each accepted package, resolved component, label, and update identity as one immutable descriptor and SHALL order candidates by label and then package name.

Given an existing ordered token sequence and the set of Voboost-owned tokens, reconciliation SHALL preserve every stock, user, unknown, duplicate, and already positioned owned token in its current order and multiplicity. It SHALL emit an updated order that appends only missing eligible package tokens in deterministic catalog order and SHALL NOT mark an existing package token as Voboost-owned. If an externally removed owned token remains eligible, reconciliation MAY emit its recreation at the deterministic append position without moving other tokens. Removal SHALL emit deletion only for the removed package's owned token and ownership record.

Given typed package invalidations, the reconciler SHALL coalesce pending work to the newest generation. A closed or superseded generation SHALL NOT emit an apply request. The item-binding policy SHALL emit the descriptor's label and icon values only for the current registered bean identity. The click-routing policy SHALL emit a launch request containing the current resolved component, exact package, and screen only for that identity. Unknown, built-in, replaced, or stale beans SHALL emit OEM pass-through; a current bean whose package disappeared SHALL emit stale-click consumption plus a reconciliation request and no launch request.

Readiness SHALL be claimed while the reconciliation generation is still atomically current, so a concurrent package or configuration request cannot let a stale generation consume one-shot readiness. Each lifecycle SHALL invoke exactly one readiness terminal callback: a failure after `ready` SHALL be published through the lifecycle-fenced runtime fault channel and SHALL NOT invoke readiness `failed`.
Claiming a post-ready terminal failure SHALL synchronously fence new reconciliation and every retained OEM callback before fault publication is queued. The runtime SHALL unregister its receiver, close its reconciliation queue, roll back owned state, and remove hooks before the controller can retain a `FAILED` status; failed cleanup SHALL retain retry authority while all callbacks remain pass-through.
Claiming an initial terminal failure SHALL use the same fence and synchronous quiesce transition before invoking readiness `failed`. It SHALL NOT publish a runtime terminal fault; failed quiesce SHALL retain exact cleanup retry authority while stale hooks and receiver callbacks remain pass-through.

For both base and NXP contracts, reconciliation across supported screens SHALL stage exact previous and next OEM order plus ownership state before committing. A later-screen preference or ownership failure, or a projection reload failure, SHALL compensate every committed screen in reverse order, restore the previous snapshot and reload it. Compensation failure SHALL remain a terminal runtime fault with retained cleanup authority and SHALL NOT publish reconciliation success or readiness.
The same compensation boundary SHALL begin before the first temporary passthrough/passive snapshot or baseline reload. Account resolution, screen discovery, ownership reads, preference reads, baseline capture, seeding, and every other pre-commit failure SHALL restore and reload the previous projection; if restoration cannot be proved, mutation SHALL be fenced immediately and cleanup SHALL remain pending.

On NXP, stock-token discovery SHALL exclude tokens already recorded as Voboost-owned before filtering the current catalog, so later package or configuration reconciliation preserves eligible owned applications instead of reclassifying them as stock.

#### Scenario: Catalog input excludes stock and duplicate package identities

- **WHEN** typed descriptors contain the launcher package, a package in the supplied stock set, or two descriptors for one package
- **THEN** launcher and stock packages are excluded, and a duplicate package rejects the complete catalog snapshot

#### Scenario: Current bean identity emits binding and launch values

- **WHEN** binding and click policies receive the current registered bean and its immutable package descriptor
- **THEN** they emit that descriptor's label and icon values plus a launch request for its exact resolved component, package, and screen

#### Scenario: Missing package tokens append without reordering input

- **WHEN** eligible packages are absent from an order containing stock, user, unknown, duplicate, or positioned owned tokens
- **THEN** the emitted order preserves input order and multiplicity while only missing packages append by label and package-name order

#### Scenario: Package invalidations coalesce to the newest reconciliation request

- **WHEN** typed install, update, and removal invalidations race before reconciliation completes
- **THEN** only the newest generation emits an apply request, removal affects only its owned package token, and unrelated token positions remain unchanged

#### Scenario: Concurrent request races readiness publication

- **WHEN** a package or configuration request races the current generation's readiness publication
- **THEN** either that generation publishes readiness before the request is accepted or it is rejected as stale, and no stale generation consumes one-shot readiness

#### Scenario: Failure follows successful readiness

- **WHEN** binding or a later reconciliation fails after this lifecycle already published `ready`
- **THEN** the failure is logged and published through runtime fault state without invoking readiness `failed`

#### Scenario: Later screen or reload fails during reconciliation

- **WHEN** base or NXP reconciliation commits an earlier screen and a later screen or projection reload fails
- **THEN** every committed preference and ownership value is restored in reverse order, the prior projection is reloaded, and no success or readiness is published

# Gate: ./gradlew :test --tests 'ru.voboost.agents.launcher.apps.LauncherAppsInstalledAppCatalogTest.duplicatePackagesAreRejectedInsteadOfNondeterministicallyOverwritten'

Gate contract: Maps: Requirement `Launcher catalog decisions preserve identity and existing order`; Scenario `Catalog input excludes stock and duplicate package identities`. Preconditions: The named host fixture constructs the exact typed launcher state for this branch. Observable result: The named test asserts the complete branch result stated by the mapped Scenario. Evidence boundary: Host JVM launcher policy and lifecycle behavior only; Android PackageManager, OEM rendering, broadcasts, and component launch remain target-only evidence.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.launcher.apps.LauncherAppsItemBinderTest.registeredCurrentBeanIsFullyBoundBeforeAnyOemFallback'

Gate contract: Maps: Requirement `Launcher catalog decisions preserve identity and existing order`; Scenario `Current bean identity emits binding and launch values`. Preconditions: The named host fixture constructs the exact typed launcher state for this branch. Observable result: The named test asserts the complete branch result stated by the mapped Scenario. Evidence boundary: Host JVM launcher policy and lifecycle behavior only; Android PackageManager, OEM rendering, broadcasts, and component launch remain target-only evidence.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.launcher.apps.LauncherAppsClickHandlerTest.registeredCurrentBeanUsesResolvedIntentAndExactScreen'

Gate contract: Maps: Requirement `Launcher catalog decisions preserve identity and existing order`; Scenario `Current bean identity emits binding and launch values`. Preconditions: The named host fixture constructs the exact typed launcher state for this branch. Observable result: The named test asserts the complete branch result stated by the mapped Scenario. Evidence boundary: Host JVM launcher policy and lifecycle behavior only; Android PackageManager, OEM rendering, broadcasts, and component launch remain target-only evidence.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.launcher.apps.LauncherAppsPreferenceSeederTest.externallyMissingOwnedVisibleTokenIsRecreatedWithoutMovingOthers'

Gate contract: Maps: Requirement `Launcher catalog decisions preserve identity and existing order`; Scenario `Missing package tokens append without reordering input`. Preconditions: The named host fixture constructs the exact typed launcher state for this branch. Observable result: The named test asserts the complete branch result stated by the mapped Scenario. Evidence boundary: Host JVM launcher policy and lifecycle behavior only; Android PackageManager, OEM rendering, broadcasts, and component launch remain target-only evidence.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.launcher.apps.LauncherAppsReconcilerTest.packageBurstCoalescesToNewestGeneration'

Gate contract: Maps: Requirement `Launcher catalog decisions preserve identity and existing order`; Scenario `Package invalidations coalesce to the newest reconciliation request`. Preconditions: The named host fixture constructs the exact typed launcher state for this branch. Observable result: The named test asserts the complete branch result stated by the mapped Scenario. Evidence boundary: Host JVM launcher policy and lifecycle behavior only; Android PackageManager, OEM rendering, broadcasts, and component launch remain target-only evidence.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.launcher.apps.LauncherAppsReconcilerTest.currentGenerationClaimFencesConcurrentRequestUntilPublicationCompletes'

Gate contract: Maps: Requirement `Launcher catalog decisions preserve identity and existing order`; Scenario `Concurrent request races readiness publication`. Preconditions: The named host fixture constructs the exact typed launcher state for this branch. Observable result: The named test asserts the complete branch result stated by the mapped Scenario. Evidence boundary: Host JVM launcher policy and lifecycle behavior only; Android PackageManager, OEM rendering, broadcasts, and component launch remain target-only evidence.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.launcher.apps.LauncherAppsBootstrapLifecycleTest.postReadyOperationalFailureNeverPublishesSecondReadinessTerminal'

Gate contract: Maps: Requirement `Launcher catalog decisions preserve identity and existing order`; Scenario `Failure follows successful readiness`. Preconditions: The named host fixture constructs the exact typed launcher state for this branch. Observable result: The named test asserts the complete branch result stated by the mapped Scenario. Evidence boundary: Host JVM launcher policy and lifecycle behavior only; Android PackageManager, OEM rendering, broadcasts, and component launch remain target-only evidence.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.launcher.apps.LauncherAppsReconcileTransactionTest.reloadFailureRestoresEveryCommittedScreenAndOldProjection'

Gate contract: Maps: Requirement `Launcher catalog decisions preserve identity and existing order`; Scenario `Later screen or reload fails during reconciliation`. Preconditions: The named host fixture constructs the exact typed launcher state for this branch. Observable result: The named test asserts the complete branch result stated by the mapped Scenario. Evidence boundary: Host JVM launcher policy and lifecycle behavior only; Android PackageManager, OEM rendering, broadcasts, and component launch remain target-only evidence.

### Requirement: Launcher ownership rollback is exact and retryable

`launcher-apps` SHALL remove only tokens recorded as Voboost-owned in the exact account and screen bucket. Constructing or validating the state store SHALL NOT publish a schema or create durable Voboost preference state; the schema and first ownership bucket SHALL be committed atomically on the first real ownership write. Account-resolution failure SHALL remain cleanup-pending rather than report completion. Missing or empty OEM order SHALL still remove the corresponding ownership metadata. Removing the last owned token SHALL remove every Voboost preference key and the empty Voboost preference file without deleting unrelated OEM preference data. A failed preference-file deletion SHALL remain cleanup-pending and retryable rather than report completion.

Stop SHALL unregister listeners and remove hooks before releasing their authority. A failed rollback, unregister, or unhook SHALL retain only the minimum authority required for retry and SHALL block replacement. After successful cleanup, the agent SHALL release its retained agent context, Android context, main-thread handler, config, contract capabilities, contract ID, readiness callback, snapshots, account scope, views, and registry state.

Host tests SHALL prove `LauncherAppsStateStore` rollback and owned-cleanup semantics without claiming Android integration.

#### Scenario: Launcher account cannot be resolved during stop

- **WHEN** rollback cannot resolve the exact account and preference identity
- **THEN** cleanup remains pending, stale hooks and listeners are not treated as live feature ownership, and replacement remains blocked until retry succeeds

#### Scenario: Owned launcher metadata has no stock order

- **WHEN** an owned bucket exists but the corresponding OEM order is absent or empty
- **THEN** the ownership bucket is removed and no stock or unrelated preference entry is deleted

#### Scenario: Launcher cleanup retry succeeds

- **WHEN** a previous rollback or unhook failed and a later retry confirms all owned cleanup
- **THEN** no Voboost launcher preference key or retained lifecycle reference remains and a later start is allowed

#### Scenario: Empty Voboost preference file cannot be deleted

- **WHEN** Android reports failure while deleting an otherwise empty `voboost_launcher_state` store
- **THEN** stop remains cleanup-pending and retries deletion before reporting complete

# Gate: ./gradlew :test --tests 'ru.voboost.agents.launcher.apps.LauncherAppsContractRevalidationTest.rollbackCannotTreatAccountResolutionFailureAsComplete'

Gate contract: Maps: Requirement `Launcher ownership rollback is exact and retryable`; Scenario `Launcher account cannot be resolved during stop`. Preconditions: The named host fixture constructs the exact typed launcher state for this branch. Observable result: The named test asserts the complete branch result stated by the mapped Scenario. Evidence boundary: Host JVM launcher policy and lifecycle behavior only; Android PackageManager, OEM rendering, broadcasts, and component launch remain target-only evidence.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.launcher.apps.LauncherAppsInitialOrderCaptureTest.absentOrderComesOnlyFromObservedPassthroughOemLoad'

Gate contract: Maps: Requirement `Launcher ownership rollback is exact and retryable`; Scenario `Owned launcher metadata has no stock order`. Preconditions: The named host fixture constructs the exact typed launcher state for this branch. Observable result: The named test asserts the complete branch result stated by the mapped Scenario. Evidence boundary: Host JVM launcher policy and lifecycle behavior only; Android PackageManager, OEM rendering, broadcasts, and component launch remain target-only evidence.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.launcher.apps.LauncherAppsContractRevalidationTest.stopRetainsFirstFailureAndKeepsBindingForCleanupRetry'

Gate contract: Maps: Requirement `Launcher ownership rollback is exact and retryable`; Scenario `Launcher cleanup retry succeeds`. Preconditions: The named host fixture constructs the exact typed launcher state for this branch. Observable result: The named test asserts the complete branch result stated by the mapped Scenario. Evidence boundary: Host JVM launcher policy and lifecycle behavior only; Android PackageManager, OEM rendering, broadcasts, and component launch remain target-only evidence.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.launcher.apps.LauncherAppsStateStoreTest.emptyBackingStoreDeletionFailureRemainsRetryable'

Gate contract: Maps: Requirement `Launcher ownership rollback is exact and retryable`; Scenario `Empty Voboost preference file cannot be deleted`. Preconditions: The named host fixture constructs the exact typed launcher state for this branch. Observable result: The named test asserts the complete branch result stated by the mapped Scenario. Evidence boundary: Host JVM launcher policy and lifecycle behavior only; Android PackageManager, OEM rendering, broadcasts, and component launch remain target-only evidence.

### Requirement: Launcher bootstrap remains owned until construction and cleanup finish

Asynchronous launcher bootstrap SHALL be lifecycle-owned from dispatch through construction and publication. Host Application resolution SHALL occur inside the accepted main-thread bootstrap before runtime construction. Stop SHALL NOT report completion while bootstrap can still create a runtime: a not-yet-running task is canceled before construction, while an in-flight task publishes its created runtime for cleanup and completes the stop handshake. Non-fatal startup cleanup failures SHALL be contained inside the main-thread Runnable, reported as one terminal readiness failure, and retain retry authority; fatal VM failures SHALL propagate as required by `Launcher fatal failures remain process-fatal`. Host tests SHALL prove this bootstrap handshake without claiming Android integration.

NXP readiness SHALL remain pending until at least one supported All Apps view has been captured and successfully projected and reloaded. If the initial catalog arrives before a view, the later `initApps`-triggered reconciliation SHALL publish readiness exactly once; repeated reconciliation SHALL NOT republish readiness.

#### Scenario: Launcher runtime construction fails before publication

- **WHEN** construction stops after opening the state-store boundary but before returning a runtime or writing real ownership
- **THEN** no Voboost schema, preference artifact or orphan cleanup authority is published

#### Scenario: Stop races launcher runtime construction

- **WHEN** stop is requested after bootstrap begins but before its runtime is published
- **THEN** stop waits without blocking the main thread, the created runtime is either fully cleaned or retained as cleanup-pending authority, and no Voboost preference artifact is left after successful cleanup

#### Scenario: Launcher startup and startup cleanup both fail

- **WHEN** runtime startup fails and its first cleanup attempt also fails
- **THEN** the Runnable reports one terminal readiness failure without throwing, retains the runtime for cleanup retry, and a successful retry removes its owned preferences and references

#### Scenario: Application attachment finishes before main-thread bootstrap

- **WHEN** injection requests launcher startup while the host Application is unavailable and Application attachment completes before the queued main-thread bootstrap runs
- **THEN** context resolution waits for that bootstrap, startup publishes readiness, and stop releases the constructed runtime

# Gate: ./gradlew verifyLauncherApplicationReadiness

Gate contract: Maps: Requirement `Launcher bootstrap remains owned until construction and cleanup finish`; Scenario `Application attachment finishes before main-thread bootstrap`. Preconditions: The Robolectric fixture withholds the Application during worker startup and exposes it before the queued main bootstrap. Observable result: No premature failure callback occurs, the real launcher bootstrap reports ready, and stop removes the retained runtime. Evidence boundary: Android host simulation only; actual firmware install readiness remains an emulator gate.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.launcher.apps.LauncherAppsBootstrapLifecycleTest.constructorCutBeforeRuntimePublicationLeavesNoPreferenceArtifact'

Gate contract: Maps: Requirement `Launcher bootstrap remains owned until construction and cleanup finish`; Scenario `Launcher runtime construction fails before publication`. Preconditions: The named host fixture constructs the exact typed launcher state for this branch. Observable result: The named test asserts the complete branch result stated by the mapped Scenario. Evidence boundary: Host JVM launcher policy and lifecycle behavior only; Android PackageManager, OEM rendering, broadcasts, and component launch remain target-only evidence.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.launcher.apps.LauncherAppsBootstrapLifecycleTest.stopDuringConstructionWaitsForCleanupAndLeavesNoPreferences'

Gate contract: Maps: Requirement `Launcher bootstrap remains owned until construction and cleanup finish`; Scenario `Stop races launcher runtime construction`. Preconditions: The named host fixture constructs the exact typed launcher state for this branch. Observable result: The named test asserts the complete branch result stated by the mapped Scenario. Evidence boundary: Host JVM launcher policy and lifecycle behavior only; Android PackageManager, OEM rendering, broadcasts, and component launch remain target-only evidence.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.launcher.apps.LauncherAppsBootstrapLifecycleTest.startupAndCleanupFailureAreContainedRetainedAndRetryable'

Gate contract: Maps: Requirement `Launcher bootstrap remains owned until construction and cleanup finish`; Scenario `Launcher startup and startup cleanup both fail`. Preconditions: The named host fixture constructs the exact typed launcher state for this branch. Observable result: The named test asserts the complete branch result stated by the mapped Scenario. Evidence boundary: Host JVM launcher policy and lifecycle behavior only; Android PackageManager, OEM rendering, broadcasts, and component launch remain target-only evidence.

### Requirement: Launcher discovery adds only user-installed applications

The Android catalog SHALL add only enabled launchable user-installed applications. Candidates SHALL also satisfy the public `Process.isApplicationUid(ApplicationInfo.uid)` sandbox classifier for their specific user. Non-application UIDs SHALL be excluded independently of installation flags. Candidates whose `ApplicationInfo.flags` contain `FLAG_SYSTEM` or `FLAG_UPDATED_SYSTEM_APP` SHALL be excluded, including a system application updated by the user. Packages already represented by OEM items SHALL be excluded from the added catalog.

#### Scenario: System launcher activities are not added

- **WHEN** Android exposes user-installed, system, and updated-system applications with launcher activities
- **THEN** the added catalog contains only user-installed applications, and packages already represented by OEM items are excluded from the added catalog

#### Scenario: Non-application identities are not launcher additions

- **WHEN** launchable packages have ordinary or multiuser application sandbox UIDs, platform UIDs, isolated UIDs or invalid UIDs with no system flags
- **THEN** the scanner admits only the genuine application sandbox identities and records uid/flags/classification in debug diagnostics

# Gate: ./gradlew verifyLauncherUserApps

Gate contract: Maps: Requirement `Launcher discovery adds only user-installed applications`; Scenarios `System launcher activities are not added` and `Non-application identities are not launcher additions`. Preconditions: The named `LauncherAppsAndroidAdaptersTest.packageScannerAddsOnlyUserInstalledAppsAcrossSystemFlagCombinations` Robolectric test installs launchable packages with neither flag, each system flag independently, both system flags, an unrelated application flag, and an observed OEM package on API28 and API30. The named `packageScannerUsesPlatformSandboxUidAdmissionIncludingMultipleUsers` test additionally exercises sandbox, multiuser, system, root, isolated and invalid UID inputs. Observable result: The production scanner emits exactly the two user-installed packages and excludes every system, updated-system, and observed OEM candidate. Evidence boundary: Android host simulation only; physical PackageManager and OEM item preservation remain target evidence.

### Requirement: Managed binding preserves OEM animation ownership

Managed rebinding SHALL replace owned label, icon and item tag without cancelling OEM property or legacy animations or overwriting their alpha, rotation, scale or translation. Recoverable binding diagnostics SHALL retain the original failure and distinguish metadata lookup from reset, label, icon, tag and visibility operations.

#### Scenario: An OEM animation is active during managed rebind

- **WHEN** a managed holder is rebound while its owner has an active animation and transforms
- **THEN** rebinding preserves that animation and its transforms and does not synchronously invoke its completion listener

# Gate: ./gradlew verifyLauncherBindingOwnership

Gate contract: Maps: Requirement `Managed binding preserves OEM animation ownership`; Scenario `An OEM animation is active during managed rebind`. Preconditions: A real API28 ViewPropertyAnimator has a live owner listener. Observable result: Production reset does not cancel or complete it; subsequent explicit owner cancellation proves the listener is live. Evidence boundary: Robolectric Android animator ownership; real RecyclerView temporary-detached holder recovery requires target evidence.

# Gate: ./gradlew verifyLauncherBindingOwnership

Gate contract: Maps: Requirement `Managed binding preserves OEM animation ownership`; Scenario `An OEM animation is active during managed rebind`. Preconditions: Item, icon and label retain nondefault transforms and legacy animations. Observable result: Production reset preserves all transforms and exact Animation identities. Evidence boundary: Host Android View state; target animation continuity remains unverified.

#### Scenario: Metadata or a binding operation fails

- **WHEN** metadata lookup or resetting a managed holder throws a recoverable failure
- **THEN** the failure listener receives the exact original Throwable and identifies metadata or reset respectively, without inventing a metadata exception for the View operation

# Gate: ./gradlew :test --tests 'ru.voboost.agents.launcher.apps.LauncherAppsItemBinderTest.reportsOriginalFailureAndExactBindingStage'

Gate contract: Maps: Requirement `Managed binding preserves OEM animation ownership`; Scenario `Metadata or a binding operation fails`. Preconditions: A registered current bean and controlled metadata/reset failures. Observable result: The exact Throwable and stage reach the production listener and managed cleanup hides the failed item. Evidence boundary: Host binder dispatch; installed INFO delivery remains target evidence.

### Requirement: Launcher Android integration requires target evidence

The complete `launcher-apps` production path through Android `PackageManager`, Android `Handler`, the real main looper, contract-selected OEM hooks and beans, visible OEM views, package-broadcast delivery, receiver registration, account-scoped `SharedPreferences`, actual component launch, reconciliation, readiness publication, and stop requires instrumentation or physical-device evidence. Host catalog, binding-policy, click-routing, lifecycle, and state-store tests SHALL NOT be reported as proof of those Android effects.

#### Scenario: Production launcher bootstrap is exercised on Android

- **WHEN** an instrumentation or physical-device gate starts and stops `launcher-apps` through the real main looper and a supported stock contract
- **THEN** the same production lifecycle installs and removes its hooks and receiver, reconciles account-scoped preferences, publishes readiness once, and leaves no Voboost preference artifact or retained lifecycle authority after successful stop

#### Scenario: Android loads current launchable package metadata

- **WHEN** the real `PackageManager` scans enabled applications on a supported target
- **THEN** each accepted descriptor receives its current launchable component, label, icon source, and update identity from Android

#### Scenario: OEM view binding becomes visible

- **WHEN** a supported OEM adapter binds a current Voboost bean on the real main looper
- **THEN** the recycled view visibly represents that package's current label and icon without changing built-in or stale OEM items

#### Scenario: Android delivers package lifecycle broadcasts

- **WHEN** a package is installed, updated, or removed on the target
- **THEN** the registered receiver delivers the event and the resulting main-thread reconciliation refreshes the affected visible projection

#### Scenario: Android launches the selected component

- **WHEN** the user selects a current Voboost item whose package remains installed
- **THEN** the OEM launch boundary starts the resolved component for that exact package and screen

### Requirement: Managed icon source follows the selected launch Activity

Managed icon loading SHALL resolve only the selected descriptor ComponentName. A nonzero ActivityInfo icon SHALL override the application icon; a zero Activity icon SHALL use the application icon, and both zero SHALL retain the platform application default. Missing selected Activity metadata SHALL remain source-unavailable without substituting another component or application artwork. Cache source identity SHALL include `activity-source-v1`, selected resource owner and resource ID alongside existing component and APK metadata, invalidating older application-only entries. Noncopyable dynamic reload and installed metadata SHALL use the same selected resource and badge path.

#### Scenario: Selected Activity provides its own icon

- **WHEN** the selected launch Activity overrides its application's icon
- **THEN** managed binding uses the selected Activity resource and user badge

#### Scenario: Selected Activity resource or owner changes

- **WHEN** resource ID or resource owner changes while other package metadata remains stable
- **THEN** cache source identity changes and zero-resource fallback follows the selected Activity and application metadata

#### Scenario: Selected Activity is unavailable or noncopyable

- **WHEN** exact Activity metadata is missing or its Drawable requires live reload
- **THEN** missing metadata remains unavailable and dynamic reload retains the selected resource and badge

# Gate: ./gradlew testLauncherAppsActivityIcons

Gate contract: Maps: Requirement `Managed icon source follows the selected launch Activity`; Scenarios `Selected Activity provides its own icon`, `Selected Activity resource or owner changes`, `Selected Activity is unavailable or noncopyable`. Preconditions: The closed owning task executes the launcher API28 native-graphics suite and requires all five exact `LauncherAppsActivityIconTest` receipts: `activityOnlyIconUsesAndroid9OverrideAndBadge`, `activityResourceChangeInvalidatesCacheAndZeroFallsBackToApplication`, `identicalResourceNumberWithChangedOwnerChangesIdentity`, `unavailableSelectedActivityNeverPublishesApplicationFallback`, and `noncopyableActivityIconReloadKeepsSelectedSourceAndBadge`. Observable result: Selected Activity pixels and user badge override application artwork; changed resource or owner produces a distinct cache key; zero resources retain application or real platform fallback; missing exact Activity remains unavailable; noncopyable bind reload preserves the selected source and badge. Evidence boundary: Host API28 production icon preparation and native Canvas with controlled PackageManager; fresh packaged OEM appearance remains separate runtime evidence.

# Unverified: Selected Activity icon packaged acceptance

### Requirement: Managed icon treatment follows the current native theme

On the left screen, managed icons SHALL use native color treatment when the observed OEM ThemeManager title is `simple` (Speedy Dash), and native metal treatment for the other supported titles. The right screen SHALL retain original source color. Geometry and clipping SHALL remain derived from current OEM resources. The captured theme title SHALL identify both the rendering policy and cache key; a title change during plan capture SHALL prevent publication of that stale plan. Returning to an unchanged theme MAY reuse its exact valid disk derivative.

#### Scenario: Classic to Speedy Dash and back

- **WHEN** production rendering plans capture `default`, `simple`, and `default` with the same installed PackageManager icon
- **THEN** the left icon changes from metal to original color and returns to exactly its prior pixels, the right icon remains colored, and distinct theme cache keys prevent cross-theme reuse

# Gate: ./gradlew verifyLauncherIconPrewarm

Gate contract: Maps: Requirement `Managed icon treatment follows the current native theme`, Scenario `Classic to Speedy Dash and back`. Preconditions: SDK 28 Native Canvas, production runtime resource-plan capture, installed PackageManager source and project-local icon cache. Observable result: left original color is selected for simple only, right color is retained, restored Classic pixels match exactly and cache keys differ across themes. Evidence boundary: host Android fixture; actual OEM theme switching and visible target output remain unverified.

#### Scenario: Prepared binding survives unavailable theme lookup

- **WHEN** immutable pixels have already been prepared and reconciled, and the native theme getter later becomes unavailable
- **THEN** binding uses those prepared pixels on both screens without invoking the theme getter again

# Gate: ./gradlew verifyLauncherIconPrewarm

Gate contract: Maps: Requirement `Managed icon treatment follows the current native theme`, Scenario `Prepared binding survives unavailable theme lookup`. Preconditions: `LauncherAppsIconPrewarmBindingTest.preparedBindingDoesNotReadUnavailableThemeProvider` captures production plans, prepares the installed package and makes the native theme getter throw. Observable result: actual bindings on both screens retain prepared drawables and the getter read count does not increase. Evidence boundary: SDK28 Native Canvas host fixture; target theme lifecycle remains separate.

# Unverified: OEM theme delivery and concurrent capture

Missing evidence: an actual Classic to Speedy Dash to Classic switch on both target surfaces, retained order and live view refresh, and a test changing the title during resource capture. These observations remain separate from the host pixel-policy test.

### Requirement: A minor color accent retains authored internal drawing in brighter metal

When a detached minor colored component appears in otherwise neutral artwork, the metal renderer SHALL preserve its authored internal luminance drawing and raise the resulting metal brightness. Accent selection alone SHALL NOT replace that drawing with spherical relief. This does not change colored-screen pixels.

#### Scenario: A colored and dark striped detail appears in a neutral wordmark

- **WHEN** a bounded minor colored component contains a dark authored stripe
- **THEN** both parts receive the brightness selection, the neutral wordmark does not, and the component is excluded from invented raised relief

# Gate: ./gradlew :test --tests 'ru.voboost.agents.launcher.apps.LauncherAppsMetalAccentsTest.stripedColoredDetailKeepsItsDrawingAndUsesBrighterMetal'

Gate contract: Maps: Requirement `A minor color accent retains authored internal drawing in brighter metal`, Scenario `A colored and dark striped detail appears in a neutral wordmark`. Preconditions: a synthetic authored striped component and neutral wordmark. Observable result: the bright mask covers the component, the relief mask excludes it and neutral strokes remain outside the bright mask. Evidence boundary: host selection; final vehicle appearance is not established.

### Requirement: Standalone tall and sparse enclosing figures use available extent

The metal renderer SHALL proportionally enlarge tall standalone figures and sparse enclosing contours within the available icon canvas, preserving the nominal material classification and source proportions. Every frameless metal figure SHALL retain at least the native Music clearance to the label area: 19 units in the native 150-unit icon viewport whose label area starts at 155. A figure that approaches the label SHALL first move upward within the native one-unit top margin and SHALL shrink proportionally only when that movement cannot retain the clearance. Figures already retaining the clearance, native retained frames and colored-screen geometry remain unchanged. A frameless metal figure whose visible width is at least twice its height SHALL use a centered expanded viewport with a visible width of 200 native units inside a 202-unit canvas, subject to the same label clearance. Other figures SHALL keep the native viewport width. The managed holder SHALL restore its native width before reuse, including native application binding.

#### Scenario: A tall figure uses the available height

- **WHEN** a standalone figure is taller than it is wide
- **THEN** the visible height reaches the available envelope while retaining native Music clearance without clipping or stretching

#### Scenario: A sparse enclosing contour uses the available square

- **WHEN** a thin enclosing square-proportioned figure leaves most of its bounds empty
- **THEN** the figure uses the larger envelope without stretching while retaining native Music clearance

# Gate: ./gradlew verifyLauncherIconRendering

Gate contract: Maps: Requirement `Standalone tall and sparse enclosing figures use available extent`, Scenario `A tall figure uses the available height`. Preconditions: named `LauncherAppsFramelessGeometryTest.tallFigureUsesHeightLimitWithoutClipping` on native Canvas with a tall authored figure. Observable result: visible height and proportional width match the available envelope bounded by native Music clearance. Evidence boundary: host pixels, not vehicle acceptance.

# Gate: ./gradlew verifyLauncherIconRendering

Gate contract: Maps: Requirement `Standalone tall and sparse enclosing figures use available extent`, Scenario `A sparse enclosing contour uses the available square`. Preconditions: named `LauncherAppsFramelessGeometryTest.sparseEnclosedFigureUsesAvailableSquareWithoutStretching` on native Canvas with a sparse diamond contour. Observable result: both visible dimensions occupy the clearance-bounded envelope proportionally. Evidence boundary: host pixels, not vehicle acceptance.

# Gate: ./gradlew verifyLauncherIconRendering

Gate contract: Maps: Requirement `Standalone tall and sparse enclosing figures use available extent`, Scenario `A tall figure uses the available height`. Preconditions: named `LauncherAppsFramelessGeometryTest.figureMovesBeforeItShrinksAndScalesWithViewport`, `LauncherAppsFramelessGeometryTest.tallFigureShrinksOnlyToAvailableSpaceAtEachDensity` and `LauncherAppsFramelessGeometryTest.lowWideFiguresKeepTheirPixelsAndPlacement` on native Canvas. Observable result: translation precedes shrink, native Music clearance scales with the viewport and already fitting low figures retain identical pixels. Evidence boundary: host geometry, not vehicle acceptance.

#### Scenario: A low wide figure uses the available horizontal gap

- **WHEN** a frameless metal figure has visible aspect ratio at least two
- **THEN** its prepared pixels use the expanded centered width, retain Music label clearance and restore the native holder width on reuse

# Gate: ./gradlew verifyLauncherIconRendering

Gate contract: Maps: Requirement `Standalone tall and sparse enclosing figures use available extent`, Scenario `A low wide figure uses the available horizontal gap`. Preconditions: named `LauncherAppsFramelessGeometryTest.preparedWideFigureUsesExpandedViewportOnlyForLowAspect` and `LauncherAppsFramelessGeometryTest.expandedPreparedViewRestoresNativeWidthOnReuse` on native Canvas. Observable result: a low figure uses 200 visible units, the other figure keeps the 150-unit viewport, and a reused expanded holder restores its native width and unchanged height. Evidence boundary: host geometry; final launcher spacing requires emulator acceptance.

### Requirement: Visibility retains native descriptors and hidden positions

The launcher SHALL retain complete native order in each exact account, preference and screen bucket. Visibility SHALL filter the returned projection after OEM reconstruction without replacing descriptors or folder children. Installed visibility SHALL apply across screens for one Android user and package. Original and folder visibility SHALL use native identity scoped by user, account and contract, while expected per-screen membership differences remain native. Visible reordering SHALL replace only visible slots; hidden and unavailable slots remain reserved. Unsupported native families SHALL reject visibility changes before mutation.

#### Scenario: Hidden items survive visible reordering

- **WHEN** an item is hidden, visible items are reordered and a fresh launcher runtime shows the hidden item again
- **THEN** it returns to its reserved slot and each screen retains its original folder membership

# Gate: ./gradlew verifyLauncherOrderPersistence

Gate contract: Maps: Requirement `Visibility retains native descriptors and hidden positions`; Scenario `Hidden items survive visible reordering`. Preconditions: Production Runtime, source-faithful native swap and real SharedPreferences in the host fixture. Observable result: Hidden slots survive visible drag and fresh runtime reconstruction while folder membership stays native on each screen. Evidence boundary: Robolectric host fixture, not emulator reboot acceptance.

### Requirement: Applications uses confirmed bounded inventory

The launcher SHALL publish bounded complete inventory through authenticated daemon-owned state transport. Settings SHALL read complete generation-bound pages off the UI thread and show independently alphabetized installed and original sections. Each folder SHALL remain one checkbox. Applications captions SHALL follow the car locale independently of the Voboost interface language. Each section SHALL expose a header checkbox whose single authenticated mutation changes all observed items in that section, including whole original folders, without changing their reserved order. A confirmed mutation whose configuration callback is still pending SHALL retain its pending presentation until convergence or its bounded deadline, rather than immediately reporting failure. Only the daemon SHALL persist visibility mutations. Delivery or persistence failures SHALL restore confirmed presentation and use the shared Toast channel.

#### Scenario: Inventory changes while reading its pages

- **WHEN** the inventory index changes between page reads
- **THEN** Settings rejects the mixed batch and exposes no false default rows

# Gate: ./gradlew :test --tests 'ru.voboost.agents.launcher.apps.LauncherApplicationsInventoryTest.indexChangedDuringReadDoesNotPublishMixedInventory'

# Gate: ./gradlew :test --tests 'ru.voboost.agents.launcher.apps.LauncherApplicationsPanelTest.independentlySortsSectionsAndKeepsFolderSingle'

Gate contract: Maps: Requirement `Applications uses confirmed bounded inventory`; Scenario `Inventory changes while reading its pages`. Preconditions: Production inventory reader and panel model with controlled bounded state pages. Observable result: Mixed inventory is rejected; installed and original sections sort independently and folders remain single rows. Evidence boundary: Host JVM; persistence and visible launcher behavior require emulator acceptance.

### Requirement: Application-local window overrides are reversible

For a validated Android 9 ActivityRecord contract, the window executor SHALL apply landscape, the configured application density and current native display-mode bounds to eligible user-installed launchable applications. A locale override SHALL require daemon-derived Russian enablement and the current Russian system locale. System applications and keyboards SHALL remain untouched. Geometry SHALL use actual native window frames rather than fixed dock dimensions. Stop SHALL unhook and restore only owned configuration through native recomputation. The executor SHALL never kill or restart system_server.

#### Scenario: The window executor stops

- **WHEN** the executor is disabled after applying an override
- **THEN** native configuration is restored and the same system_server remains alive

# Unverified: Window executor Android bridge

### Requirement: Applications exposes full section titles and independent disclosure

The Applications model SHALL place Launcher first, User applications second and Original applications third, retain complete localized section titles, and keep each section independently sorted. Disclosure events SHALL expand the application settings without changing its visibility checkbox; malformed events SHALL trigger neither action. Closing a publication SHALL retire both event listeners.

#### Scenario: A user expands an application

- **WHEN** an application row is expanded
- **THEN** its inherited scale and display mode are represented below the still-checked row

# Gate: ./gradlew :test --tests 'ru.voboost.agents.launcher.apps.LauncherApplicationsPanelTest.expandedApplicationShowsInheritedScaleAndDisplayModeWithoutChangingVisibility'

Gate contract: Maps expanded panel content and visibility separation. Preconditions: production panel model with one installed item. Observable result: five scale options, three display modes, selected defaults and unchanged checkbox. Evidence boundary: host panel model, not native rendering.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.launcher.apps.LauncherApplicationsPanelTest.independentlySortsSectionsAndKeepsFolderSingle'

Gate contract: Maps section ordering, full English titles and sorting. Evidence boundary: host panel model.

# Gate: ./gradlew :test --tests 'ru.voboost.ui.UiAbiTest.disclosureAndCheckboxHaveIndependentStrictEventsAndRetireTogether'

Gate contract: Maps independent event dispatch, invalid payload rejection and publication closure. Observable result: only the selected listener runs; invalid or retired events run neither. Evidence boundary: host UI ABI.

### Requirement: Application scale preferences use bounded canonical values

Canonical launcher options SHALL accept global density values 160, 210, 240 and 300, defaulting to 160. Per-application density SHALL accept inheritance value zero or those same values. Display modes SHALL be fit, left-inset or fullscreen. Per-item mutations SHALL require an exact current complete inventory identity and reject unknown targets before writing canonical configuration.

#### Scenario: Preferences are parsed or changed

- **WHEN** a valid scale preference is parsed or committed through the authenticated event route
- **THEN** its canonical value is retained and malformed scale, mode or target values are rejected

# Gate: ./gradlew :test --tests 'ru.voboost.agents.launcher.apps.LauncherAppsSettingsConfigTest.parsesGlobalDensityAndPerIdentityPreferences'

Gate contract: Maps Java parsing of global density, explicit density and inheritance. Evidence boundary: host parser, not native application resources.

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

## Requirement: Native icon preparation precedes managed binding

For the base launcher family with a complete positive symbolic icon layout, the agent SHALL capture current native frame, colored silhouette and theme pixels on the main thread and prepare ordinary static application icons for both screens on the existing catalog worker before publishing their managed projection. Binding and drawing a prepared ordinary icon SHALL not load the application icon or repeat its transformation. Missing native theme readiness SHALL not become a final persistent fallback. An unsupported layout retains the prior dynamic renderer without claiming prewarm support.

#### Scenario: Prepared pixels remain usable after the package icon provider changes

- **WHEN** both screen variants are prepared from the current native plan and the package icon provider subsequently changes before binding
- **THEN** both holders display the prepared nonempty pixels without reloading the provider during binding

# Gate: ./gradlew verifyLauncherIconPrewarm

Gate contract: Maps: Requirement `Native icon preparation precedes managed binding`, Scenario `Prepared pixels remain usable after the package icon provider changes`. Preconditions: SDK 28 Native Canvas fixture with the exact symbolic OEM layout and a current native style resource bundle. Observable result: both real holder hooks receive prepared images after the provider changes to a transparent Drawable. Evidence boundary: host Android rendering and hook fixture; actual target startup latency remains unverified.

```sh
./gradlew verifyLauncherIconPrewarm
```

#### Scenario: Native icon resources become ready after the initial scan

- **WHEN** at least one user icon needs rendering, native style data or selected theme Resources are initially unavailable, and their genuine OEM completion occurs later
- **THEN** readiness remains pending without erasing the prior projection, the captured load or skin completion requests serialized reconciliation, and the completed projection can become ready without an unrelated package broadcast or a fixed polling deadline

# Gate: ./gradlew verifyLauncherIconPrewarm

Gate contract: Maps: Requirement `Native icon preparation precedes managed binding`, Scenario `Native icon resources become ready after the initial scan`. Preconditions: Native Canvas API28 fixture drives the production agent and captured OEM data/skin completion after 30 seconds of virtual time. Observable result: no premature ready, the prior projection remains intact, genuine completion wakes reconciliation, duplicate requests stay coalesced, and stop fences the retained callback. Named tests: `LauncherAppsIconLateReadinessTest.actualAgentWaitsTruthfullyAndBecomesReadyAfterLateOemLoadWithoutBroadcastOrTimer`, `LauncherAppsIconPrewarmBindingTest.pendingNativePlanRetainsPriorProjectionAndLateLoadCompletionRequestsReconcileWithoutBroadcast`, `LauncherAppsIconPrewarmBindingTest.lateSkinCompletionWakesPendingResourcesAndStopFencesTheCapturedCallback`. Evidence boundary: host callback and main-loop fixture; target callback delivery remains unverified.

#### Scenario: No user application icon needs preparation

- **WHEN** the eligible installed user application catalog is empty
- **THEN** readiness does not wait for irrelevant icon resources or invent a native fallback; a later package event still prepares its first managed icons normally

# Gate: ./gradlew verifyLauncherIconPrewarm

Gate contract: Maps: Requirement `Native icon preparation precedes managed binding`, Scenario `No user application icon needs preparation`. Preconditions: empty eligible user catalog and no prepared native image plan. Observable result: the real runtime can reconcile ready without rendering any managed icon. Named test: `LauncherAppsIconPrewarmBindingTest.emptyUserCatalogIsReadyWithoutInventingNativeIconResources`. Evidence boundary: host empty-catalog lifecycle; first subsequent target package event remains runtime evidence.

## Requirement: Derived icon cache retains verified immutable pixels

The agent SHALL store only generated derivative pixels in the launcher application's private `cache/icons` directory, bounded to 32 MiB of memory, 64 MiB and 128 entries on disk. Cache identities SHALL distinguish package component, version, update, icon resource and source APK metadata, actual native pixels used by the renderer, output geometry and color mask, rendering style and algorithm, and installed code generation. Theme names, physical screen IDs and density labels alone SHALL NOT invalidate identical rendered pixels; equal colored variants on the right screen and Speedy Dash SHALL share their cache entry. Atomic disk entries SHALL verify payload digest, dimensions and decode before reuse. Corrupt entries SHALL rebuild. Shared pixels SHALL remain immutable and SHALL not be recycled while a holder can still use them. Only `.vbi1-<sha256>.bin` and their atomic sidecars belong to this cache; unrelated files remain untouched.

#### Scenario: A later cache instance reads exact prepared pixels

- **WHEN** a rendered icon has been atomically stored and a new cache instance starts
- **THEN** the cache reuses exact alpha and color pixels from disk without invoking the renderer

# Gate: ./gradlew verifyLauncherIconCache

Gate contract: Maps: Requirement `Derived icon cache retains verified immutable pixels`, Scenario `A later cache instance reads exact prepared pixels`. Preconditions: SDK 28 Native Canvas and a project-local private cache fixture. Observable result: render then memory and new-instance disk hits preserve identical immutable pixels. Evidence boundary: host file persistence; vehicle reboot persistence remains unverified.

```sh
./gradlew verifyLauncherIconCache
```

## Requirement: Dynamic application icons preserve live rendering

Genuinely stateful, animated, level-dependent or noncopyable application Drawables SHALL retain their live rendering behavior rather than becoming a final static disk entry. Copyable dynamic sources SHALL be loaded on the worker and cloned per holder. Noncopyable sources SHALL never be drawn on the worker. This exception SHALL not turn an ordinary cache miss into a dynamic fallback, and one unavailable package SHALL not suppress unrelated prepared icons or erase their persisted order.

#### Scenario: Stateful and level-dependent sources retain live pixels

- **WHEN** a current prepared catalog contains stateful and level-dependent application icons
- **THEN** their pressed-state and level changes update visible pixels, independent holders preserve independent state, and no final static disk entry is created

# Gate: ./gradlew verifyLauncherDynamicIcons

Gate contract: Maps: Requirement `Dynamic application icons preserve live rendering`, Scenario `Stateful and level-dependent sources retain live pixels`. Preconditions: SDK 28 Native Canvas, production catalog preparation and current native resource plans. Observable result: pressed and level changes affect pixels through the production renderer while a missing package does not suppress working icons. Evidence boundary: host Android fixture; OEM target interaction remains unverified.

```sh
./gradlew verifyLauncherDynamicIcons
```

# Unverified: Icon cache target lifecycle

Maps: Requirements `Native icon preparation precedes managed binding`, `Derived icon cache retains verified immutable pixels`, and `Dynamic application icons preserve live rendering` beyond their explicitly named host observations.

Unavailable observation: cold and warm target boot timings, package update and theme broadcast delivery, main-thread OEM layout inflation, and explicit installer cleanup of generated cache files.

Why unavailable: this implementation is staged in an isolated source snapshot; it has not been integrated into an accepted package or run in Voyemu.

Closure evidence: integrate after the active package's source freeze ends, run fresh host and OEM bytecode gates, then retain both-screen first-draw timestamps and PNG observations across cold boot, install/update/remove, corruption, theme changes and explicit uninstall.

# Unverified: Launcher Android integration

## Unverified

### Unverified: Live conditional launcher locale

Maps: Requirement `Application locale override requires trusted Russian enablement`; Scenario `Russian locale ownership ends`. Unavailable observation: The installed system_server reacts to daemon-delivered Russian ON/OFF and actual system locale changes while preserving external application overrides. Why unavailable: The focused lane executes production Java bytecode over functional API28/API30-shaped fixtures and Android LocaleList under Robolectric, plus daemon projection tests, rather than a live system_server. Closure evidence: A source-bound kit on target Android, with RU/EN/ZH and Russian enable/disable/re-enable, existing and cold activities, and readback of requested and effective locale; vehicle acceptance remains separate.

### Unverified: Launcher Android integration

Maps: Requirement `Launcher Android integration requires target evidence` and every Scenario under that requirement.

Unavailable observation: The repository has no instrumentation or physical-device gate that exercises real `PackageManager` metadata and icons, OEM bean/view rendering, package-broadcast delivery, component launch, or the complete lifecycle through a real Android main looper and supported OEM launcher contract.

Why unavailable: The host test environment cannot observe the named physical or cross-repository boundary.

Closure evidence: Run the mapped behavior on the stated target device, vehicle, packaged artifact, or cross-repository workflow and retain correlated logs and observations.

## Requirement: Cache diagnostics correlate prepared pixels with their first draw

For each successfully prepared static application pair, bounded info-level `icon.ready` diagnostics SHALL identify package, boot identity, current process PID and start ticks, installed code generation, catalog generation, screen, exact derivative cache key, source identity, style identity, cache outcome and preparation duration. The first CPU draw of each bound prepared Drawable SHALL emit a debug-level `icon.draw` receipt retaining those identities and cache outcome. Cancelled or incomplete pairs SHALL NOT emit ready receipts. These records observe preparation and Canvas dispatch, not compositor presentation; runtime acceptance additionally requires the existing authoritative log envelope and an independently observed target process lifetime.

The complete prepared pair SHALL retain an immutable preparation receipt before becoming available to binding. The receipt SHALL preserve original process lifetime, code/catalog generation, screen, exact cache/source/style identities, cache source and preparation completion in Android elapsedRealtime milliseconds. First CPU draw SHALL emit bounded nonblocking icon.prepared-draw diagnostics with this original receipt and draw start in the same monotonic clock. Missing early icon.ready transport SHALL NOT erase this retained preparation evidence. Admission SHALL require the current independently observed process lifetime, authenticated endpoint envelope and preparation completion no later than first draw. Missing both forms remains unavailable; later processes or later disk draws SHALL NOT replace an earlier draw witness. Generic diagnostic limits and nonblocking native transport remain unchanged.

#### Scenario: A prepared icon is first drawn after disk reuse

- **WHEN** a new cache owner reads both previously stored derivatives and binds their prepared Drawables
- **THEN** each first-draw receipt retains the exact derivative key and disk outcome without loading source pixels

#### Scenario: Package source or style identity changes

- **WHEN** the package source identity or native style identity changes
- **THEN** the derivative key changes and preparation reports rendering rather than reuse of the old derivative

# Gate: ./gradlew verifyLauncherIconPrewarm

Gate contract: Maps: Requirement `Cache diagnostics correlate prepared pixels with their first draw`; Scenarios `A prepared icon is first drawn after disk reuse`, `Package source or style identity changes`. Preconditions: API28 Native Canvas and project-local cache with production render plans and captured logging seam. Observable result: Named `LauncherAppsIconRenderPlanTest.bothVariantsMatchExistingProductionRendererAndPersistAcrossInstances` verifies both actual new-owner disk results and the first draw retains exact source/style/key/outcome; `LauncherAppsIconRenderPlanTest.sourceAndStyleInvalidationProduceNewReceiptAndPixels` verifies distinct keys and render outcomes after independent source/style changes. Evidence boundary: host file cache and CPU Canvas observation; guest lifecycle, log envelope identity and compositor presentation remain separate evidence.

# Unverified: Cache receipt target lifecycle

Maps: Requirement `Cache diagnostics correlate prepared pixels with their first draw` beyond the named host observations. Unavailable observation: new guest launcher PID/starttime, authoritative per-record target identity, both surfaces' visible initial presentation and unchanged derivative disk reuse after real launcher restart. No runtime success is inferred from the host receipts.

### Unverified: Selected Activity icon packaged acceptance

Maps: Requirement `Managed icon source follows the selected launch Activity`; Scenarios `Selected Activity provides its own icon`, `Selected Activity resource or owner changes`, `Selected Activity is unavailable or noncopyable`, beyond their named host observations. Unavailable observation: Fresh packaged OEM icon acceptance, including actual launch component metadata and final rendering. Why unavailable: Host Android9 Canvas and controlled PackageManager fixtures do not establish actual OEM package resources or physical appearance. Closure evidence: Run the immutable final kit against the approved OEM profile, retaining selected component/resource identity and fresh screenshots on both screens; SpeedCN and physical vehicle appearance remain separate until observed.

### Unverified: Window executor Android bridge

Maps: Requirement `Application-local window overrides are reversible`; Scenario `The window executor stops`. Unavailable observation: Emulator launch, configuration readback and disable/readback in one system_server lifetime. Why unavailable: The current source was host-compiled but has not yet been installed in the root-owned emulator session. Closure evidence: Actual activity configuration before and after disable with unchanged system_server identity. Pure policy tests alone do not prove this bridge.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.launcher.apps.LauncherApplicationsPanelTest.applicationsLanguageFollowsCarLocale'

Gate contract: Maps: Requirement `Applications uses confirmed bounded inventory`. Observable result: English, Chinese and Russian follow the car locale; unsupported locales use English. Evidence boundary: host JVM; injected locale updates require runtime acceptance.

# Gate: ./gradlew :test --tests 'ru.voboost.agents.launcher.apps.LauncherApplicationsPanelTest.confirmedMutationWaitsForItsAsynchronousConfigCallback'

Gate contract: Maps: Requirement `Applications uses confirmed bounded inventory`. Observable result: an accepted ACK waits for its delayed configuration callback and fails only after the deadline. Evidence boundary: host state transition; real mutation timing requires runtime acceptance.

# Gate: ./gradlew :test --tests 'ru.voboost.ui.UiAbiTest.sectionHeaderCheckboxUsesTheSameEventLifecycleAsRows'

Gate contract: Maps: Requirement `Applications uses confirmed bounded inventory`. Observable result: one header event reaches its callback and no events survive publication closure. Evidence boundary: host UI ABI; native header rendering requires runtime acceptance.

# Unverified: Native disclosure and package actions

The current adapter inflates the OEM layout_item_view with its existing switcher and arrow. Source IDs were inspected in A9 and A11 retained layouts. Runtime rendering, theme updates and arrow placement have not yet been exercised. Stop requests use Settings framework authority; installed-user-app uninstall opens the native Android confirmation. Those actions have not yet been exercised. Original package actions are not exposed because original inventory identities do not yet bind a safe package target.

# Unverified: Cross-repository canonical mutation transport

Gate contract: Run from the sibling voboost-inject repository. Maps actual canonical writer routes for density and per-app preferences, including rejection of unsupported density and unknown inventory identity without file changes. Evidence boundary: host daemon fixture, not Android IPC.

# Unverified: Configured application density and display modes in the guest

The window executor now reads the current launcher options, resolves per-application inheritance and replays existing ActivityRecords on configuration updates. Current runtime checks have not yet observed those changes on A9 or A11. System applications remain outside the current executor eligibility contract; original-item per-application settings still need a verified package binding before their runtime effect can be accepted.

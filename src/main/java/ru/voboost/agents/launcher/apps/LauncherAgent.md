# Launcher agent

Agent: launcher
Status: stable
Target processes: com.qinggan.app.launcher | com.qinggan.app.setting | system_server | com.qinggan.systemservice

## Compatibility

chip = 8155 | nxp
vehicle = free | dreamer
android = 9 | 11
powertrain = ev | hybrid
market = china

One logical `launcher` agent owns the launcher application projection, the Applications contribution in Settings, and the application window policy. All target rows share the same canonical DEX and entry class.

The launcher executor preserves native descriptors and full order, including hidden slots. Settings receives a bounded generation-owned inventory through daemon state requests; checkbox mutations are committed only by the daemon. Inventory reads and mutation acknowledgement polling run off the UI thread.

Applications is published only after a complete current-generation inventory has been read. Missing inventory withdraws the contribution; background discovery can republish it after recovery. A target without an inventory producer never exposes an unusable tab. Completed preference failures retain their presentation but do not consume the sixteen live-request slots; explicit retry replaces only that application request.

Window policy applies baseline landscape to eligible user-installed non-IME apps; configured original apps may opt in to supported density/display-area settings. Density follows global or per-app settings. A locale override requires both the daemon-derived enabled state of `i18n-ru` and a Russian primary system locale. Then the current system `LocaleList`, including regional variants and fallback order, is applied. Otherwise application locales remain unchanged; ending the condition restores only an override still owned by this executor. Native process capability must be proven before admission. Unsupported targets report failure rather than claiming application.

The window executor admits Android API 28 and 30, then probes the corresponding ActivityRecord constructor, configuration, window services and visible work-area contract. Missing or ambiguous capabilities fail admission. This source support does not establish complete Android 9/11 device or vehicle acceptance.

The window executor reads `getGlobalConfiguration()` from the owning ActivityManagerService on API 28 or ActivityTaskManagerService on API 30 under the existing Android configuration lock. It refreshes each activity override on configuration updates, after `setProcess(...)` attaches a cold launch, and before `ensureActivityConfiguration(int, boolean, boolean)` delivers a configuration or relaunches an activity. The complete locale override is verified by reading back the requested activity configuration. Missing or empty system locale disables locale overriding without substituting a language. The derived Russian flag is not a user option; changing Russian enablement changes the system_server desired configuration and triggers reconciliation. This does not change the global locale, the launcher's own language, or the application admission rules.

## Launcher application executor

### Purpose

The stock launcher does not show separately installed applications in its application grid. The agent adds applications that Android exposes to launchers and preserves the icon arrangement chosen by the user.

### Functionality

The agent adds one icon for each enabled user-installed application that Android allows launchers to open. System applications and updates to system applications are excluded from this added catalog; existing stock items remain unchanged. It does not duplicate the launcher itself or applications already represented by stock items. Each item uses the application's current label and complete icon, fitted proportionally to the current native frame or colored silhouette. Stock icons and layout remain unchanged, and selecting an item launches that exact package.

New applications are appended to the grid in label order. After a package is installed, updated, or removed, the agent refreshes the grid without rearranging existing items.

### Implementation details

`AgentContractSelector` causally selects exactly one contract: eleven Chinese launcher profiles use `com.qinggan.launcher.base.*`, while the NXP profile uses `com.qinggan.app.launcher.*`. Both families share the application catalog, account-scoped ownership, ordering, click launch, reconciliation, transactional rollback, and diagnostics. The selected contract's named bindings are the only source of OEM classes and reflective handles; there is no second capability detector. Public API methods use exact names, return types, ordered argument types and modifiers confirmed in the original DEX files. Hidden adapter, holder and screen-state fields ignore their source names and instead require one unique declared descriptor/modifier match; zero or multiple candidates fail closed. Resource lookup, if introduced, must use package, type, and name, never a compiled numeric ID. NXP captures its baseline only after stock `AllAppBarView.initApps(int)`, keeps weak view references, and calls `reLoad(int)` after reconcile or uninstall. Rollback removes only tokens recorded as Voboost-owned.

Before changing the launcher, the agent verifies the complete stock class and method contract for grid loading, item creation and binding, click handling, account selection, and order persistence. If the contract is unsupported, the agent terminates startup without changing the grid.

Runtime construction is owned by an explicit bootstrap lifecycle. Stop cancels construction that has not begun and waits off the main thread for construction already in progress; it never reports completion until a created runtime is either cleaned or retained as cleanup-pending authority. A startup failure, including one whose cleanup also fails, is contained inside the main-thread task, resolves readiness once, and does not escape into the stock launcher callback.

A terminal failure after readiness atomically fences new reconciliation and every retained OEM callback before its fault is queued. It then unregisters, rolls back, and unhooks synchronously; failed cleanup retains retry authority while callbacks remain pass-through. Reconciliation's compensation boundary begins before temporary snapshot publication and baseline reload, so every staging, commit, or reload failure restores and reloads the prior projection or enters cleanup-pending fail-closed state.

Repeated login or reload of the same account and preferences handle preserves the native dragged order. When the captured scope changes, the agent restores only its previous scope's owned additions before reconciling the new account. A fresh runtime reads the retained native preferences; this host contract does not itself prove a target reboot.

Icon order remains in the launcher's stock storage. For each account and screen, the agent separately records only the items it added, so removing an application or stopping the agent does not affect stock or unknown items.

Rollback cannot complete without resolving the exact account scope. A failure remains cleanup-pending and is retried. Missing or empty stock order still removes the corresponding Voboost ownership metadata; removing the last owned token clears the Voboost preference keys and deletes the empty preference file. Android reporting that deletion failed keeps cleanup pending for retry. Failed rollback or unhook retains only the authority needed for cleanup retry and blocks replacement.

Successful stop releases the agent context, Android context, main-thread handler, config, capabilities, contract ID, and readiness callback.

Discovery also requires `Process.isApplicationUid(ApplicationInfo.uid)`. Non-application UIDs are excluded even when a migrated APK has no system flags; ordinary and multiuser application sandbox UIDs remain eligible. Debug candidate records include UID, flags and the classification result. This does not identify OEM provenance when an emulator gives a migrated OEM APK an ordinary application UID and non-system flags; that runtime case requires its observed diagnostics.

On the primary screen in Classic, managed icons with retained backgrounds reuse the native Cloud Space/HiCar frame at its original size and position, including its rim and top reflection. Application luminance supplies the symbol; brightness inversion is not applied. Frameless symbols use a fixed 64-color palette generated once from 17 OEM icons, including Gallery, with equal contribution per icon. Current native resources supply the lighting geometry. In Speedy Dash and on the secondary screen, application colors use the current native Cloud Space silhouette, its visible extent, rounding and antialiased edges. The symbolic resources are folder_hotseat, ic_app_cloudapp_main and ic_app_cloudapp; the outer frame and colored variants do not depend on Music. Source proportions, native Views and padding remain unchanged. Missing style capabilities preserve the original application Drawable. Temporarily unavailable theme resources defer preparation for a later retry. Free 8155 native material is not claimed for NXP without the same verified capabilities.

Ordinary static icons on a supported base-layout launcher are prepared for both screens by the serialized catalog worker before their managed projection. The private `cache/icons` directory retains verified generated PNG derivatives across process and vehicle restarts; bounded memory and disk caches are independent of native icon order. Stateful, animated, level-dependent and noncopyable icons retain the existing live renderer without a final static disk entry. Current theme resources are captured on the main thread, and unknown layout geometry keeps the previous rendering path. Target boot timing and installer cache cleanup still require runtime acceptance.

For the Classic primary screen only, confidently two-color opaque raw raster icons can replace their uniform field with antialiased foreground coverage without adding the native frame. A native visible-core metric bounds the foreground. A larger supported raw density is preferred; if the extracted figure is too small, extraction is retried at a larger working resolution bounded to 1024 pixels. Supported raw density variants are selected separately from the unchanged right/Speedy Dash source. Ambiguous transparency or art, unavailable raw assets or a missing metric retain the prior rendering path.

For static adaptive extraction, static adaptive icons in Classic with a uniform resource background permit conservative extraction of the declared authored monochrome, preferred over foreground from the largest supported raw raster or directly rendered vector. Authored holes and antialias are preserved, but an opaque rectangular foreground still needs a proven flat-field matte; a proven smooth planar gradient may also be removed; ambiguous gradients keep the full-icon rendering. The current FMPlay APK supplies a separate monochrome, so no gradient removal is guessed. Small extracted figures use the same bounded larger-working-resolution retry. Right-screen and Speedy Dash source selection stays unchanged. Authored foregrounds with a separately declared opaque flat background, transparent inset of at least one eighth of the source canvas on all sides, and substantial nonrectangular coverage beyond a one-sixteenth cropped border envelope are retained in full, including decorative bodies and internal controls, without an additional Cloud Space frame. This explicit-layer rule does not apply to standalone sources or thin alpha rims; monochrome keeps priority.

In Classic, validated authored monochrome/figural adaptive, successful flat-field matte and original figural transparent sources have no frame: only their own antialiased alpha and holes remain. Native geometry bounds the visible figure; the fixed multi-icon palette supplies its gamut, while upper regional lighting supplies the reflection. Small figures use the bounded extraction retry. Cloud Space/HiCar frame and top light remain only when the source background cannot be separated. Right-screen and Speedy Dash stay original colored adaptive icons. The cache algorithm identity distinguishes this frameless policy from previous framed derivatives. A resource/badging fallback always clears authored state before loading the original full icon.

Frameless material uses upper directional illumination and one shared lower shadow, rather than copying lower object facets as another diagonal light. Pixel-area reduction preserves premultiplied edge coverage; the colored mask retains native partial corner alpha beside the body while excluding remote shadows.

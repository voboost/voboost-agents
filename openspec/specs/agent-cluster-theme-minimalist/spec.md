# Compact Minimalist cluster theme

## Purpose

Define the opt-in `cluster-theme-minimalist` Cluster setting for the raised Minimalist theme on compatible Voyah Free clusters: how the QNX-only module is admitted only to display ID 1 of its own Point process, how the Voboost implant hands over the theme root the stock Point has just built, how the stock compact right block of the lowered layout replaces the stock right drawing before the first frame of that root, and how the stock view returns.

## Requirements

### Requirement: The module edits only the raised Minimalist of its own Point process

The module SHALL read the stock display-theme record of its own Point process through the same `Appthemmgr::getTheme` call Point uses and SHALL accept only display ID 1, the raised Minimalist. The lowered Minimalist (display ID 4) and every other display SHALL be refused before any pin is taken or anything visible changes. The module SHALL NOT write the panel position or the theme and SHALL NOT introduce a separate theme or display-ID slot.

#### Scenario: The raised Minimalist root is handed over

- **WHEN** the implant hands over a detached root while the record reads display ID 1
- **THEN** the module validates the raised Minimalist structure and pins the root and its stock nodes until release

#### Scenario: The display is lowered or another theme is active

- **WHEN** the record reads any display other than 1
- **THEN** the module refuses the root before taking any pin and the stock tree is returned untouched

#### Scenario: The stock theme read raises

- **WHEN** the OEM `Appthemmgr::getTheme` call throws
- **THEN** the module refuses the root without pinning anything and the OEM scene stays unchanged

# Unverified: Raised Minimalist edit in the live QNX Point process

Supporting host evidence: `./gradlew :testClusterThemeMinimalistNative` runs the `minimalist` scene fixture with a modeled `Appthemmgr::getTheme`; `adopts_the_oem_root_before_its_first_frame`, `refuses_a_lowered_or_other_display_root_before_taking_any_pin`, `a_theme_read_that_raises_refuses_the_oem_root_without_pinning`, `revokes_the_compact_block_when_the_display_is_lowered_with_the_same_root` and `a_raising_oem_theme_read_withdraws_without_changing_anything` cover these branches. This host binary is not a registered single-test Gate command of this repository.

### Requirement: The stock root reaches the module synchronously before its first frame

The Voboost implant SHALL interpose `kzuPrefabTemplateInstantiate` of `libkzcoreui.so`, the entry through which the stock Point instantiates a theme root inside `appPrepare`. After the OEM original returns a non-empty root, and only while this module is enabled in the accepted plan and the stock display is 1, the implant SHALL hand the borrowed `Node` and control-block pair of that still detached root to the module export `vbc_native_agent_scene_root_v1` synchronously on the Kanzi UI thread, inside the owning UI frame scope. Point attaches the root only after the call returns, so the edit SHALL be inside the tree before the first frame of that root and nothing SHALL be corrected afterwards. A nested instantiation made by module code SHALL NOT re-enter the delivery. An empty result, a module without the export, another display and a disabled module SHALL return the stock result untouched.

#### Scenario: The enabled module receives a display 1 root

- **WHEN** the OEM original returns a root while the module is enabled in the accepted plan and the record reads display ID 1
- **THEN** the implant hands that root to the module exactly once, synchronously, before Point attaches it

#### Scenario: The stock result passes through

- **WHEN** the original returns an empty root, the module is disabled, the display is not 1 or a delivery is already in progress
- **THEN** the module is not entered and the stock result is returned unchanged

# Unverified: Raised Minimalist edit in the live QNX Point process

Supporting host evidence: in `voboost-inject`, `make test-cluster-ui-frame` compiles the real `cluster/service/ui_dispatch.cpp` interposer with a modeled original, dispatcher and display record, and the cluster controller tests `scene_root_reaches_the_module_only_while_enabled`, `an_enabled_module_without_the_export_publishes_nothing` and `idle_compact_scene_schedules_no_ui_task` prove the ON, OFF, Stop, missing-export and idle branches. These belong to the implant repository and are not Gate commands of this repository; the real dynamic symbol interposition inside the OEM `appPrepare` is not exercised.

### Requirement: Only the stock compact right block is prepared

The loader SHALL prepare only the right block in the active Point resource manager: the two original sibling nodes `power` and `powerMode` of an owned in-memory copy of the read-only lowered Point KZB, whose directory and typed speed, power and drive-mode resources are validated before the namespaces are rewritten. The speed branch SHALL never be acquired. The compact branches SHALL keep their OEM layout, text and bindings. The resource manager borrows the private KZB bytes, so an accepted buffer SHALL be retained until the owning process exits. The stock speed ring drawn by Gauge, the stock speed readings, the speed-limit indicator, driver assistance, navigation and warning layers SHALL NOT be replaced.

#### Scenario: The lowered KZB is admitted

- **WHEN** the stock lowered KZB and the OEM resource manager of the active Point are available
- **THEN** two detached nodes are prepared and registered once and no speed branch is ever acquired

#### Scenario: The asset or the stock namespace is refused

- **WHEN** the KZB asset is rejected or the OEM stock namespace is unavailable
- **THEN** nothing is mounted or instantiated and the OEM scene stays unchanged

# Unverified: Raised Minimalist edit in the live QNX Point process

Supporting host evidence: `./gradlew :testClusterThemeMinimalistNative` runs `never_acquires_or_instantiates_a_speed_branch`, `prepares_detached_nodes_and_reuses_the_owned_registration`, `never_touches_unavailable_ui_stock_namespace_or_a_rejected_asset`, `registration_error_after_insertion_removes_before_destroying` and `uncertain_rollback_pins_the_bytes_and_disables_retries` against the real loader with a modeled resource manager, plus the private KZB parser cases. The OEM KZB bytes and the real Kanzi resource manager are not exercised on the host.

### Requirement: Compact branches are installed before stock drawing is suppressed

The layout transaction SHALL attach the compact power and drive-mode branches under `#point`, prove the readback, and only then hide the stock `power` node and its animation area `power_area`. The readback SHALL prove that `#point` holds only the stock `all` node and the two right branches with a live `#point` binding and that every leased stock node is still hidden by the module's own write. Hiding SHALL lease the OEM local `Visible` value: the module records it, writes `false` through the stock `setProperty` call and keeps the exact original for restoration; an own value source SHALL NOT be used, because Kanzi rejects value sources with the local precedence and no lower precedence shadows an OEM local value. Every step SHALL report one fixed reason. A refused step SHALL undo the already applied steps in reverse order, return the stock `Visible` values and leave the OEM scene in place. A restoration that cannot be proven SHALL keep the compact information available and report reload-required.

#### Scenario: Every step is accepted

- **WHEN** both compact branches attach, the readback passes and both stock nodes are hidden by the leased write
- **THEN** the edit is reported as applied

#### Scenario: A step refuses

- **WHEN** a branch cannot be attached, the readback fails or a stock node cannot be hidden
- **THEN** the earlier steps are undone in reverse order, the stock `Visible` values are returned and the refusal is reported with its fixed reason

#### Scenario: The applied edit loses its proof

- **WHEN** the readback of an applied edit finds a third branch under `#point`, a dead `#point` binding or an OEM re-show of a leased stock node
- **THEN** the module withdraws the edit and the stock right block returns

# Unverified: Raised Minimalist edit in the live QNX Point process

Supporting host evidence: `./gradlew :testClusterThemeMinimalistNative` runs `attaches_only_the_right_block_and_never_touches_the_stock_speed`, `refuses_to_mask_a_stock_speed_as_the_right_block`, `does_not_publish_with_a_third_branch_under_point`, `rejects_ambiguous_stock_branch_without_attaching_anything`, `rejects_a_mask_that_includes_the_stock_speed_limit`, `withdraws_when_the_oem_hides_the_stock_right_block`, `lost_stock_speed_limit_alias_withdraws_live_readback`, `rolls_back_failed_attachment_after_the_root_is_replaced`, `partial_change_restores_oem_before_removing_compact_nodes`, `failed_oem_restore_preserves_compact_information_until_retry`, `binds_the_oem_local_slot_through_stock_calls`, `returns_a_node_without_a_local_value_through_remove_local_value` and `names_the_step_that_refused`. The fixture models the Kanzi value-source stack and `setProperty`; the real Kanzi property system and the rendered tree are not exercised.

### Requirement: Disabling the setting is the only rollback

The module SHALL restore only when the setting is disabled, when the OEM hands over a new raised root or when a step refuses. On disable it SHALL detach the compact branches and return the exact stock `Visible` values on its UI thread; restoration SHALL take the reverse path and SHALL NOT depend on the current display ID. Lowering the panel or choosing another theme replaces the whole root by the OEM itself, so the module SHALL NOT withdraw anything for it. The previous edited root SHALL be handed back stock before a new raised root is adopted, and a refused candidate SHALL leave the current edit alone. The module SHALL NOT modify Gauge.

#### Scenario: The user disables the setting

- **WHEN** the module stops while an edit is applied
- **THEN** the compact branches are detached, the stock `Visible` values are returned byte for byte and stop reports restored

#### Scenario: The OEM rebuilds the raised root

- **WHEN** a new display 1 root is handed over while an edit is applied
- **THEN** the previous edit is restored first and the new root is adopted and edited before its first frame

#### Scenario: A refused candidate arrives during an applied edit

- **WHEN** the handed-over root is not the raised Minimalist structure
- **THEN** the current edit is left alone and nothing is restored

# Unverified: Raised Minimalist edit in the live QNX Point process

Supporting host evidence: `./gradlew :testClusterThemeMinimalistNative` runs `keeps_the_live_scene_when_the_candidate_is_refused`, `oem_root_outlives_the_oem_reference_until_release`, `retries_detaching_an_owned_branch_after_removal_erases_its_entry` and `leaves_a_prepared_branch_with_a_foreign_parent_alone`, and the layout transaction cases prove the reverse restore order. Byte-for-byte `Visible` restoration is proven only against the modeled value-source stack.

### Requirement: The scene entry is published only by an accepted plan and nothing is scheduled at idle

The cluster controller SHALL resolve `vbc_native_agent_scene_root_v1` from the authorized file of the `cluster-theme-minimalist` module only when the accepted plan enables that module and SHALL withdraw the entry with OFF, Stop and every runtime replacement. A module without the export SHALL publish nothing. No timer and no idle frame SHALL drive the scene, and the UI queue SHALL stay empty at rest. When the setting is enabled while the raised theme is already on screen, the Voboost UI dispatcher SHALL deliver the plan and the module SHALL adopt the attached scene from that frame.

#### Scenario: The enabled module exports the scene entry

- **WHEN** an accepted plan enables the module and its authorized file exports `vbc_native_agent_scene_root_v1`
- **THEN** the entry is published, a display 1 root reaches the module exactly once, and OFF or Stop withdraws the entry so that a root built afterwards stays stock

#### Scenario: The enabled module lacks the export

- **WHEN** the authorized file exports no scene entry
- **THEN** nothing is published and the stock root is returned untouched

#### Scenario: The setting is enabled while the raised theme is already on screen

- **WHEN** the UI dispatcher delivers the plan with the raised Minimalist already attached
- **THEN** the module discovers the attached scene, prepares its own edit list and applies it from that frame without any timer or idle task

# Unverified: Raised Minimalist edit in the live QNX Point process

Supporting host evidence: the `voboost-inject` cluster controller tests `scene_entry_is_the_enabled_minimalist_export_of_the_authorized_file`, `scene_root_reaches_the_module_only_while_enabled`, `an_enabled_module_without_the_export_publishes_nothing` and `idle_compact_scene_schedules_no_ui_task` prove the publication, withdrawal, missing-export and idle branches; the host model sets the scene entry directly and resolves the export through the host resolver, not through the loaded QNX module. Adoption of the already attached scene from the dispatcher frame is covered by the `frame` path of the `minimalist` scene fixture only.

## Unverified

### Unverified: Raised Minimalist edit in the live QNX Point process

Maps: Requirements `The module edits only the raised Minimalist of its own Point process`, `The stock root reaches the module synchronously before its first frame`, `Only the stock compact right block is prepared`, `Compact branches are installed before stock drawing is suppressed`, `Disabling the setting is the only rollback` and `The scene entry is published only by an accepted plan and nothing is scheduled at idle`; all their scenarios.

Unavailable observation: the stock `point` process on a QNX cluster building the raised Minimalist root through `kzuPrefabTemplateInstantiate` inside `appPrepare`, the interposed handoff on the Kanzi UI thread, the compact right block inside the tree before the first frame of that root, live speed, power and drive mode beside the stock speed ring, speed-limit indicator, navigation and warnings, and the byte-for-byte stock view after the setting is disabled.

Why unavailable: the host suites model the OEM nodes, `Appthemmgr::getTheme`, the Kanzi resource manager and the value-source stack with fixtures, so they cannot observe the real Kanzi tree, the ordering of the OEM `appPrepare` call sites, the dynamic symbol interposition or rendered pixels; no VM or vehicle run has been recorded, and the native host suite of this agent is a multi-scenario binary rather than a registered single-test Gate command of this repository.

Closure evidence: a Voyemu or vehicle run with the composed cluster implant and the QNX module on the raised Minimalist, with correlated `cluster-theme-minimalist` logs, confirming the compact right block in the first frame after the panel rises, no flash of the stock right block, live speed, power and drive mode, untouched speed-limit, navigation and warning layers, an untouched lowered Minimalist and other themes, and the stock right block after disabling the setting.

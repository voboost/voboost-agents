# Cyrillic spacing in OEM fonts

Agent: font-cyrillic
Status: stable
Target processes: com.huawei.hicar | com.pateo.vuivendor | com.pateonavi.naviapp | com.qinggan.app.calendar | com.qinggan.app.campmode | com.qinggan.app.ehandbook | com.qinggan.app.factorytest | com.qinggan.app.gallery | com.qinggan.app.hiboard | com.qinggan.app.islandapp | com.qinggan.app.launcher | com.qinggan.app.login | com.qinggan.app.messagecenter | com.qinggan.app.music | com.qinggan.app.netease | com.qinggan.app.qgime | com.qinggan.app.qgime.second | com.qinggan.app.qscene | com.qinggan.app.radio | com.qinggan.app.restmode | com.qinggan.app.setting | com.qinggan.app.settingnewwork | com.qinggan.app.thirdscreen | com.qinggan.app.vehicle | com.qinggan.app.vehicle.second | com.qinggan.app.vehiclesetting | com.qinggan.app.video | com.qinggan.bluetoothphone | com.qinggan.camera | com.qinggan.dvr | com.qinggan.instrumentcard | com.qinggan.media | com.qinggan.qingai.voiceclone | com.qinggan.quickapp | com.qinggan.remotedebug | com.qinggan.roa | com.qinggan.smartscene | com.qinggan.systempolicy | com.qinggan.systemui | com.qinggan.updateservice | com.qinggan.usersettingtracking | com.reachauto.clouddesk

## Compatibility

chip = 8155 | nxp
vehicle = free | dreamer
android = 9 | 11
powertrain = ev | hybrid
market = china

## Purpose

The supported stock regular and semibold fonts display Russian letters with excessive spacing. The Android agent corrects Cyrillic letter widths in the 42 stock application processes listed in its metadata — 40 primary processes plus the two secondary UI processes of the keyboard and the vehicle application (`com.qinggan.app.qgime.second`, `com.qinggan.app.vehicle.second`). The native QNX module targets `gauge` through its separate metadata.

## Functionality

When one of the 42 listed processes appears, new requests for the original font receive a corrected copy created in memory. Other fonts and unknown files remain unchanged.

The agent does not replace files on system partitions or install overlay packages. When disabled, it removes its hooks from connected processes and clears its cache. New requests return the stock font without rebooting the multimedia system. An existing UI element may retain its assigned `Typeface` until the element is recreated or the application restarts naturally.

## Navi regular asset font

Navi also loads `font/regular.ttf` through `Typeface.createFromAsset(AssetManager,String)` and assigns it to `Typeface.SERIF`; its application theme selects SERIF for ordinary editors. The agent intercepts this separate asset loader after stock execution. Only the exact 1,697,868-byte asset with SHA-256 `b90b145194f1206b3d515e05d2bc2f27f2411aa0b6897f61755d7b812fe083c1` is corrected. Its compressed horizontal metrics are expanded without changing glyphs or non-Cyrillic advances, then 64 defective Russian metrics are repaired. The required output is 1,712,864 bytes with SHA-256 `4f03e27101265730adf4634746350eb44aef725e8d8601a48a366a03cf8b6bd0`.

For late injection, startup replaces an existing SERIF alias only when it equals the stock byte-qualified asset Typeface. Stop restores the previous alias only if it still points to the agent-owned corrected instance; unrelated aliases remain untouched. Future OEM style derivation continues normally. The agent does not assign fonts to every TextView. Already-created editors require recreation to pick up the corrected alias. Host tests cover exact transformation and alias ownership; live rendering and physical vehicle acceptance remain separate.

## Implementation details

The agent runs only in the 42 processes listed in its metadata. A missing process is not started specially, and additional application background processes do not receive the correction.

The original TTF must be 1,644,272 bytes with SHA-256 `305f942097a1b65d1dca1c357c0197acf62346eea83e2fbe95cc55f62821f000`. This SHA-256 identifies only the font binary eligible for correction; it does not select firmware, an APK, a process, or a Java contract.

Inside the process, the agent verifies the exact public signatures of `Resources.getFont(int)` and `TypedArray.getFont(int)`. It also uses `BoldTextView.getTypeface(Context, int)` when that method is present in the stock application: on some Android 11 versions, this method stops font loading for a Russian locale before calling `Resources`. Result creation requires either the public `Font.Builder` → `FontFamily.Builder` → `Typeface.CustomFallbackBuilder` chain with a direct `ByteBuffer`, or `Typeface.Builder(FileDescriptor)` with an agent-owned private cache file. Cleanup attempts to delete that file and calls `deleteOnExit` if deletion fails. These capabilities are resolved by exact signatures; `Typeface.Builder(ByteBuffer)` is not a framework constructor. Hooks are installed only for methods with the expected arguments and return types.

On the first request for an unqualified resource ID, the agent reads at most 16 MiB and verifies the size and SHA-256 of the actual bytes. The resource name does not participate in the decision. The decision is retained for that Resources instance and resource ID without retaining font bytes. A repeated request uses the retained decision; if the weak reference to a corrected `Typeface` has been cleared, the agent reads and verifies the resource again. If the binary is unknown, already corrected, or structurally unsupported, the agent returns the stock result.

Before applying the exact 53-operation plan, a parser verifies the SFNT directory, required tables, all 66 core Russian letters, and the full-em defect cohort. The structural glyph-ID transformation must produce the same bytes as the compiled offset plan. Before the agent creates a `Typeface`, the result must have SHA-256 `e8e460cdb59f41367d7c345aa1004f7d65c14c27685e60da5646a1385e846777`, pass the SFNT checksum, and no longer match the defect cohort.

Read, patch, and `Typeface` creation failures share a budget of at most three attempts for a weakly held Resources/resource-ID pair, with retry delays of 250 and 500 ms. After the budget is exhausted, the process uses the stock result. A successful correction, or stopping and starting the agent, clears the failure state. The cache holds no strong reference to a Context, Resources, Typeface, or font bytes.

The first two processing failures keep state `active` with reason `font-cyrillic-patch-retryable`. The third failure opens the circuit breaker and publishes state `failed` with reason `font-cyrillic-breaker-exhausted`. An unsupported font structure is a normal stock pass-through and does not create an agent error.

One attempt retains bounded source and corrected byte arrays plus small parser objects. Typeface creation additionally uses a direct buffer or a temporary private cache file; Android's internal font allocations are outside this estimate. The steady cache contains only metadata and a weak `Typeface` reference, not font bytes.

On stop, the agent removes all installed hooks in reverse order and clears the weak cache. If hook removal fails, a new start in that process remains blocked until cleanup succeeds.

## QNX cluster

The `gauge` module probes the host and observed font-loader ABI, table sizes and required callbacks, and resolves `FT_New_Memory_Face` from `/lib64/libkzcoreui.so`. ELF build IDs do not decide font compatibility. Each candidate font still requires its exact size, SHA-256 and structural transformation checks. The module reports `applied` only after the original FreeType loader accepts corrected bytes and creates a face. Existing faces at installation require a resource reload; merely installing callbacks is not an applied result.

Stop drains the transform and result callbacks. Corrected buffers remain pinned for the process lifetime because FreeType faces borrow them. If any correction was used, stop reports `reload-required`; it cannot claim existing faces were restored. Host lifecycle tests cover admission and reporting, while live cluster rendering and reload remain separate runtime checks.

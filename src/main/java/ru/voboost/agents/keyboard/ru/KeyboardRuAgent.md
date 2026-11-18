# Russian keyboard

Agent: keyboard-ru
Status: stable
Target processes: com.qinggan.app.qgime | com.qinggan.app.qgime.second

## Compatibility

chip = 8155 | nxp
vehicle = free | dreamer
android = 9 | 11
powertrain = ev | hybrid
market = china

## Purpose

The stock keyboard in Chinese firmware does not include a Russian layout. The agent adds a Russian JCUKEN layout and switching between Russian and English.

## Functionality

The language key switches between the Russian and English layouts. The stock Shift key (`-1`) changes the case of Russian letters, while switching to symbols returns the keyboard to English mode. White-theme Shift states use the OEM white icon for both the main and popup image.

Voice input is disabled. If it is requested, the keyboard reports that the function is unavailable.

## Implementation details

The `KeyboardContracts` catalog selects one structural contract from the available classes, signatures, modifiers, and field types. The production implementation does not depend on private member names: a private field is selected only when its type and modifiers yield exactly one result. A missing or ambiguous required member causes startup to fail before the keyboard is changed.

If the Application, IME service, or retained switcher has not been created yet, the agent performs up to 50 asynchronous checks at 100 ms intervals. Stop or replacement cancels the remaining checks.

The agent intercepts ten stock keyboard construction and input-handling methods. Before installing any hook, it verifies descriptors, argument order, modifiers, constructors, hidden-field types, and mode values. One runtime shape uses the single static method that returns `InputModeSwitcher`; another uses the single private field of that type in the active `QingganIME`. Resources are resolved by package, type, and name; numeric IDs and `R` fields do not select the implementation. In Russian mode, the agent builds the layout on the stock `skb_template1` geometry; required key attributes, geometry, and switcher-state publication are verified before the result enters the cache. It maps English key codes to Russian letters and delegates all other keys to the stock implementation without an extra request for text before the cursor. Mapped-key handling preserves stock behavior when the input connection is absent, on key press and release, for soft Shift and a preceding hardware Shift, and when the last-key code is updated.

The generated layout uses the stock normalized boundaries for the symbol, language, punctuation, space, hide, and Enter keys. It is stored in the keyboard's internal cache and reused when its size changes. Language-switch icons are selected for light and dark themes.

No alternate resource name is assumed when an exact resource is absent at runtime. The exact language-neutral `MODE_SKB_NUM`, `MODE_SKB_NUMBER`, `MODE_SKB_PHONE_NUM`, and `MODE_SKB_PHONE_SYM` modes remain unchanged.

Russian construction, language switching, and mapped-key processing share one layout-state lock. If the Russian builder returns null, the agent leaves the OEM result untouched, restores EN layout, clears the pending layout update, restores the exact OEM EN input icon, and disables its mutations before the original method can expose stock QWERTY. Consequently a visible stock QWERTY keyboard is never processed with Russian mapping. The terminal status reason is `keyboard-ru-callback-failed`.

At hot start, exact Chinese text, symbol, and handwriting modes are normalized through the already installed save hook and checked against the exact English postcondition. A current-thread-only guard bypasses the agent's own EN/RU hook for `-2` only during activation: the stock switch and save operations run, while the internal layout does not change to Russian. Language-neutral numeric and phone modes remain unchanged. On stop, hooks are removed, then the main thread calls `requestHideSelf(0)` and `SkbPool.resetCachedSkb()` to hide the synthesized layout until the next `onStartInputView`. Failure of either step leaves cleanup incomplete and blocks a new start until cleanup succeeds.

Any other unexpected callback failure also disables this lifecycle's semantic mutations and asynchronously publishes bounded `failed` status. The runtime fault capability belongs only to that lifecycle generation: stop revokes it before cleanup, late callbacks cannot alter a replacement, and restart begins with a fresh `ready` owner.

After such a fault, later hook calls are stock pass-through; a restart creates a fresh `ready` owner rather than reusing the faulted generation.

# English layout

Agent: keyboard-en
Status: stable
Target processes: com.qinggan.app.qgime | com.qinggan.app.qgime.second

## Compatibility

chip = 8155 | nxp
vehicle = free | dreamer
android = 9 | 11
powertrain = ev | hybrid
market = china

## Purpose

The stock keyboard allows Chinese input modes to be saved. The agent locks the keyboard to the English layout, disables voice input, and marks the language-switch key with an EN icon.

## Functionality

When the keyboard tries to save an exact Chinese text, symbol, or handwriting mode, the agent replaces it with the initial English mode. English modes are saved unchanged. The language-neutral `MODE_SKB_NUM`, `MODE_SKB_NUMBER`, `MODE_SKB_PHONE_NUM`, and `MODE_SKB_PHONE_SYM` modes are also preserved exactly; unrelated special modes are not rewritten.

In QWERTY layouts, the agent replaces the language-switch key icon with EN and selects the icon variant for the current theme. It intercepts the exact stock voice-key code `-10` and clears the layout cache so the new icons are loaded.

## Implementation details

The `KeyboardContracts` catalog selects one structural contract from the available classes, signatures, modifiers, and field types. The production implementation does not depend on private member names: a private field is selected only when its type and modifiers yield exactly one result. A missing or ambiguous required member causes startup to fail before the keyboard is changed.

The agent hooks `InputModeSwitcher.saveInputMode(int)` before a mode is saved and the exact `SoftKeyboard XmlKeyboardLoader.loadKeyboard(int, int, int)` method after `skb_qwerty` is created. No alternate resource name is assumed when it is absent at runtime.

Before installing any hook, the agent verifies the exact classes, descriptors, argument order, modifiers, and hidden-field types. One runtime shape uses the single static method that returns `InputModeSwitcher`; another uses the single private field of that type in the active `QingganIME`. Resources are resolved from the active package by type and name; numeric IDs are not part of the contract.

If the Application, IME service, or retained switcher has not been created yet, the agent performs up to 50 asynchronous checks at 100 ms intervals. Stop or replacement cancels the remaining checks.

Lowercase, uppercase, initial, hardware, and two symbol modes are treated as English. The agent starts only when the exact English, Chinese-language, numeric, and phone mode constants are available. On hot start, only a current Chinese-language mode is switched and checked against the exact English postcondition.

Voice input is blocked in `InputModeSwitcher.switchModeForUserKey(-10, ...)`. On stop, hooks are removed, then the main thread calls `requestHideSelf(0)` and `SkbPool.resetCachedSkb()` to hide the modified keyboard until the next `onStartInputView`. Failure of either step leaves cleanup incomplete and blocks a new start until cleanup succeeds.

An unexpected callback failure immediately disables this lifecycle's EN mutations, leaves later hook calls as stock pass-through, and asynchronously publishes `failed` with bounded reason `keyboard-en-callback-failed`. The runtime binds that fault channel to the exact lifecycle generation: stop revokes it before cleanup, late callbacks cannot fault a replacement, and restart begins with a fresh `ready` owner.

Stop rejects new callbacks and drains already-entered callbacks before unhooking, restoring stock state, releasing references, or allowing `keyboard-ru` to replace this owner. The wait is bounded; reentrant stop becomes observable cleanup-pending instead of deadlocking.

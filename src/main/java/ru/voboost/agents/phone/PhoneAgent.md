# Bluetooth contacts

Agent: phone
Status: stable
Target processes: com.qinggan.bluetoothphone | com.android.bluetooth | com.qinggan.systempolicy

## Compatibility

chip = 8155
vehicle = free
android = 9 | 11
powertrain = ev | hybrid
market = china

## Purpose

Preserve complete imported Bluetooth numbers and separate structured contact name components before the phone application receives them. One checkbox controls all three targets; no additional options exist.

## Implementation

The phone target resolves both public static String getAmendNumber(String) methods in the BluetoothPhone and aar_phone utilities, plus public static void PbapProfileManager.startSync(), before installing hooks. The replacement trims outer ASCII whitespace and preserves prefixes, zeros and internal separators. Three additional public boolean isHasNumber(String) methods in the contact and both call-log namespaces are qualified together with their public number fields before mutation. Their after hooks supplement a stock false result using comparison-only keys (spaces, hyphens, leading plus and stock 86 prefix removed), leaving stored values intact. After successful installation it schedules a PBAP resync on the main thread. Stopping fences queued resync and attempts every hook cleanup; failed handles remain owned for retry. The runtime uses the default process-restart stop policy. Imported database values are not automatically restored by unhooking; reconnect and resync with the agent disabled are needed to recover stock imports.

The A9 Bluetooth target resolves BrtPbapClient through the target loader. It requires one contact field, one call-log field, both exact private callback shapes and a unique private instance String(String) converter. It replaces only that structured five-component N converter, preserving OEM Chinese order and null/malformed behavior. Non-Chinese given, middle and family components receive separators. Existing interior text and punctuation remain; flattened FirstLast text is never segmented. Prefix/suffix behavior remains stock. This seam has no FN parameter; no FN preference is claimed.

The A11 Free Barrot variant instead resolves package-static `BrtPullContactRequest.buildDisplayName(VCardEntry)` and the public `NameData` getters. An explicit formatted FN is preserved; otherwise non-CJK prefix, given, middle, family and suffix are joined with spaces. Empty data and CJK names retain OEM handling. This branch is selected only when the A9 producer class is absent; a malformed A9 contract is not silently replaced.

The systempolicy target supplements an empty stock caller lookup through the qualified `InfoSyncPolicy`/`InfoSyncByIcsPolicy` producers and the BluetoothPhone contact provider; nonempty results and failures stay stock. Missing alternatives may be absent, but at least one exact contract is required. Ambiguous or unavailable contact matches are not substituted.

No names, numbers or vCards enter agent diagnostics. OEM logging outside these hooks is outside this claim. The name target does not schedule its own PBAP import; reconnect or resync after all three targets activate.

## Evidence and limitations

The number defect is verified in retained BluetoothPhone Free Android 9 CN 6.0.3 source. The structured-name defect and owner structure are verified in retained Dreamer Android 9 RC11 VDEX-derived source. Equal Bluetooth resource APK hashes do not establish equal runtime bytecode. Exact Free 6.0.3 Bluetooth VDEX is still unavailable in the inspected retained inputs; live structural selection can reject mismatched hosts but cannot prove that firmware coverage.

Host regression tests exercise the production transform, hook callbacks, rollback, repeated enable/stop and queued-resync fencing against synthetic fixtures. Fixtures never establish firmware compatibility. Physical PBAP import, lookup, popup, phone card, cluster propagation, reconnect and reboot remain unverified. There is no QNX hook; upstream correction is the candidate route to both displays.

## Runtime acceptance

Use a test phone containing only synthetic contacts and an explicitly identified supported firmware. Activate all three process targets before reconnecting and syncing. Verify international prefixes and separators, incoming/outgoing/active/ended calls, popup and phone card, cluster caller display, reconnect, disable/reimport and Android/QNX reboot. Include Cyrillic, Latin multiword, CJK and mixed names, punctuation and emoji. Retain only pass/fail indicators and redacted synthetic screenshots; do not save real contacts, numbers or raw vCards.

Run host checks with ./gradlew test --tests 'ru.voboost.agents.phone.PhoneAgentTest'.

A11 source evidence: retained Free CN 7.3.1 Bluetooth `367332b1e1de` and BluetoothPhone `c8a33e377a6a`. Their producer and consumer signatures were inspected; critical bytecode and physical PBAP behavior have not been independently verified. A11 producer host fixtures are synthetic and do not establish runtime compatibility.

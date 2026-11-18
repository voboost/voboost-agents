## MODIFIED Requirements

### Requirement: A9 unknown locale fallback uses the original English owner branch

Settings unknown locale requests SHALL flow through existing English LocaleUtils and SettingApp signal branches after exact setter, presenter, signal and platform Configuration readback capabilities are verified. APK or firmware identity and SDK level SHALL NOT select the contract. Missing or partial native multi-signal capabilities SHALL prevent admission. Before the original DisplayPresenter unknown branch can select Chinese, the adapter SHALL synchronously request the original English setter and confirm English through ActivityManager Configuration; the original presenter SHALL own radio, QGSettings and SP writes. Failed or unconfirmed platform delivery SHALL suppress the contradictory Chinese branch. Manual EN/ZH, exact-probed native Russian/Arabic LocaleLists with the complete native multi-signal contract, and an actually admitted translation SHALL remain unchanged. Partial hook installation SHALL roll back and stopped callbacks SHALL be inert.

#### Scenario: Unknown locale and manual choices reach the original owner

- **WHEN** an exactly probed target receives unknown, English, Chinese or admitted translated locale
- **THEN** only unknown enters the existing English branch, and the presenter proceeds only after actual platform English readback

#### Scenario: Capabilities select compatible targets independently of artifact identity

- **WHEN** complete A9 or A11 method contracts exist on a different SDK or APK
- **THEN** exact contracts are admitted without digest or SDK admission, while missing, static, malformed or partial capabilities are rejected

## Unverified

Actual A9/A11 Binder and rendered Settings acceptance requires the coherent installed package. Host adapters verify control flow and platform Configuration readback, not device behavior.

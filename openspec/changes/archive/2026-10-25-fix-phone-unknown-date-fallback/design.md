# Design

Resolve both exact main-package adapters before selecting the legacy or already-correct native shape. Hook only the legacy main-package TimeUtils.showTime boundary; do not modify cached adapter fields or global Util.getLanguage. Delegate to original showEnTime and convertEnDay. Validate date grammar and Gregorian boundaries before conversion. Preserve historic cached current/before references instead of reading now. Fence final publication under the phone lifecycle monitor. Optional capability or call failure leaves core phone hooks and the original formatter intact.

# Evidence boundary

A9 retained APK raw instruction receipts confirm date branches and formatter descriptors. A11 source has paired native setLocale methods and remains unhooked. AAR phone-card has separate TimeUtils and remains a gap. Host fixtures prove admission/delegation only; actual resource locale, rendered yesterday text, active-call UI and disable/reboot require guest acceptance.

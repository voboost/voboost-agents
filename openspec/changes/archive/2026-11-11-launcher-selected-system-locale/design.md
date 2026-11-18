# Design

Launcher already owns per-ActivityRecord window overrides in system_server. That owner reads ActivityManagerService.getGlobalConfiguration() on API 28 or ActivityTaskManagerService.getGlobalConfiguration() on API 30 under the same lock as configuration writes. The immutable selected LocaleList is copied into the activity override and compared with the resulting activity configuration. Process defaults and translation availability are not selection authorities.

Retained A9 ODEX/VDEX and A11 services.jar bytecode confirms two paths: realStartActivityLocked attaches the process before creating LaunchActivityItem, and the two-argument ensureActivityConfiguration method delegates to the three-argument overload used for configuration delivery and relaunch. The existing owner hooks setProcess after successful non-null attachment and the three-argument ensure path before delivery. Existing update hooks remain in place. No new service, intent contract or global locale write is introduced.

Admission, IME exclusions and configured original bindings remain unchanged. Missing or empty selected configuration reports a retryable fault before a new override is written. Rejected locale readback uses the existing configuration transaction rollback. Host functional fixtures prove production override and hook callbacks; actual target application configuration and rendered language remain separate runtime observations.


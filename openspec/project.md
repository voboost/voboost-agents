# Voboost agents

## Project overview

This repository owns the Java agent runtime, subject-oriented agent implementations, target-specific DEX modules, `agents.json`, its detached Ed25519 signature, and OEM fixtures.

Production Java lives in the root `src/main/java` tree. `agent-common.dex` contains the shared runtime and reflection foundation. Every selected logical-agent target has its own `agent-*` DEX and target-level catalog identity. Planned metadata remains source-only and never enters the release closure.

The repository does not own APK delivery, root filesystem mutation, product SemVer, installer packaging, or publication. `voboost-inject` remains authoritative for catalog verification, applicability, generation selection, injection, state, and status. Product release orchestration lives in the `voboost` repository.

Settings UI has one process-local host and one contribution registry. Production remains fail-closed until a complete dynamic OEM adapter proves its constructors, factories, parent containers, and symbolic resources. Host tests do not prove rendering on the vehicle.

## OpenSpec workflow

Permanent truth lives under `openspec/specs`. Before changing product behavior, update and strictly validate the direct canonical specification, then synchronize source and tests. This repository intentionally has no `package.json` or `package-lock.json`; the `openspec` executable comes from the pinned CI environment.

Validation:

```bash
./gradlew openspecValidate
```

Host validation does not prove protected signing, native injection, emulator or device behavior, OEM rendering, vehicle behavior, SELinux Enforcing, or publication.

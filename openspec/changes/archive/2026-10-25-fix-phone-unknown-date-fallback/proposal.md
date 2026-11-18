# Why

The retained legacy call adapters route all non-English languages to Chinese dates. The native setLocale alternative already uses English for unknown languages. Resource overlays cannot repair this hardcoded formatter branch.

# What Changes

Add an optional process-local phone date formatter correction with structural and behavior probes, strict input bounds, unchanged cached dates and OEM English delegation. No resource payload, metadata, global locale, AAR phone-card or system policy changes.

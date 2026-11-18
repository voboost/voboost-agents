# Materialize reviewed English resources

## Why

Reviewed english.xml currently never enters resource APKs, so RU-only overlays cannot provide the reviewed English fallback.

## What Changes

Package exact values-en plus unchanged values-ru only; require complete compatible English; materialize old Setting English from actual source qualifiers and reviewed corrections. No default or Chinese resources, runtime probes or policy changes. Signed English readback map is coordinated separately with runtime author.

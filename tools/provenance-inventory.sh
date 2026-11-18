#!/bin/sh
set -eu

repo=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
cd "$repo"

rg --files \
    -g '!build/**' \
    -g '!**/build/**' \
    -g '!.gradle/**' \
    -g '!PROVENANCE.md' \
    -0 \
    | LC_ALL=C sort -z \
    | xargs -0 shasum -a 256 \
    | shasum -a 256 \
    | awk '{print $1}'

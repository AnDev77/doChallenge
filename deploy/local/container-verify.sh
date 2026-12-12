#!/usr/bin/env bash
set -euo pipefail
# Compile/class-load on the container filesystem; Windows bind-mount metadata is slow.
# The caller archives only Gradle configuration/wrapper and src, with no host secrets.
scratch=$(mktemp -d)
tar -xf /workspace/build/local-validation-source.tar -C "$scratch"
cd "$scratch"
set +e
bash ./gradlew "$@"
result=$?
set -e
# Preserve reports even when tests fail; never turn a failed Gradle run into success.
mkdir -p /workspace/build
for item in test-results reports libs contract-fixtures; do
    if [[ -d "build/$item" ]]; then
        cp -a "build/$item" /workspace/build/
    fi
done
exit "$result"

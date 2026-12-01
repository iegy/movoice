#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p vendor
if [ ! -d vendor/audio.cpp/.git ]; then
  git clone --depth 1 --branch v0.9.7 --recurse-submodules --shallow-submodules https://github.com/0xShug0/audio.cpp.git vendor/audio.cpp
fi
git -C vendor/audio.cpp checkout v0.9.7
git -C vendor/audio.cpp submodule update --init --recursive

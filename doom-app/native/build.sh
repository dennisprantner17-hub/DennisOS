#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
ndk="${ANDROID_HOME:?}/ndk/25.2.9519653/toolchains/llvm/prebuilt/darwin-x86_64/bin"
src=engine/doomgeneric
objs=$(sed -n 's/^SRC_DOOM = //p' "$src/Makefile" | sed 's/doomgeneric_xlib.o//')
mkdir -p libs/armeabi-v7a
files=()
for f in $objs; do files+=("$src/${f%.o}.c"); done
"$ndk/armv7a-linux-androideabi19-clang" -shared -fPIC -O2 -Wno-error=implicit-function-declaration -Wno-error=int-conversion -DNORMALUNIX -DLINUX -DSNDSERV -D_DEFAULT_SOURCE -DDOOMGENERIC_RESX=320 -DDOOMGENERIC_RESY=200 -I"$src" "${files[@]}" native/platform.c -o libs/armeabi-v7a/libdoomtolino.so -lm -llog
"$ndk/llvm-strip" --strip-unneeded libs/armeabi-v7a/libdoomtolino.so

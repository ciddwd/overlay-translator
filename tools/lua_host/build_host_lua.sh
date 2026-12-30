#!/usr/bin/env bash
# Builds the Lua sandbox (app/src/main/cpp/lua_sandbox.c + vendored Lua 5.4.9) as a desktop
# JNI library so LuaSandboxHostTest can run real scripts on the JVM. Requires gcc and a JDK.
# Output: build/lua-host/gameocr_lua_host.<dll|so|dylib>
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
JDK="${JAVA_HOME:?set JAVA_HOME to a JDK}"
LUA="$ROOT/third_party/lua-5.4.9/src"
OUT="$ROOT/build/lua-host"
mkdir -p "$OUT"
case "$(uname -s)" in
  MINGW*|MSYS*|CYGWIN*) PLATFORM=win32; LIB=gameocr_lua_host.dll; EXTRA="-static -Wl,--kill-at" ;;
  Darwin) PLATFORM=darwin; LIB=gameocr_lua_host.dylib; EXTRA="-dynamiclib" ;;
  *) PLATFORM=linux; LIB=gameocr_lua_host.so; EXTRA="-fPIC -lm" ;;
esac
SOURCES=""
for f in lapi lcode lctype ldebug ldo ldump lfunc lgc llex lmem lobject lopcodes lparser lstate \
         lstring ltable ltm lundump lvm lzio lauxlib lbaselib lstrlib ltablib lmathlib lutf8lib; do
  SOURCES="$SOURCES $LUA/$f.c"
done
gcc -O2 -shared -o "$OUT/$LIB" -I"$LUA" -I"$JDK/include" -I"$JDK/include/$PLATFORM" \
  "$ROOT/app/src/main/cpp/lua_sandbox.c" $SOURCES $EXTRA
echo "$OUT/$LIB"

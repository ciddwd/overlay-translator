cmake_minimum_required(VERSION 3.18.1)
project(gameocr_lua C)

# Lua 5.4.9 from https://www.lua.org/ftp/lua-5.4.9.tar.gz (MIT), vendored unmodified.
# Only the core and the libraries exposed to scripts are compiled: io, os, package (loadlib),
# debug, coroutine and linit are deliberately left out.
set(LUA_SRC ${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/lua-5.4.9/src)

set(LUA_CORE_SOURCES
    ${LUA_SRC}/lapi.c
    ${LUA_SRC}/lcode.c
    ${LUA_SRC}/lctype.c
    ${LUA_SRC}/ldebug.c
    ${LUA_SRC}/ldo.c
    ${LUA_SRC}/ldump.c
    ${LUA_SRC}/lfunc.c
    ${LUA_SRC}/lgc.c
    ${LUA_SRC}/llex.c
    ${LUA_SRC}/lmem.c
    ${LUA_SRC}/lobject.c
    ${LUA_SRC}/lopcodes.c
    ${LUA_SRC}/lparser.c
    ${LUA_SRC}/lstate.c
    ${LUA_SRC}/lstring.c
    ${LUA_SRC}/ltable.c
    ${LUA_SRC}/ltm.c
    ${LUA_SRC}/lundump.c
    ${LUA_SRC}/lvm.c
    ${LUA_SRC}/lzio.c
    ${LUA_SRC}/lauxlib.c
    ${LUA_SRC}/lbaselib.c
    ${LUA_SRC}/lstrlib.c
    ${LUA_SRC}/ltablib.c
    ${LUA_SRC}/lmathlib.c
    ${LUA_SRC}/lutf8lib.c
)

add_library(gameocr_lua SHARED lua_sandbox.c ${LUA_CORE_SOURCES})
target_include_directories(gameocr_lua PRIVATE ${LUA_SRC})
target_compile_definitions(gameocr_lua PRIVATE LUA_USE_POSIX)
target_compile_options(gameocr_lua PRIVATE -O2 -fvisibility=hidden)
target_link_libraries(gameocr_lua m)
target_link_options(gameocr_lua PRIVATE "-Wl,-z,max-page-size=16384")

/*
 * Sandboxed Lua 5.4 host for user text-processing scripts.
 *
 * Every invocation builds a fresh lua_State, so scripts cannot keep state between translations
 * and one script cannot observe another. Isolation is enforced by construction:
 *   - only base, string, table, math and utf8 are opened; io, os, package/require, debug and
 *     coroutine are never loaded, and there is no binding to Java or Android;
 *   - base functions that touch files or compile arbitrary chunks (dofile, loadfile, load,
 *     collectgarbage) are removed, as is string.dump;
 *   - scripts cannot install metatables or xpcall handlers, which can run with hooks disabled;
 *   - user code is compiled in text mode only, so precompiled bytecode cannot be injected;
 *   - a custom allocator caps the total heap of the state;
 *   - an instruction-count hook enforces a wall-clock deadline. Once the deadline passes the
 *     hook fires on every instruction, so pcall inside the script cannot swallow the timeout.
 *
 * Strings cross JNI as UTF-8 byte arrays because Lua strings are arbitrary bytes and
 * NewStringUTF would reject invalid sequences produced by a script.
 */
#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>

#include "lua.h"
#include "lauxlib.h"
#include "lualib.h"

enum {
    STATUS_OK = 0,
    STATUS_SYNTAX = 1,
    STATUS_RUNTIME = 2,
    STATUS_TIMEOUT = 3,
    STATUS_MEMORY = 4,
    STATUS_BAD_RETURN = 5,
    STATUS_MISSING_PROCESS = 6,
    STATUS_OUTPUT_TOO_LONG = 7,
    STATUS_INTERNAL = 8,
};

#define HOOK_INTERVAL 1000
#define PRINT_LIMIT 4096
#define MESSAGE_LIMIT 512

typedef struct {
    size_t used;
    size_t limit;
    int memory_exceeded;
    int timed_out;
    int64_t deadline_ns;
    char print_buffer[PRINT_LIMIT];
    size_t print_length;
    int print_truncated;
} SandboxState;

static int64_t monotonic_ns(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (int64_t) ts.tv_sec * 1000000000LL + (int64_t) ts.tv_nsec;
}

static void *sandbox_alloc(void *ud, void *ptr, size_t osize, size_t nsize) {
    SandboxState *state = (SandboxState *) ud;
    size_t old_size = ptr == NULL ? 0 : osize;
    if (nsize == 0) {
        free(ptr);
        state->used -= old_size;
        return NULL;
    }
    if (nsize > old_size && state->used - old_size + nsize > state->limit) {
        state->memory_exceeded = 1;
        return NULL;
    }
    void *next = realloc(ptr, nsize);
    if (next == NULL) {
        state->memory_exceeded = 1;
        return NULL;
    }
    state->used = state->used - old_size + nsize;
    return next;
}

static SandboxState *sandbox_of(lua_State *L) {
    void *ud = NULL;
    lua_getallocf(L, &ud);
    return (SandboxState *) ud;
}

static void deadline_hook(lua_State *L, lua_Debug *ar) {
    (void) ar;
    SandboxState *state = sandbox_of(L);
    if (state->timed_out || monotonic_ns() >= state->deadline_ns) {
        state->timed_out = 1;
        /* Fire on every instruction from now on so a protected call cannot keep running. */
        lua_sethook(L, deadline_hook, LUA_MASKCOUNT, 1);
        luaL_error(L, "timeout");
    }
}

static void append_print(SandboxState *state, const char *text, size_t length) {
    if (state->print_truncated) return;
    size_t room = PRINT_LIMIT - state->print_length;
    if (length > room) {
        length = room;
        state->print_truncated = 1;
    }
    memcpy(state->print_buffer + state->print_length, text, length);
    state->print_length += length;
}

/* print() is redirected into a bounded buffer shown by the script test screen. */
static int sandbox_print(lua_State *L) {
    SandboxState *state = sandbox_of(L);
    int count = lua_gettop(L);
    for (int i = 1; i <= count; i++) {
        size_t length = 0;
        const char *text = luaL_tolstring(L, i, &length);
        if (i > 1) append_print(state, "\t", 1);
        append_print(state, text, length);
        lua_pop(L, 1);
    }
    append_print(state, "\n", 1);
    return 0;
}

static void open_library(lua_State *L, const char *name, lua_CFunction open) {
    luaL_requiref(L, name, open, 1);
    lua_pop(L, 1);
}

static void remove_global(lua_State *L, const char *name) {
    lua_pushnil(L);
    lua_setglobal(L, name);
}

static int open_sandbox(lua_State *L) {
    open_library(L, LUA_GNAME, luaopen_base);
    open_library(L, LUA_STRLIBNAME, luaopen_string);
    open_library(L, LUA_TABLIBNAME, luaopen_table);
    open_library(L, LUA_MATHLIBNAME, luaopen_math);
    open_library(L, LUA_UTF8LIBNAME, luaopen_utf8);

    remove_global(L, "dofile");
    remove_global(L, "loadfile");
    remove_global(L, "load");
    remove_global(L, "collectgarbage");
    remove_global(L, "setmetatable");
    /* The timeout hook raises a Lua error while instruction hooks are disabled. */
    remove_global(L, "xpcall");

    lua_getglobal(L, LUA_STRLIBNAME);
    lua_pushnil(L);
    lua_setfield(L, -2, "dump");
    lua_pop(L, 1);

    lua_pushcfunction(L, sandbox_print);
    lua_setglobal(L, "print");
    return 0;
}

typedef struct {
    int status;
    char message[MESSAGE_LIMIT];
    const char *output;
    size_t output_length;
} RunResult;

static void set_message(RunResult *result, const char *text) {
    if (text == NULL) text = "";
    strncpy(result->message, text, MESSAGE_LIMIT - 1);
    result->message[MESSAGE_LIMIT - 1] = '\0';
}

static int classify_error(SandboxState *state, int lua_status, int fallback) {
    if (state->timed_out) return STATUS_TIMEOUT;
    if (lua_status == LUA_ERRMEM || state->memory_exceeded) return STATUS_MEMORY;
    return fallback;
}

typedef struct {
    const char *script;
    size_t script_length;
    const char *input;
    size_t input_length;
    size_t max_output;
    RunResult *result;
    int error_status;
} ScriptCall;

static int call_script(lua_State *L) {
    ScriptCall *call = (ScriptCall *) lua_touserdata(L, 1);
    RunResult *result = call->result;
    open_sandbox(L);
    call->error_status = STATUS_SYNTAX;
    if (luaL_loadbufferx(L, call->script, call->script_length, "=script", "t") != LUA_OK) {
        return lua_error(L);
    }
    call->error_status = STATUS_RUNTIME;
    lua_call(L, 0, 0);

    if (lua_getglobal(L, "process") != LUA_TFUNCTION) {
        result->status = STATUS_MISSING_PROCESS;
        return 0;
    }
    lua_pushlstring(L, call->input, call->input_length);
    lua_call(L, 1, 1);
    if (lua_type(L, -1) != LUA_TSTRING) {
        result->status = STATUS_BAD_RETURN;
        set_message(result, luaL_typename(L, -1));
        return 0;
    }
    size_t length = 0;
    const char *output = lua_tolstring(L, -1, &length);
    if (length > call->max_output) {
        result->status = STATUS_OUTPUT_TOO_LONG;
        return 0;
    }
    result->status = STATUS_OK;
    result->output = output;
    result->output_length = length;
    return 1; /* Keep the Lua string rooted until JNI copies it. */
}

static jbyteArray to_byte_array(JNIEnv *env, const char *data, size_t length) {
    jbyteArray array = (*env)->NewByteArray(env, (jsize) length);
    if (array != NULL && length > 0) {
        (*env)->SetByteArrayRegion(env, array, 0, (jsize) length, (const jbyte *) data);
    }
    return array;
}

/*
 * Returns byte[4]: { {status}, output, message, printed }.
 * Output is only meaningful for STATUS_OK; the message carries Lua's error text or, for
 * STATUS_BAD_RETURN, the Lua type name that was returned instead of a string.
 */
JNIEXPORT jobjectArray JNICALL
Java_com_gameocr_app_textprocessing_NativeLuaBridge_nativeRun(
    JNIEnv *env,
    jclass clazz,
    jbyteArray script_bytes,
    jbyteArray input_bytes,
    jlong timeout_ms,
    jlong memory_limit_bytes,
    jint max_output_bytes
) {
    (void) clazz;
    jsize script_length = (*env)->GetArrayLength(env, script_bytes);
    jsize input_length = (*env)->GetArrayLength(env, input_bytes);
    jbyte *script = (*env)->GetByteArrayElements(env, script_bytes, NULL);
    jbyte *input = (*env)->GetByteArrayElements(env, input_bytes, NULL);

    SandboxState *state = (SandboxState *) calloc(1, sizeof(SandboxState));
    RunResult result;
    memset(&result, 0, sizeof(result));
    result.status = STATUS_INTERNAL;

    lua_State *L = NULL;
    if (state != NULL && script != NULL && input != NULL) {
        state->limit = (size_t) memory_limit_bytes;
        state->deadline_ns = monotonic_ns() + (int64_t) timeout_ms * 1000000LL;
        L = lua_newstate(sandbox_alloc, state);
    }
    if (L == NULL) {
        result.status = STATUS_MEMORY;
    } else {
        lua_sethook(L, deadline_hook, LUA_MASKCOUNT, HOOK_INTERVAL);
        ScriptCall call = {
            .script = (const char *) script,
            .script_length = (size_t) script_length,
            .input = (const char *) input,
            .input_length = (size_t) input_length,
            .max_output = (size_t) max_output_bytes,
            .result = &result,
            .error_status = STATUS_INTERNAL,
        };
        lua_pushcfunction(L, call_script);
        lua_pushlightuserdata(L, &call);
        int status = lua_pcall(L, 1, 1, 0);
        if (state->timed_out || monotonic_ns() >= state->deadline_ns) {
            result.status = STATUS_TIMEOUT;
            result.output = NULL;
        } else if (status != LUA_OK) {
            result.status = classify_error(state, status, call.error_status);
            /* A numeric error object would allocate if converted to a string here. */
            if (lua_type(L, -1) == LUA_TSTRING) {
                set_message(&result, lua_tostring(L, -1));
            }
        }
    }

    jclass byte_array_class = (*env)->FindClass(env, "[B");
    jobjectArray out = (*env)->NewObjectArray(env, 4, byte_array_class, NULL);
    if (out != NULL) {
        char status_byte = (char) result.status;
        (*env)->SetObjectArrayElement(env, out, 0, to_byte_array(env, &status_byte, 1));
        if (result.output != NULL) {
            (*env)->SetObjectArrayElement(
                env, out, 1, to_byte_array(env, result.output, result.output_length)
            );
        }
        (*env)->SetObjectArrayElement(
            env, out, 2, to_byte_array(env, result.message, strlen(result.message))
        );
        if (state != NULL) {
            (*env)->SetObjectArrayElement(
                env, out, 3, to_byte_array(env, state->print_buffer, state->print_length)
            );
        }
    }

    /* The output string is owned by L, so the state is closed only after it was copied. */
    if (L != NULL) lua_close(L);
    free(state);
    if (script != NULL) (*env)->ReleaseByteArrayElements(env, script_bytes, script, JNI_ABORT);
    if (input != NULL) (*env)->ReleaseByteArrayElements(env, input_bytes, input, JNI_ABORT);
    return out;
}

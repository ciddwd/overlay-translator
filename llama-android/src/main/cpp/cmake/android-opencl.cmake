# The NDK has no OpenCL link library. Resolve API symbols at build time and use
# the device's optional public libOpenCL.so at runtime. The stub is not a target
# or an APK asset.
include(FetchContent)
FetchContent_Declare(gameocr_opencl_headers
        URL "https://codeload.github.com/KhronosGroup/OpenCL-Headers/tar.gz/refs/tags/v2025.07.22"
        URL_HASH "SHA256=98F0A3EA26B4AEC051E533CB1750DB2998AB8E82EDA97269ED6EFE66EC94A240")
if(DEFINED ENV{GAMEOCR_OPENCL_HEADERS_DIR})
    set(FETCHCONTENT_SOURCE_DIR_GAMEOCR_OPENCL_HEADERS "$ENV{GAMEOCR_OPENCL_HEADERS_DIR}")
endif()
FetchContent_Populate(gameocr_opencl_headers)

set(opencl_stub_dir "${CMAKE_CURRENT_BINARY_DIR}/opencl-link-stub")
file(MAKE_DIRECTORY "${opencl_stub_dir}")
set(opencl_stub_source "${opencl_stub_dir}/opencl.c")
file(STRINGS "${gameocr_opencl_headers_SOURCE_DIR}/CL/cl.h" opencl_declarations
        REGEX "^cl[A-Z][A-Za-z0-9_]*\\(")
set(opencl_symbols "")
foreach(declaration IN LISTS opencl_declarations)
    string(REGEX MATCH "^cl[A-Z][A-Za-z0-9_]*" symbol "${declaration}")
    string(APPEND opencl_symbols "void ${symbol}(void) { __builtin_trap(); }\n")
endforeach()
file(WRITE "${opencl_stub_source}" "${opencl_symbols}")
execute_process(
        COMMAND "${CMAKE_C_COMPILER}" --target=aarch64-linux-android33 -shared -nostdlib
                -Wl,-soname,libOpenCL.so "${opencl_stub_source}" -o "${opencl_stub_dir}/libOpenCL.so"
        COMMAND_ERROR_IS_FATAL ANY)
set(OpenCL_INCLUDE_DIR "${gameocr_opencl_headers_SOURCE_DIR}" CACHE PATH "OpenCL headers" FORCE)
set(OpenCL_LIBRARY "${opencl_stub_dir}/libOpenCL.so" CACHE FILEPATH "Build-only OpenCL link library" FORCE)
if(DEFINED ENV{GAMEOCR_PYTHON3})
    set(Python3_EXECUTABLE "$ENV{GAMEOCR_PYTHON3}" CACHE FILEPATH "OpenCL kernel embedder" FORCE)
endif()
set(GGML_OPENCL ON)

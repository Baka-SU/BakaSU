# For more information about using CMake with Android Studio, read the
# documentation: https://d.android.com/studio/projects/add-native-code.html

# Sets the minimum version of CMake required to build the native library.
cmake_minimum_required(VERSION 3.18.1)

project("kernelsu")

include(FetchContent)
FetchContent_Declare(zstd
        URL "https://github.com/meta/zstd/releases/download/v${ZSTD_VERSION}/zstd-${ZSTD_VERSION}.tar.gz"
        SOURCE_SUBDIR build/cmake
)
set(ZSTD_BUILD_PROGRAMS OFF CACHE BOOL "")
set(ZSTD_BUILD_SHARED OFF CACHE BOOL "")
set(ZSTD_BUILD_DICTBUILDER OFF CACHE BOOL "")
set(ZSTD_BUILD_TESTS OFF CACHE BOOL "")
FetchContent_MakeAvailable(zstd)

add_library(kernelsu
        SHARED
        jni.c
        ksu.c
        legacy.c
)

target_include_directories(kernelsu PRIVATE . "${zstd_SOURCE_DIR}/lib")

find_library(log-lib log)

target_link_libraries(
        kernelsu
        libzstd_static
        ${log-lib}
)

find_package(cxx REQUIRED CONFIG)
link_libraries(cxx::cxx)

add_library(adbroot SHARED adbroot.cc)
target_link_libraries(adbroot ${log-lib})

if(ANDROID_ABI STREQUAL "arm64-v8a")
    enable_language(ASM)
    set(DFROOT_DIR "${CMAKE_CURRENT_SOURCE_DIR}/dfroot")
    set(SPLICEHELPER "${CMAKE_CURRENT_BINARY_DIR}/splicehelper")

    add_custom_command(
        OUTPUT "${SPLICEHELPER}"
        COMMAND "${CMAKE_C_COMPILER}"
                --target=${CMAKE_C_COMPILER_TARGET}
                --sysroot=${CMAKE_SYSROOT}
                "${DFROOT_DIR}/splicehelper.c"
                -o "${SPLICEHELPER}"
                -nodefaultlibs -nostartfiles -ffreestanding -static
        COMMAND "${CMAKE_STRIP}" "${SPLICEHELPER}"
        DEPENDS "${DFROOT_DIR}/splicehelper.c"
        COMMENT "Building DirtyFrag splicehelper"
    )
    add_custom_target(splicehelper_bin DEPENDS "${SPLICEHELPER}")

    add_executable(dfroot
        "${DFROOT_DIR}/exp.c"
        "${DFROOT_DIR}/libcxx.S"
        "${DFROOT_DIR}/elf_parser.c"
    )
    add_dependencies(dfroot splicehelper_bin)
    target_include_directories(dfroot PRIVATE "${DFROOT_DIR}" "${CMAKE_CURRENT_BINARY_DIR}")
    set_source_files_properties("${DFROOT_DIR}/exp.c" PROPERTIES
        OBJECT_DEPENDS "${SPLICEHELPER}")
    set_target_properties(dfroot PROPERTIES
        PREFIX "lib"
        SUFFIX ".so"
        RUNTIME_OUTPUT_DIRECTORY "${CMAKE_LIBRARY_OUTPUT_DIRECTORY}")
    target_link_libraries(dfroot ${log-lib})
    target_link_options(dfroot PRIVATE -Wl,-z,max-page-size=16384)

    add_executable(bootstrap "${DFROOT_DIR}/bootstrap.c")
    set_target_properties(bootstrap PROPERTIES
        PREFIX "lib"
        SUFFIX ".so"
        RUNTIME_OUTPUT_DIRECTORY "${CMAKE_LIBRARY_OUTPUT_DIRECTORY}")
    target_link_options(bootstrap PRIVATE -Wl,-z,max-page-size=16384)
endif()

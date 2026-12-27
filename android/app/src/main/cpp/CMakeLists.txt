cmake_minimum_required(VERSION 3.22.1)
project(orbitalcatch LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Shared pure C++20 physics & simulation core from repository root
set(CORE_SRC_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../../../src")

add_library(orbitalcatch SHARED
    jni_bridge.cpp
    "${CORE_SRC_DIR}/game.cpp"
)

target_include_directories(orbitalcatch PRIVATE
    "${CORE_SRC_DIR}"
)

target_compile_options(orbitalcatch PRIVATE
    -O2
    -Wall
    -Wextra
)

# Mandatory 16 KB ELF page alignment for Google Play (Android 15+)
target_link_options(orbitalcatch PRIVATE
    "-Wl,-z,max-page-size=16384"
)

find_library(log-lib log)
target_link_libraries(orbitalcatch PRIVATE ${log-lib})

cmake_minimum_required(VERSION 3.22.1)
project("heaven_renderer" LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(
    heaven_renderer
    SHARED
    gl_context.cpp
    shader_program.cpp
    mesh_gpu_cache.cpp
    studio_renderer.cpp
    native_bridge.cpp
)

find_library(log-lib log)
find_library(android-lib android)
find_library(egl-lib EGL)
find_library(glesv3-lib GLESv3)

target_link_libraries(
    heaven_renderer
    ${log-lib}
    ${android-lib}
    ${egl-lib}
    ${glesv3-lib}
)

cmake_minimum_required(VERSION 3.22.1)
project(lrfusion CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# ncnn (BSD-3, Tencent): runs the project's own network on Vulkan or NEON. Official Android build, pinned by hash.
include(FetchContent)
FetchContent_Declare(ncnn_android
    URL https://github.com/Tencent/ncnn/releases/download/20261020/ncnn-20261020-android-vulkan.zip
    URL_HASH SHA256=6e0c5f9b397faf32b923de2ef6210af9bf375851869dceff06a8005331981086)
FetchContent_MakeAvailable(ncnn_android)
set(ncnn_DIR ${ncnn_android_SOURCE_DIR}/${ANDROID_ABI}/lib/cmake/ncnn)
find_package(ncnn REQUIRED)
# ncnn asks its users to build without exceptions and RTTI. This engine needs exceptions (running out of memory has to
# end in a retry, not in a crash) and only calls ncnn, never derives from its classes, so the request is dropped.
set_target_properties(ncnn PROPERTIES INTERFACE_COMPILE_OPTIONS "")

# armv8.2-a with fp16 and dot product: every core of the Snapdragon 8+ Gen 1 has them
if(ANDROID_ABI STREQUAL "arm64-v8a")
    set(LR_CPU -march=armv8.2-a+fp16+dotprod)
else()
    set(LR_CPU -msse4.2)  # emulator tests only
endif()

# neural/: the network, apart from the engine so that the engine can be built and tested without ncnn
add_library(lrneural STATIC neural/lrnet.cpp)
target_include_directories(lrneural PRIVATE ${ncnn_android_SOURCE_DIR}/${ANDROID_ABI}/include)
target_link_libraries(lrneural PRIVATE ncnn)
target_compile_options(lrneural PRIVATE -O3 -Wall ${LR_CPU})

# fusion/: LR Fusion 2, platform independent (tested on the host by tools/fusion-lab)
add_library(lrfusion SHARED
    fusion/align.cpp
    fusion/blend.cpp
    fusion/burst.cpp
    fusion/color.cpp
    fusion/defects.cpp
    fusion/detail.cpp
    fusion/evidence.cpp
    fusion/jpeg.cpp
    fusion/merge.cpp
    fusion/noise.cpp
    fusion/pipeline.cpp
    fusion/quality.cpp
    fusion/tone.cpp
    fusion_jni.cpp)
target_compile_options(lrfusion PRIVATE -O3 -ffast-math -Wall ${LR_CPU})

find_library(log-lib log)
target_link_libraries(lrfusion PRIVATE lrneural jnigraphics ${log-lib})
# 16 KB pages: required by newer Android versions, harmless on the others
target_link_options(lrfusion PRIVATE "-Wl,-z,max-page-size=16384")

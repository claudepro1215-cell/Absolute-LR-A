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

# neural/: kept apart because ncnn needs its own compiler flags (no RTTI, no exceptions)
add_library(lrneural STATIC neural/lrnet.cpp)
target_link_libraries(lrneural PRIVATE ncnn)
target_compile_options(lrneural PRIVATE -O3 -Wall -fno-rtti -fno-exceptions)

# fusion/: LR Fusion 2, platform independent (tested on the host by tools/fusion-lab)
add_library(lrfusion SHARED
    fusion/align.cpp
    fusion/burst.cpp
    fusion/color.cpp
    fusion/detail.cpp
    fusion/jpeg.cpp
    fusion/merge.cpp
    fusion/pipeline.cpp
    fusion/tone.cpp
    fusion_jni.cpp)
# armv8.2-a with fp16 and dot product: every core of the Snapdragon 8+ Gen 1 has them
target_compile_options(lrfusion PRIVATE -O3 -ffast-math -Wall -march=armv8.2-a+fp16+dotprod)

find_library(log-lib log)
target_link_libraries(lrfusion PRIVATE lrneural ${log-lib})
# 16 KB pages: required by newer Android versions, harmless on the others
target_link_options(lrfusion PRIVATE "-Wl,-z,max-page-size=16384")

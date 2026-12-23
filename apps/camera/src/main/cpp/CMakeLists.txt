cmake_minimum_required(VERSION 3.22.1)
project(lrfusion CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# armv8.2-a with fp16 and dot product: every core of the Snapdragon 8+ Gen 1 has them
if(ANDROID_ABI STREQUAL "arm64-v8a")
    set(LR_CPU -march=armv8.2-a+fp16+dotprod)
else()
    set(LR_CPU -msse4.2)  # emulator tests only
endif()

# fusion/: LR Photon, the RAW engine, platform independent (tested on the host by tools/fusion-lab)
add_library(lrfusion SHARED
    fusion/align.cpp
    fusion/burst.cpp
    fusion/color.cpp
    fusion/defects.cpp
    fusion/denoise.cpp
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
target_link_libraries(lrfusion PRIVATE ${log-lib})
# 16 KB pages: required by newer Android versions, harmless on the others
target_link_options(lrfusion PRIVATE "-Wl,-z,max-page-size=16384")

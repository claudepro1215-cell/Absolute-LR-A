cmake_minimum_required(VERSION 3.22.1)
project(lrengine CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# lr_engine.cpp: YUV burst engine (fallback when the camera exposes no RAW) and Live helpers.
# raw/: RAW engine (LR Fusion) — merge, demosaic, colour, tone, looks.
add_library(lrengine SHARED
    lr_engine.cpp
    raw/lr_raw_merge.cpp
    raw/lr_raw_render.cpp
    raw/raw_jni.cpp)

# -O3 lets clang auto-vectorise the inner loops for NEON on arm64.
target_compile_options(lrengine PRIVATE -O3 -fno-rtti -Wall)

find_library(log-lib log)
find_library(jnigraphics-lib jnigraphics)
target_link_libraries(lrengine ${log-lib} ${jnigraphics-lib})

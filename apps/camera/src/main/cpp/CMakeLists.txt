cmake_minimum_required(VERSION 3.22.1)
project(lrengine CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(lrengine SHARED lr_engine.cpp)

# -O3 lets clang auto-vectorise the inner loops for NEON on arm64.
target_compile_options(lrengine PRIVATE -O3 -fno-exceptions -fno-rtti -Wall)

find_library(log-lib log)
find_library(jnigraphics-lib jnigraphics)
target_link_libraries(lrengine ${log-lib} ${jnigraphics-lib})

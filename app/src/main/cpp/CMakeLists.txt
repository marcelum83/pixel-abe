cmake_minimum_required(VERSION 3.22.1)
project(pixelabe_engine LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

find_package(oboe REQUIRED CONFIG)
find_library(log-lib log)

add_library(pixelabe_engine SHARED
    jni_bridge.cpp
    engine/AudioEngine.cpp
)

target_include_directories(pixelabe_engine PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}
)

target_link_libraries(pixelabe_engine
    oboe::oboe
    ${log-lib}
)

cmake_minimum_required(VERSION 3.22.1)
project(halovyn)

add_library(halovyn SHARED native_mix.cpp native_core.cpp)
add_library(halovyn_pcm SHARED native_pcm.cpp)
add_library(halovyn_dsd SHARED native_dsd.cpp)

foreach(lib halovyn halovyn_pcm halovyn_dsd)
    target_link_options(${lib} PRIVATE "-Wl,-z,max-page-size=16384")
endforeach()

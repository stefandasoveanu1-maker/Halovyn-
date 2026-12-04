cmake_minimum_required(VERSION 3.22.1)
project(halovyn)

add_library(halovyn SHARED native_mix.cpp native_core.cpp)
target_link_options(halovyn PRIVATE "-Wl,-z,max-page-size=16384")

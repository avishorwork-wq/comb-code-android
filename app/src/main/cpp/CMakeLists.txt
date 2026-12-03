cmake_minimum_required(VERSION 3.22)
project(combcore)
add_library(combcore SHARED jni.cpp)
target_link_libraries(combcore log)

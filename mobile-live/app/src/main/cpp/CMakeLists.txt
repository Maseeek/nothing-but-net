cmake_minimum_required(VERSION 3.22)
project(nbn CXX)

add_subdirectory(${CMAKE_CURRENT_SOURCE_DIR}/../../../../engine engine)
add_library(nbn SHARED jni.cpp)
target_link_libraries(nbn PRIVATE nbn_engine)
target_compile_options(nbn PRIVATE -O3 -Wall -Wextra)

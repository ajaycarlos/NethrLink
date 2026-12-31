cmake_minimum_required(VERSION 3.20)
project(NethrLink VERSION 11.9.0 LANGUAGES CXX)

option(NETHRLINK_BUILD_DESKTOP "Build NethrLink Desktop application" ON)
option(NETHRLINK_BUILD_TESTS "Build NethrLink unit tests" ON)

add_subdirectory(core)

if(NETHRLINK_BUILD_DESKTOP AND EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/desktop/CMakeLists.txt")
    add_subdirectory(desktop)
endif()

if(NETHRLINK_BUILD_TESTS)
    enable_testing()
    add_subdirectory(tests)
endif()

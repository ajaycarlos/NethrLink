cmake_minimum_required(VERSION 3.20)
project(nethrlink_core LANGUAGES CXX)

add_library(nethrlink_core STATIC
    src/crypto.cpp
    src/protocol.cpp
    src/workspace.cpp
    src/state_machine.cpp
)

target_include_directories(nethrlink_core
    PUBLIC
        ${CMAKE_CURRENT_SOURCE_DIR}/include
)

target_compile_features(nethrlink_core PUBLIC cxx_std_20)

if(MSVC)
    target_compile_options(nethrlink_core PRIVATE /W4)
else()
    target_compile_options(nethrlink_core PRIVATE -Wall -Wextra -Wpedantic)
endif()

if(WIN32)
    target_link_libraries(nethrlink_core PUBLIC bcrypt)
endif()

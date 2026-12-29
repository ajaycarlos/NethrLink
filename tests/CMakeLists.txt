include(FetchContent)

FetchContent_Declare(
    Catch2
    GIT_REPOSITORY https://github.com/catchorg/Catch2.git
    GIT_TAG        v3.7.1
    GIT_SHALLOW    TRUE
)
FetchContent_MakeAvailable(Catch2)

add_executable(nethrlink_core_tests
    core/test_workspace.cpp
    core/test_state_machine.cpp
    core/test_protocol_crypto.cpp
    core/test_canvas_viewport.cpp
)

target_include_directories(nethrlink_core_tests
    PRIVATE
        ${CMAKE_SOURCE_DIR}/desktop/src
)

target_link_libraries(nethrlink_core_tests
    PRIVATE
        nethrlink_core
        Catch2::Catch2WithMain
)

include(CTest)
list(APPEND CMAKE_MODULE_PATH ${catch2_SOURCE_DIR}/extras)
include(Catch)
catch_discover_tests(nethrlink_core_tests)

if(UNIX AND NOT APPLE)
    add_executable(nethrlink_linux_tests
        linux/test_single_instance.cpp
        linux/test_usb_transport.cpp
        ${CMAKE_SOURCE_DIR}/desktop/src/platform/single_instance_linux.cpp
        ${CMAKE_SOURCE_DIR}/desktop/src/net/usb_transport.cpp
    )
    target_include_directories(nethrlink_linux_tests
        PRIVATE
            ${CMAKE_SOURCE_DIR}/desktop/src
    )
    target_link_libraries(nethrlink_linux_tests
        PRIVATE
            nethrlink_core
            Catch2::Catch2WithMain
    )
    catch_discover_tests(nethrlink_linux_tests)
endif()

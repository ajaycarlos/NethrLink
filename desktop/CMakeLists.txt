cmake_minimum_required(VERSION 3.20)
project(nethrlink_desktop VERSION ${CMAKE_PROJECT_VERSION} LANGUAGES C CXX)

include(FetchContent)

# Fetch SDL2 statically so Linux AppImage/deb and Windows x64/x86 builds stay self-contained
set(SDL_SHARED OFF CACHE BOOL "" FORCE)
set(SDL_STATIC ON CACHE BOOL "" FORCE)
set(SDL_TEST OFF CACHE BOOL "" FORCE)
set(SDL_VULKAN OFF CACHE BOOL "" FORCE)
set(SDL_AUDIO OFF CACHE BOOL "" FORCE)
set(SDL_JOYSTICK OFF CACHE BOOL "" FORCE)
set(SDL_HAPTIC OFF CACHE BOOL "" FORCE)
set(SDL_HIDAPI OFF CACHE BOOL "" FORCE)
set(SDL_POWER OFF CACHE BOOL "" FORCE)
set(SDL_SENSOR OFF CACHE BOOL "" FORCE)

FetchContent_Declare(
    SDL2
    GIT_REPOSITORY https://github.com/libsdl-org/SDL.git
    GIT_TAG        release-2.30.10
    GIT_SHALLOW    TRUE
)

FetchContent_Declare(
    imgui
    GIT_REPOSITORY https://github.com/ocornut/imgui.git
    GIT_TAG        v1.91.5
    GIT_SHALLOW    TRUE
)

FetchContent_Declare(
    qrcodegen
    GIT_REPOSITORY https://github.com/nayuki/QR-Code-generator.git
    GIT_TAG        v1.8.0
    GIT_SHALLOW    TRUE
)

FetchContent_MakeAvailable(SDL2 imgui qrcodegen)

add_library(imgui_sdl2 STATIC
    ${imgui_SOURCE_DIR}/imgui.cpp
    ${imgui_SOURCE_DIR}/imgui_draw.cpp
    ${imgui_SOURCE_DIR}/imgui_tables.cpp
    ${imgui_SOURCE_DIR}/imgui_widgets.cpp
    ${imgui_SOURCE_DIR}/backends/imgui_impl_sdl2.cpp
    ${imgui_SOURCE_DIR}/backends/imgui_impl_opengl3.cpp
)
target_include_directories(imgui_sdl2 PUBLIC
    ${imgui_SOURCE_DIR}
    ${imgui_SOURCE_DIR}/backends
)
target_link_libraries(imgui_sdl2 PUBLIC SDL2::SDL2-static)
if(UNIX AND NOT APPLE)
    target_link_libraries(imgui_sdl2 PUBLIC GL)
elseif(WIN32)
    target_link_libraries(imgui_sdl2 PUBLIC opengl32)
endif()

add_library(qrcodegen_cpp STATIC
    ${qrcodegen_SOURCE_DIR}/cpp/qrcodegen.cpp
)
target_include_directories(qrcodegen_cpp PUBLIC ${qrcodegen_SOURCE_DIR}/cpp)

set(DESKTOP_SOURCES
    src/main.cpp
    src/app.cpp
    src/net/adb_manager.cpp
    src/net/usb_transport.cpp
    src/ui/theme.cpp
    src/ui/icons.cpp
    src/ui/canvas_view.cpp
    src/ui/panels.cpp
    src/ui/qr_renderer.cpp
)

if(WIN32)
    list(APPEND DESKTOP_SOURCES
        src/platform/input_hook_win32.cpp
        src/platform/single_instance_win32.cpp
        src/platform/tray_win32.cpp
        resources/nethrlink.rc
    )
else()
    list(APPEND DESKTOP_SOURCES
        src/platform/input_hook_linux.cpp
        src/platform/single_instance_linux.cpp
        src/platform/tray_linux.cpp
    )
endif()

add_executable(nethrlink ${DESKTOP_SOURCES})

if(WIN32)
    set_target_properties(nethrlink PROPERTIES WIN32_EXECUTABLE TRUE)
endif()

target_include_directories(nethrlink PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/src
)

target_link_libraries(nethrlink PRIVATE
    nethrlink_core
    imgui_sdl2
    qrcodegen_cpp
    SDL2::SDL2main
    SDL2::SDL2-static
)

target_compile_definitions(nethrlink PRIVATE
    NETHRLINK_VERSION="${CMAKE_PROJECT_VERSION}"
)

if(WIN32)
    target_compile_definitions(nethrlink PRIVATE
        _WIN32_WINNT=0x0601
        WINVER=0x0601
        NOMINMAX
    )
    target_link_libraries(nethrlink PRIVATE
        ws2_32
        iphlpapi
        opengl32
        shell32
        user32
        gdi32
        advapi32
        ole32
        bcrypt
    )
    if(MINGW)
        target_link_options(nethrlink PRIVATE -static -static-libgcc -static-libstdc++ -mwindows)
    endif()
else()
    find_package(PkgConfig REQUIRED)
    pkg_check_modules(X11_DEPS REQUIRED x11 xfixes xtst xi xrandr gl)
    pkg_check_modules(TRAY_DEPS gtk+-3.0 ayatana-appindicator3-0.1)
    pkg_check_modules(GIO_DEPS gio-2.0)

    target_include_directories(nethrlink PRIVATE ${X11_DEPS_INCLUDE_DIRS})
    target_link_libraries(nethrlink PRIVATE ${X11_DEPS_LIBRARIES} pthread dl)

    if(TRAY_DEPS_FOUND)
        target_compile_definitions(nethrlink PRIVATE NETHRLINK_HAS_APPINDICATOR=1)
        target_include_directories(nethrlink PRIVATE ${TRAY_DEPS_INCLUDE_DIRS})
        target_link_libraries(nethrlink PRIVATE ${TRAY_DEPS_LIBRARIES})
    endif()

    if(GIO_DEPS_FOUND)
        target_compile_definitions(nethrlink PRIVATE NETHRLINK_HAS_GIO=1)
        target_include_directories(nethrlink PRIVATE ${GIO_DEPS_INCLUDE_DIRS})
        target_link_libraries(nethrlink PRIVATE ${GIO_DEPS_LIBRARIES})
    endif()
endif()

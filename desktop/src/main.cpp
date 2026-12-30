#include "app.hpp"

#include <SDL.h>

#include <cstdio>
#include <cstdlib>
#include <filesystem>
#include <string>
#include <vector>

#ifdef _WIN32
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>
#endif

namespace fs = std::filesystem;

namespace {

std::string resolve_assets_dir(const char* argv0) {
    std::vector<fs::path> candidates;
    if (const char* env_assets = std::getenv("NETHRLINK_ASSETS_DIR")) {
        if (env_assets[0] != '\0') {
            candidates.emplace_back(env_assets);
        }
    }
    if (const char* appdir = std::getenv("APPDIR")) {
        if (appdir[0] != '\0') {
            candidates.push_back(fs::path(appdir) / "usr" / "share" / "nethrlink" / "assets");
        }
    }

    auto add_exe_relative = [&](const fs::path& exe_path) {
        fs::path exe_dir = exe_path.parent_path();
        if (exe_dir.empty()) return;
        candidates.push_back(exe_dir / "assets");
        candidates.push_back(exe_dir / ".." / "share" / "nethrlink" / "assets");
        candidates.push_back(exe_dir / ".." / "assets");
        candidates.push_back(exe_dir / ".." / ".." / "assets");
    };

#ifndef _WIN32
    {
        std::error_code ec;
        fs::path self_exe = fs::read_symlink("/proc/self/exe", ec);
        if (!ec && !self_exe.empty()) {
            add_exe_relative(self_exe);
        }
    }
#endif

    if (argv0 && argv0[0] != '\0') {
        add_exe_relative(fs::path(argv0));
    }
    candidates.push_back(fs::current_path() / "assets");
    candidates.push_back("/usr/share/nethrlink/assets");
    candidates.push_back("/usr/local/share/nethrlink/assets");

    for (const auto& c : candidates) {
        std::error_code ec;
        if (fs::exists(c / "fonts" / "PlusJakartaSans-Bold.ttf", ec) ||
            fs::exists(c / "fonts" / "Inter-Regular.ttf", ec) ||
            fs::exists(c / "icons" / "nethrlink.png", ec)) {
            return fs::weakly_canonical(c, ec).string();
        }
    }
    return (fs::current_path() / "assets").string();
}

} // namespace

int main(int argc, char* argv[]) {
    bool start_minimized = false;
    bool verbose = false;
    if (const char* env_v = std::getenv("NETHRLINK_VERBOSE")) {
        if (env_v[0] == '1' || env_v[0] == 'y' || env_v[0] == 'Y') verbose = true;
    }
    for (int i = 1; i < argc; ++i) {
        std::string arg = argv[i];
        if (arg == "--version" || arg == "-V") {
            std::printf("NethrLink %s\n", NETHRLINK_VERSION);
            return 0;
        } else if (arg == "--minimized" || arg == "--tray") {
            start_minimized = true;
        } else if (arg == "--verbose" || arg == "-v") {
            verbose = true;
        }
    }

    std::string assets_dir = resolve_assets_dir(argc > 0 ? argv[0] : "");
    nethrlink::desktop::DesktopApp app(assets_dir, start_minimized, verbose);
    return app.run();
}

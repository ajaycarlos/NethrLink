#include "app.hpp"

#include <SDL.h>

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
    if (argv0 && argv0[0] != '\0') {
        fs::path exe_dir = fs::path(argv0).parent_path();
        candidates.push_back(exe_dir / "assets");
        candidates.push_back(exe_dir / ".." / "share" / "nethrlink" / "assets");
        candidates.push_back(exe_dir / ".." / "assets");
        candidates.push_back(exe_dir / ".." / ".." / "assets");
    }
    candidates.push_back(fs::current_path() / "assets");
    candidates.push_back("/usr/share/nethrlink/assets");

    for (const auto& c : candidates) {
        std::error_code ec;
        if (fs::exists(c / "fonts" / "Inter-Regular.ttf", ec) ||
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
        if (arg == "--minimized" || arg == "--tray") {
            start_minimized = true;
        } else if (arg == "--verbose" || arg == "-v") {
            verbose = true;
        }
    }

    std::string assets_dir = resolve_assets_dir(argc > 0 ? argv[0] : "");
    nethrlink::desktop::DesktopApp app(assets_dir, start_minimized, verbose);
    return app.run();
}

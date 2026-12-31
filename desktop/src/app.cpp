#include "app.hpp"
#include "ui/logo_rgba.hpp"

#include <SDL.h>
#include <SDL_opengl.h>
#include "imgui.h"
#include "imgui_impl_opengl3.h"
#include "imgui_impl_sdl2.h"

#include <algorithm>
#include <chrono>
#include <cmath>
#include <csignal>
#include <cstdarg>
#include <cstdio>
#include <cstdlib>
#include <filesystem>
#include <fstream>
#include <sstream>
#include <tuple>
#include <utility>

#ifdef _WIN32
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>
#include <shellapi.h>
#else
#include <SDL_syswm.h>
#include <X11/Xatom.h>
#include <X11/Xlib.h>
#ifdef None
#undef None
#endif
#ifdef Status
#undef Status
#endif
#ifdef Success
#undef Success
#endif
#include <sys/types.h>
#include <sys/wait.h>
#include <unistd.h>
#endif

namespace fs = std::filesystem;

namespace {
volatile sig_atomic_t g_sig_quit_requested = 0;

void handle_termination_signal(int) {
    g_sig_quit_requested = 1;
}

uint64_t now_epoch_ms() {
    using namespace std::chrono;
    return static_cast<uint64_t>(duration_cast<milliseconds>(system_clock::now().time_since_epoch()).count());
}

#ifndef _WIN32
std::string to_file_uri(const std::string& abs_path) {
    static constexpr char kHex[] = "0123456789ABCDEF";
    std::string uri = "file://";
    for (unsigned char c : abs_path) {
        if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') ||
            c == '/' || c == '-' || c == '_' || c == '.' || c == '~') {
            uri.push_back(static_cast<char>(c));
        } else {
            uri.push_back('%');
            uri.push_back(kHex[(c >> 4) & 0x0F]);
            uri.push_back(kHex[c & 0x0F]);
        }
    }
    return uri;
}

bool spawn_wait_ok(const char* prog, const std::vector<std::string>& args) {
    pid_t pid = ::fork();
    if (pid < 0) return false;
    if (pid == 0) {
        std::vector<char*> argv;
        argv.reserve(args.size() + 2);
        argv.push_back(const_cast<char*>(prog));
        for (const auto& a : args) {
            argv.push_back(const_cast<char*>(a.c_str()));
        }
        argv.push_back(nullptr);
        ::execvp(prog, argv.data());
        ::_exit(127);
    }
    int status = 0;
    if (::waitpid(pid, &status, 0) < 0) return false;
    return WIFEXITED(status) && WEXITSTATUS(status) == 0;
}
#endif

#ifndef _WIN32
struct X11XdndState {
    bool initialized = false;
    Display* display = nullptr;
    Atom xdnd_enter = 0;
    Atom xdnd_position = 0;
    Atom xdnd_leave = 0;
    Atom xdnd_drop = 0;
    Atom xdnd_type_list = 0;
    Atom uri_list = 0;
    Window active_source = 0;
    bool has_file_uri = false;
};

int ignore_x11_bad_window_error(Display*, XErrorEvent*) {
    return 0;
}

bool x11_xdnd_source_has_uri_list(Display* dpy, Window source, Atom type_list_atom, Atom uri_list_atom, const long data_l[5]) {
    if (!dpy || source == 0 || uri_list_atom == 0) return false;
    const bool use_list = (data_l[1] & 1L) != 0;
    if (!use_list) {
        return static_cast<Atom>(data_l[2]) == uri_list_atom ||
               static_cast<Atom>(data_l[3]) == uri_list_atom ||
               static_cast<Atom>(data_l[4]) == uri_list_atom;
    }
    if (type_list_atom == 0) return true;
    auto prev_handler = XSetErrorHandler(ignore_x11_bad_window_error);
    Atom actual_type = 0;
    int actual_format = 0;
    unsigned long nitems = 0;
    unsigned long bytes_after = 0;
    unsigned char* prop = nullptr;
    int rc = XGetWindowProperty(
        dpy, source, type_list_atom, 0, 128, False, XA_ATOM,
        &actual_type, &actual_format, &nitems, &bytes_after, &prop
    );
    XSetErrorHandler(prev_handler);
    bool found = false;
    if (rc == 0 && prop && actual_format == 32) {
        const auto* atoms = reinterpret_cast<const Atom*>(prop);
        for (unsigned long i = 0; i < nitems; ++i) {
            if (atoms[i] == uri_list_atom) {
                found = true;
                break;
            }
        }
    }
    if (prop) XFree(prop);
    return found;
}

bool x11_pointer_button_down(Display* dpy, Window root) {
    if (!dpy || root == 0) return false;
    Window out_root = 0, out_child = 0;
    int rx = 0, ry = 0, wx = 0, wy = 0;
    unsigned int mask = 0;
    if (!XQueryPointer(dpy, root, &out_root, &out_child, &rx, &ry, &wx, &wy, &mask)) {
        return false;
    }
    return (mask & (Button1Mask | Button2Mask | Button3Mask)) != 0;
}
#endif

void open_file_native(const std::string& raw_path) {
    if (raw_path.empty()) return;
    std::error_code ec;
    fs::path p = fs::absolute(fs::path(raw_path), ec);
    if (ec) return;
    if (fs::is_symlink(p, ec) || !fs::is_regular_file(p, ec)) return;
#ifdef _WIN32
    std::string ps = p.string();
    int wlen = MultiByteToWideChar(CP_UTF8, 0, ps.c_str(), -1, nullptr, 0);
    if (wlen > 0) {
        std::wstring wp(static_cast<size_t>(wlen), L'\0');
        MultiByteToWideChar(CP_UTF8, 0, ps.c_str(), -1, wp.data(), wlen);
        ShellExecuteW(nullptr, L"open", wp.c_str(), nullptr, nullptr, SW_SHOWNORMAL);
    }
#else
    // Direct execvp invocation — zero shell injection risk.
    spawn_wait_ok("xdg-open", {p.string()});
#endif
}

std::string sanitize_tsv_field(const std::string& in) {
    std::string out;
    out.reserve(in.size());
    for (char c : in) {
        if (c == '\t' || c == '\r' || c == '\n') out.push_back(' ');
        else out.push_back(c);
    }
    return out;
}

void reveal_file_native(const std::string& raw_path) {
    if (raw_path.empty()) return;
    std::error_code ec;
    fs::path p = fs::absolute(fs::path(raw_path), ec);
    if (ec) return;
    const bool exists = fs::exists(p, ec);
    const fs::path parent = p.parent_path();
#ifdef _WIN32
    std::string arg = exists ? ("/select,\"" + p.string() + "\"") : ("\"" + parent.string() + "\"");
    int wlen = MultiByteToWideChar(CP_UTF8, 0, arg.c_str(), -1, nullptr, 0);
    if (wlen > 0) {
        std::wstring warg(static_cast<size_t>(wlen), L'\0');
        MultiByteToWideChar(CP_UTF8, 0, arg.c_str(), -1, warg.data(), wlen);
        ShellExecuteW(nullptr, L"open", L"explorer.exe", warg.c_str(), nullptr, SW_SHOWNORMAL);
    }
#else
    if (exists) {
        std::string uri_arg = "array:string:" + to_file_uri(p.string());
        if (spawn_wait_ok("dbus-send", {
                "--session",
                "--print-reply",
                "--dest=org.freedesktop.FileManager1",
                "/org/freedesktop/FileManager1",
                "org.freedesktop.FileManager1.ShowItems",
                uri_arg,
                "string:"
            })) {
            return;
        }
    }
    if (!parent.empty() && fs::exists(parent, ec)) {
        spawn_wait_ok("xdg-open", {parent.string()});
    }
#endif
}
} // namespace

namespace nethrlink::desktop {

DesktopApp::DesktopApp(std::string assets_dir, bool start_minimized, bool verbose)
    : assets_dir_(std::move(assets_dir))
    , verbose_(verbose)
    , cli_verbose_(verbose)
    , state_machine_(workspace_)
    , window_visible_(!start_minimized) {
    config_.start_minimized = start_minimized;
    config_.verbose_diagnostics = verbose;
}

DesktopApp::~DesktopApp() = default;

void DesktopApp::append_diag_log(const std::string& line) {
    std::lock_guard<std::mutex> lk(log_mtx_);
    diagnostic_logs_.push_back(line);
    if (diagnostic_logs_.size() > 200) {
        diagnostic_logs_.erase(diagnostic_logs_.begin(), diagnostic_logs_.begin() + (diagnostic_logs_.size() - 200));
    }
}

void DesktopApp::log_verbose(const char* fmt, ...) const {
    char buf[1024]{};
    va_list args;
    va_start(args, fmt);
    std::vsnprintf(buf, sizeof(buf), fmt, args);
    va_end(args);

    {
        std::lock_guard<std::mutex> lk(log_mtx_);
        diagnostic_logs_.emplace_back(std::string("[INFO] ") + buf);
        if (diagnostic_logs_.size() > 200) {
            diagnostic_logs_.erase(diagnostic_logs_.begin(), diagnostic_logs_.begin() + (diagnostic_logs_.size() - 200));
        }
    }

    if (!verbose_ && !config_.verbose_diagnostics) return;
    std::fprintf(stderr, "[NethrLink] %s\n", buf);
    std::fflush(stderr);
}

std::string DesktopApp::startup_log_path() const {
#ifdef _WIN32
    const char* appdata = std::getenv("APPDATA");
    fs::path dir = appdata ? (fs::path(appdata) / "NethrLink") : fs::current_path();
#else
    const char* home = std::getenv("HOME");
    fs::path dir = home ? (fs::path(home) / ".config" / "nethrlink") : fs::current_path();
#endif
    std::error_code ec;
    fs::create_directories(dir, ec);
    return (dir / "startup.log").string();
}

void DesktopApp::log_startup_error(const char* fmt, ...) const {
    char buf[1024]{};
    va_list args;
    va_start(args, fmt);
    std::vsnprintf(buf, sizeof(buf), fmt, args);
    va_end(args);

    std::fprintf(stderr, "[NethrLink][Error] %s\n", buf);
    std::fflush(stderr);

    {
        std::lock_guard<std::mutex> lk(log_mtx_);
        diagnostic_logs_.emplace_back(std::string("[ERROR] ") + buf);
        if (diagnostic_logs_.size() > 200) {
            diagnostic_logs_.erase(diagnostic_logs_.begin(), diagnostic_logs_.begin() + (diagnostic_logs_.size() - 200));
        }
    }

    std::ofstream ofs(startup_log_path(), std::ios::app);
    if (ofs) {
        ofs << "[NethrLink][Error] " << buf << "\n";
    }
}

std::string DesktopApp::config_file_path() const {
#ifdef _WIN32
    const char* appdata = std::getenv("APPDATA");
    fs::path dir = appdata ? (fs::path(appdata) / "NethrLink") : fs::current_path();
#else
    const char* home = std::getenv("HOME");
    fs::path dir = home ? (fs::path(home) / ".config" / "nethrlink") : fs::current_path();
#endif
    std::error_code ec;
    fs::create_directories(dir, ec);
    return (dir / "layout.cfg").string();
}

std::string DesktopApp::prefs_file_path() const {
#ifdef _WIN32
    const char* appdata = std::getenv("APPDATA");
    fs::path dir = appdata ? (fs::path(appdata) / "NethrLink") : fs::current_path();
#else
    const char* home = std::getenv("HOME");
    fs::path dir = home ? (fs::path(home) / ".config" / "nethrlink") : fs::current_path();
#endif
    std::error_code ec;
    fs::create_directories(dir, ec);
    return (dir / "config.cfg").string();
}

std::string DesktopApp::history_file_path() const {
#ifdef _WIN32
    const char* appdata = std::getenv("APPDATA");
    fs::path dir = appdata ? (fs::path(appdata) / "NethrLink") : fs::current_path();
#else
    const char* home = std::getenv("HOME");
    fs::path dir = home ? (fs::path(home) / ".config" / "nethrlink") : fs::current_path();
#endif
    std::error_code ec;
    fs::create_directories(dir, ec);
    return (dir / "transfer_history.tsv").string();
}

void DesktopApp::save_transfer_history() const {
    std::ofstream ofs(history_file_path(), std::ios::trunc);
    if (!ofs) return;
    for (const auto& h : transfer_history_) {
        ofs << h.timestamp_ms << '\t'
            << (h.direction == FileTransferDirection::Outgoing ? 'S' : 'R') << '\t'
            << sanitize_tsv_field(h.device_name) << '\t'
            << sanitize_tsv_field(h.file_name) << '\t'
            << h.total_bytes << '\t'
            << (h.completed ? 1 : 0) << '\t'
            << sanitize_tsv_field(h.local_path) << '\n';
    }
}

void DesktopApp::load_transfer_history() {
    transfer_history_.clear();
    std::ifstream ifs(history_file_path());
    if (!ifs) return;
    std::string line;
    while (std::getline(ifs, line) && transfer_history_.size() < 200) {
        if (line.empty()) continue;
        std::vector<std::string> cols;
        size_t start = 0;
        while (start <= line.size()) {
            size_t tab = line.find('\t', start);
            if (tab == std::string::npos) {
                cols.push_back(line.substr(start));
                break;
            }
            cols.push_back(line.substr(start, tab - start));
            start = tab + 1;
        }
        if (cols.size() < 6) continue;
        TransferHistoryEntry entry;
        try {
            entry.timestamp_ms = static_cast<uint64_t>(std::stoull(cols[0]));
            entry.direction = (cols[1] == "R") ? FileTransferDirection::Incoming : FileTransferDirection::Outgoing;
            entry.device_name = cols[2];
            entry.file_name = cols[3];
            entry.total_bytes = static_cast<uint64_t>(std::stoull(cols[4]));
            entry.completed = (cols[5] == "1");
            if (cols.size() >= 7) entry.local_path = cols[6];
            transfer_history_.push_back(std::move(entry));
        } catch (...) {
        }
    }
}

void DesktopApp::record_transfer_history(const FileTransferStatus& st) {
    if (!st.completed && !st.failed) return;
    TransferHistoryEntry entry{
        .timestamp_ms = st.timestamp_ms > 0 ? st.timestamp_ms : now_epoch_ms(),
        .direction = st.direction,
        .device_name = st.device_name.empty() ? st.device_id : st.device_name,
        .file_name = st.file_name,
        .total_bytes = st.total_bytes > 0 ? st.total_bytes : st.bytes_transferred,
        .completed = st.completed,
        .local_path = st.local_path
    };
    transfer_history_.insert(transfer_history_.begin(), std::move(entry));
    if (transfer_history_.size() > 200) {
        transfer_history_.resize(200);
    }
    save_transfer_history();
}

void DesktopApp::clear_transfer_history() {
    transfer_history_.clear();
    save_transfer_history();
}

void DesktopApp::save_prefs() {
    std::ofstream ofs(prefs_file_path(), std::ios::trunc);
    if (ofs) {
        ofs << "onboarding_completed=" << (config_.onboarding_completed ? 1 : 0) << "\n";
        ofs << "clipboard_sync=" << (config_.clipboard_sync ? 1 : 0) << "\n";
        ofs << "minimize_to_tray=" << (config_.minimize_to_tray ? 1 : 0) << "\n";
        ofs << "start_minimized=" << (config_.start_minimized ? 1 : 0) << "\n";
        ofs << "dev_mode=" << (config_.dev_mode ? 1 : 0) << "\n";
        ofs << "verbose_diagnostics=" << (config_.verbose_diagnostics ? 1 : 0) << "\n";
        ofs << "suppress_drag_device_hint=" << (config_.suppress_drag_device_hint ? 1 : 0) << "\n";
        ofs << "device_position_chosen=" << (config_.device_position_chosen ? 1 : 0) << "\n";
        ofs << "preferred_placement=" << placement_side_to_string(config_.preferred_placement) << "\n";
        ofs << "cursor_fill_argb=" << config_.cursor_fill_argb << "\n";
        ofs << "cursor_border_argb=" << config_.cursor_border_argb << "\n";
        ofs << "cursor_style_rev=" << config_.cursor_style_rev << "\n";
        ofs << "cursor_style_origin=" << config_.cursor_style_origin << "\n";
        ofs << "cursor_style_scope=" << (config_.cursor_style_scope.empty() ? "global" : config_.cursor_style_scope) << "\n";
    }
}

void DesktopApp::load_prefs() {
    std::ifstream ifs(prefs_file_path());
    if (!ifs) return;
    std::string line;
    while (std::getline(ifs, line)) {
        auto eq = line.find('=');
        if (eq == std::string::npos) continue;
        std::string key = line.substr(0, eq);
        std::string val = line.substr(eq + 1);
        if (key == "onboarding_completed") config_.onboarding_completed = (val == "1");
        else if (key == "clipboard_sync") config_.clipboard_sync = (val != "0");
        else if (key == "minimize_to_tray") config_.minimize_to_tray = (val != "0");
        else if (key == "start_minimized") config_.start_minimized = (val == "1");
        else if (key == "dev_mode") config_.dev_mode = (val == "1");
        else if (key == "verbose_diagnostics") config_.verbose_diagnostics = (val == "1");
        else if (key == "suppress_drag_device_hint") config_.suppress_drag_device_hint = (val == "1");
        else if (key == "device_position_chosen") config_.device_position_chosen = (val == "1");
        else if (key == "preferred_placement") config_.preferred_placement = parse_placement_side(val);
        else if (key == "cursor_fill_argb") {
            try { config_.cursor_fill_argb = static_cast<uint32_t>(std::stoul(val)); } catch (...) {}
        } else if (key == "cursor_border_argb") {
            try { config_.cursor_border_argb = static_cast<uint32_t>(std::stoul(val)); } catch (...) {}
        } else if (key == "cursor_style_rev") {
            try { config_.cursor_style_rev = static_cast<uint64_t>(std::stoull(val)); } catch (...) {}
        } else if (key == "cursor_style_origin") {
            config_.cursor_style_origin = val;
        } else if (key == "cursor_style_scope") {
            config_.cursor_style_scope = val.empty() ? "global" : val;
        }
    }
    if (cli_verbose_) {
        config_.verbose_diagnostics = true;
    }
}

void DesktopApp::save_layout() {
    std::ofstream ofs(config_file_path(), std::ios::trunc);
    if (ofs) {
        ofs << workspace_.serialize_layout();
    }
}

void DesktopApp::load_layout(const std::string& only_screen_id) {
    std::ifstream ifs(config_file_path());
    if (!ifs) return;
    std::ostringstream oss;
    oss << ifs.rdbuf();
    WorkspaceEngine saved;
    if (!saved.deserialize_layout(oss.str())) return;

    for (const auto& sn : saved.screens()) {
        if (!only_screen_id.empty() && sn.id != only_screen_id) continue;
        if (auto* existing = workspace_.find_screen(sn.id)) {
            if (!existing->is_pc) {
                existing->x = sn.x;
                existing->y = sn.y;
                existing->orientation = sn.orientation;
            }
            existing->active_edges = sn.active_edges;
        }
    }
}

void DesktopApp::ensure_screen_attached(const std::string& device_id) {
    ScreenNode* target = workspace_.find_screen(device_id);
    if (!target || target->is_pc) return;

    const ScreenNode* primary_pc = nullptr;
    for (const auto& s : workspace_.screens()) {
        if (s.is_pc) {
            primary_pc = &s;
            break;
        }
    }
    if (!primary_pc) return;

    bool adjacent_to_pc = false;
    for (const auto& s : workspace_.screens()) {
        if (!s.is_pc) continue;
        const double gap_x = std::min({
            std::abs(target->x - s.right()),
            std::abs(target->right() - s.x)
        });
        const double gap_y = std::min({
            std::abs(target->y - s.bottom()),
            std::abs(target->bottom() - s.y)
        });
        const bool y_overlap = std::min(target->bottom(), s.bottom()) - std::max(target->y, s.y) > -8.0;
        const bool x_overlap = std::min(target->right(), s.right()) - std::max(target->x, s.x) > -8.0;
        if ((gap_x <= 8.0 && y_overlap) || (gap_y <= 8.0 && x_overlap)) {
            adjacent_to_pc = true;
            break;
        }
    }

    if (!adjacent_to_pc) {
        target->x = primary_pc->right();
        target->y = primary_pc->y;
        workspace_.snap_to_nearest_edge(device_id, 64.0);
        log_verbose("Re-attached %s to PC right edge (x=%.1f y=%.1f)", device_id.c_str(), target->x, target->y);
    }
}

void DesktopApp::enqueue_ui_task(std::function<void()> fn) {
    std::lock_guard<std::mutex> lk(task_mtx_);
    pending_tasks_.push_back(std::move(fn));
}

void DesktopApp::drain_ui_tasks() {
    std::vector<std::function<void()>> batch;
    {
        std::lock_guard<std::mutex> lk(task_mtx_);
        batch.swap(pending_tasks_);
    }
    for (auto& fn : batch) {
        if (fn) fn();
    }
}

void DesktopApp::update_tray_indicator() {
    if (!tray_) return;
    if (state_machine_.owner() == ControlOwner::RemoteAndroid) {
        tray_->set_state(TrayState::ActiveRemote, "NethrLink - Controlling Android");
        return;
    }
    bool any_connected = std::any_of(devices_.begin(), devices_.end(), [](const ManagedDevice& d) {
        return d.connected;
    });
    tray_->set_state(
        any_connected ? TrayState::Idle : TrayState::Disconnected,
        any_connected ? "NethrLink - Ready" : "NethrLink - No Devices"
    );
}

void DesktopApp::upsert_transfer_status(const FileTransferStatus& st) {
    FileTransferStatus copy = st;
    if (copy.timestamp_ms == 0) copy.timestamp_ms = now_epoch_ms();
    bool was_terminal = false;
    bool updated_existing = false;
    for (auto& existing : transfers_) {
        if (existing.transfer_id == copy.transfer_id && existing.direction == copy.direction && existing.device_id == copy.device_id) {
            was_terminal = existing.completed || existing.failed;
            existing = copy;
            updated_existing = true;
            break;
        }
    }
    if (!updated_existing) {
        transfers_.insert(transfers_.begin(), copy);
        if (transfers_.size() > 48) {
            transfers_.resize(48);
        }
    }
    if ((copy.completed || copy.failed) && !was_terminal) {
        record_transfer_history(copy);
    }
}

void DesktopApp::delete_received_transfer(
    const std::string& device_id,
    uint32_t transfer_id,
    const std::string& local_path
) {
    auto remove_entry = [&]() {
        transfers_.erase(
            std::remove_if(transfers_.begin(), transfers_.end(), [&](const FileTransferStatus& item) {
                return item.direction == FileTransferDirection::Incoming &&
                       item.device_id == device_id &&
                       item.transfer_id == transfer_id;
            }),
            transfers_.end()
        );
    };

    if (local_path.empty()) {
        remove_entry();
        transfer_feedback_ = "Removed entry (no local file path recorded).";
        transfer_feedback_is_error_ = true;
        return;
    }

    std::error_code ec;
    const fs::path p = fs::absolute(fs::path(local_path), ec);
    if (ec) {
        transfer_feedback_ = "Could not delete file: invalid path.";
        transfer_feedback_is_error_ = true;
        append_diag_log("Transfer delete failed (invalid path): " + local_path);
        return;
    }

    const bool exists = fs::exists(p, ec);
    if (ec) {
        transfer_feedback_ = "Could not access file: " + ec.message();
        transfer_feedback_is_error_ = true;
        append_diag_log("Transfer delete failed (stat): " + p.string() + " (" + ec.message() + ")");
        return;
    }

    if (!exists) {
        remove_entry();
        transfer_feedback_ = "Removed entry (file was already missing on disk).";
        transfer_feedback_is_error_ = true;
        append_diag_log("Transfer entry removed; file already missing: " + p.string());
        return;
    }

    if (fs::is_symlink(p, ec) || !fs::is_regular_file(p, ec)) {
        transfer_feedback_ = "Refused to delete non-regular file target.";
        transfer_feedback_is_error_ = true;
        append_diag_log("Transfer delete refused (non-regular/symlink): " + p.string());
        return;
    }

    const bool removed = fs::remove(p, ec);
    if (ec || !removed) {
        const std::string reason = ec ? ec.message() : "file is locked or permission denied";
        transfer_feedback_ = "Could not delete file: " + reason;
        transfer_feedback_is_error_ = true;
        append_diag_log("Transfer delete failed: " + p.string() + " (" + reason + ")");
        return;
    }

    remove_entry();
    transfer_feedback_ = "Deleted " + p.filename().string() + " and removed entry.";
    transfer_feedback_is_error_ = false;
    append_diag_log("Deleted received file: " + p.string());
}

void DesktopApp::send_files_to_device(const std::string& device_id, const std::vector<std::string>& paths, uint16_t flags) {
    if (device_id.empty() || paths.empty()) return;
    for (const auto& p : paths) {
        std::error_code ec;
        if (fs::is_regular_file(p, ec)) {
            net_.send_file(device_id, p, flags);
        }
    }
}

void DesktopApp::poll_clipboard_changes() {
    if (!input_hook_) return;
    const auto now = std::chrono::steady_clock::now();
    uint64_t seq = input_hook_->clipboard_sequence();
    if (seq != observed_clipboard_seq_) {
        observed_clipboard_seq_ = seq;
        clipboard_debounce_pending_ = true;
        clipboard_debounce_until_ = now + std::chrono::milliseconds(120);
    }
    if (!clipboard_debounce_pending_ || now < clipboard_debounce_until_) {
        return;
    }
    clipboard_debounce_pending_ = false;
    last_clipboard_seq_ = observed_clipboard_seq_;

    auto files = input_hook_->get_clipboard_files();
    if (!files.empty()) {
        if (now < ignore_file_echo_until_ && files == ignore_file_echo_paths_) {
            return;
        }
        copied_local_files_ = std::move(files);
        clipboard_has_files_ = true;
        return;
    }

    if (!config_.clipboard_sync) return;
    std::string clip = input_hook_->get_clipboard_text();
    if (clip.empty()) return;
    if (now < ignore_clipboard_echo_until_ && clip == ignore_clipboard_echo_text_) {
        return;
    }
    if (clip == last_clipboard_text_) return;

    last_clipboard_text_ = clip;
    clipboard_has_files_ = false;
    copied_local_files_.clear();
    for (const auto& d : devices_) {
        if (d.connected) {
            net_.send_clipboard(d.id, clip);
        }
    }
}

void DesktopApp::handle_input_actions(const std::vector<InputAction>& actions) {
    for (const auto& a : actions) {
        switch (a.type) {
            case InputAction::Type::SwitchTarget: {
                bool remote = !a.target_device_id.empty();
                input_hook_->set_remote_capture(remote);
                portal_glow_.intensity = 1.0f;
                portal_glow_.edge = (a.crossed_edge != Edge::None) ? a.crossed_edge : Edge::Right;
                portal_glow_.target_name = a.target_device_id;
                log_verbose(
                    "State transition -> %s (screen=%s local=(%.1f,%.1f) px=(%d,%d) edge=%u packets=%llu)",
                    remote ? ("RemoteAndroid[" + a.target_device_id + "]").c_str() : "LocalPc",
                    state_machine_.active_screen_id().c_str(),
                    a.logical_x, a.logical_y, a.px_x, a.px_y,
                    static_cast<unsigned>(a.crossed_edge),
                    static_cast<unsigned long long>(outbound_packets_)
                );
                if (!remote) {
                    if (const auto* pc = workspace_.find_screen(state_machine_.active_screen_id())) {
                        double safe_x = a.logical_x;
                        double safe_y = a.logical_y;
                        if (pc->logical_width() >= 24.0) {
                            safe_x = std::clamp(safe_x, 8.0, pc->logical_width() - 8.0);
                        }
                        if (pc->logical_height() >= 24.0) {
                            safe_y = std::clamp(safe_y, 8.0, pc->logical_height() - 8.0);
                        }
                        state_machine_.sync_local_cursor(pc->id, safe_x, safe_y);
                        input_hook_->warp_cursor_on_screen(pc->id, safe_x, safe_y);
                    }
                }
                // Do not auto-push baseline clipboard on cursor entry to avoid spurious Android toasts.
                update_tray_indicator();
                break;
            }
            case InputAction::Type::PanicReclaim: {
                input_hook_->set_remote_capture(false);
                log_verbose(
                    "Panic reclaim -> LocalPc (screen=%s packets=%llu)",
                    state_machine_.active_screen_id().c_str(),
                    static_cast<unsigned long long>(outbound_packets_)
                );
                if (const auto* pc = workspace_.find_screen(state_machine_.active_screen_id())) {
                    double safe_x = std::clamp(a.logical_x, 8.0, std::max(8.0, pc->logical_width() - 8.0));
                    double safe_y = std::clamp(a.logical_y, 8.0, std::max(8.0, pc->logical_height() - 8.0));
                    state_machine_.sync_local_cursor(pc->id, safe_x, safe_y);
                    input_hook_->warp_cursor_on_screen(pc->id, safe_x, safe_y);
                }
                update_tray_indicator();
                break;
            }
            case InputAction::Type::PointerMove:
            case InputAction::Type::PointerButton:
            case InputAction::Type::PointerScroll:
            case InputAction::Type::KeyEvent:
            case InputAction::Type::ReleaseAll:
                net_.send_input_action(a);
                ++outbound_packets_;
                if (verbose_ && (a.type != InputAction::Type::PointerMove || (outbound_packets_ % 50 == 1))) {
                    log_verbose(
                        "Outbound packet #%llu type=%d target=%s norm=(%u,%u)",
                        static_cast<unsigned long long>(outbound_packets_),
                        static_cast<int>(a.type),
                        a.target_device_id.c_str(),
                        a.norm_x, a.norm_y
                    );
                }
                break;
        }
    }
}

std::string DesktopApp::serial_for_adb_device(const std::string& device_id) const {
    for (const auto& d : devices_) {
        if (d.id == device_id && d.transport == TransportType::UsbAdb && !d.address.empty()) {
            return d.address;
        }
    }
    if (device_id.rfind("adb:", 0) == 0 && device_id.size() > 4) {
        return device_id.substr(4);
    }
    return {};
}

void DesktopApp::launch_bg_worker(std::function<void()> fn) {
    {
        std::lock_guard<std::mutex> lk(bg_workers_mtx_);
        if (quit_requested_.load()) return;
        ++active_bg_workers_;
    }
    try {
        std::thread([this, f = std::move(fn)]() mutable {
            try {
                f();
            } catch (...) {
            }
            {
                std::lock_guard<std::mutex> lk(bg_workers_mtx_);
                if (active_bg_workers_ > 0) --active_bg_workers_;
            }
            bg_workers_cv_.notify_all();
        }).detach();
    } catch (...) {
        {
            std::lock_guard<std::mutex> lk(bg_workers_mtx_);
            if (active_bg_workers_ > 0) --active_bg_workers_;
        }
        bg_workers_cv_.notify_all();
    }
}

void DesktopApp::wait_bg_workers() {
    std::unique_lock<std::mutex> lk(bg_workers_mtx_);
    bg_workers_cv_.wait(lk, [this]() { return active_bg_workers_ == 0; });
}

void DesktopApp::connect_adb_device(const std::string& device_id) {
    for (auto& d : devices_) {
        if (d.id == device_id && d.transport == TransportType::UsbAdb && !d.connected && !d.connecting) {
            d.connecting = true;
            d.status_message = "Forwarding ADB...";
            uint16_t prev_port = 0;
            if (auto it = adb_forwarded_ports_.find(device_id); it != adb_forwarded_ports_.end()) {
                prev_port = it->second;
            }
            uint16_t local_port = next_adb_forward_port_++;
            if (next_adb_forward_port_ > 55900) next_adb_forward_port_ = 55200;
            adb_forwarded_ports_[device_id] = local_port;
            std::string serial = d.address;
            std::string name = d.name;
            log_verbose("Connecting ADB device %s (%s) on local port %u", device_id.c_str(), name.c_str(), local_port);
            launch_bg_worker([this, serial, name, local_port, prev_port, device_id]() {
                if (prev_port > 0) {
                    adb_.remove_forward(serial, prev_port);
                }
                bool fwd = adb_.forward_device(serial, local_port, 55123);
                bool tcp_ok = fwd && net_.connect_adb_forwarded(serial, name, local_port);
                if (tcp_ok) {
                    launch_bg_worker([this, serial]() { adb_.ensure_input_daemon(serial); });
                }
                log_verbose("ADB connect thread %s: forward=%s tcp=%s", device_id.c_str(), fwd ? "ok" : "fail", tcp_ok ? "ok" : "fail");
                if (!tcp_ok) {
                    if (fwd) {
                        adb_.remove_forward(serial, local_port);
                    }
                    std::string err = !fwd
                        ? "ADB forward failed (check USB cable & debugging)"
                        : "TCP connect failed - open NethrLink on Android";
                    enqueue_ui_task([this, device_id, local_port, err]() {
                        if (auto it = adb_forwarded_ports_.find(device_id);
                            it != adb_forwarded_ports_.end() && it->second == local_port) {
                            adb_forwarded_ports_.erase(it);
                        }
                        for (auto& item : devices_) {
                            if (item.id == device_id) {
                                item.connecting = false;
                                item.connected = false;
                                item.status_message = err;
                            }
                        }
                    });
                }
            });
            break;
        }
    }
}

void DesktopApp::disconnect_device(const std::string& device_id, const std::string& reason) {
    const std::string clean_reason = reason.empty() ? std::string("Disconnected") : reason;
    std::fprintf(stderr, "[NethrLink] Disconnect %s: %s\n", device_id.c_str(), clean_reason.c_str());
    log_verbose("Device %s disconnected: %s", device_id.c_str(), clean_reason.c_str());
    net_.disconnect_device(device_id);
    if (auto it = adb_forwarded_ports_.find(device_id); it != adb_forwarded_ports_.end()) {
        std::string serial = serial_for_adb_device(device_id);
        uint16_t port = it->second;
        adb_forwarded_ports_.erase(it);
        if (!serial.empty()) {
            launch_bg_worker([this, serial, port]() { adb_.remove_forward(serial, port); });
        }
    }
    if (auto* sn = workspace_.find_screen(device_id)) {
        sn->connected = false;
    }
    for (auto& d : devices_) {
        if (d.id == device_id) {
            d.connected = false;
            d.connecting = false;
            d.status_message = clean_reason;
        }
    }
    if (std::none_of(devices_.begin(), devices_.end(), [](const ManagedDevice& d) { return d.connected; })) {
        config_.show_drag_device_callout = false;
    }
    auto pc_id = workspace_.screens().empty() ? std::string("pc-0") : workspace_.screens().front().id;
    handle_input_actions(state_machine_.on_device_disconnected(device_id, pc_id));
    update_tray_indicator();
}

void DesktopApp::rotate_device(const std::string& device_id) {
    auto next_orient = [](Orientation o) {
        switch (o) {
            case Orientation::Deg0: return Orientation::Deg90;
            case Orientation::Deg90: return Orientation::Deg180;
            case Orientation::Deg180: return Orientation::Deg270;
            default: return Orientation::Deg0;
        }
    };
    if (auto* sn = workspace_.find_screen(device_id)) {
        const auto prev_side = workspace_.infer_alignment_side(device_id);
        const double prev_right = sn->right();
        const double prev_bottom = sn->bottom();
        sn->orientation = next_orient(sn->orientation);
        if (prev_side.has_value()) {
            if (*prev_side == PlacementSide::Left) {
                sn->x = prev_right - sn->logical_width();
            } else if (*prev_side == PlacementSide::Top) {
                sn->y = prev_bottom - sn->logical_height();
            }
        }
        workspace_.snap_to_nearest_edge(device_id, 64.0);
        ensure_screen_attached(device_id);
        for (auto& d : devices_) {
            if (d.id == device_id) d.orientation = sn->orientation;
        }
        save_layout();
        if (state_machine_.owner() == ControlOwner::RemoteAndroid &&
            state_machine_.active_screen_id() == device_id) {
            handle_input_actions(state_machine_.on_device_orientation_changed(device_id));
        }
    }
}

int DesktopApp::run() {
    if (!single_instance_.acquire_or_notify_existing()) {
        log_verbose("Another instance is active; notified existing window and exiting.");
        return 0;
    }

    std::signal(SIGINT, handle_termination_signal);
    std::signal(SIGTERM, handle_termination_signal);

    if (SDL_Init(SDL_INIT_VIDEO | SDL_INIT_TIMER) != 0) {
        log_startup_error("SDL_Init failed: %s (DISPLAY=%s WAYLAND_DISPLAY=%s)",
                          SDL_GetError(),
                          std::getenv("DISPLAY") ? std::getenv("DISPLAY") : "<unset>",
                          std::getenv("WAYLAND_DISPLAY") ? std::getenv("WAYLAND_DISPLAY") : "<unset>");
        single_instance_.release();
        return 1;
    }

    SDL_EventState(SDL_DROPFILE, SDL_ENABLE);
#ifndef _WIN32
    SDL_EventState(SDL_SYSWMEVENT, SDL_ENABLE);
#endif

    Uint32 win_flags = SDL_WINDOW_OPENGL | SDL_WINDOW_RESIZABLE | SDL_WINDOW_ALLOW_HIGHDPI;
    if (!window_visible_) win_flags |= SDL_WINDOW_HIDDEN;

    auto create_gl_window = [&](bool core_profile, int major, int minor) -> std::pair<SDL_Window*, SDL_GLContext> {
        SDL_GL_SetAttribute(SDL_GL_CONTEXT_FLAGS, 0);
        SDL_GL_SetAttribute(SDL_GL_CONTEXT_PROFILE_MASK,
                            core_profile ? SDL_GL_CONTEXT_PROFILE_CORE : 0);
        SDL_GL_SetAttribute(SDL_GL_CONTEXT_MAJOR_VERSION, major);
        SDL_GL_SetAttribute(SDL_GL_CONTEXT_MINOR_VERSION, minor);
        SDL_GL_SetAttribute(SDL_GL_DOUBLEBUFFER, 1);

        SDL_Window* win = SDL_CreateWindow(
            "NethrLink — Cross-Device Portal",
            SDL_WINDOWPOS_CENTERED,
            SDL_WINDOWPOS_CENTERED,
            1220,
            760,
            win_flags
        );
        if (!win) {
            return {nullptr, nullptr};
        }
        SDL_GLContext ctx = SDL_GL_CreateContext(win);
        if (!ctx) {
            SDL_DestroyWindow(win);
            return {nullptr, nullptr};
        }
        return {win, ctx};
    };

    auto [window, gl_ctx] = create_gl_window(true, 3, 0);
    const char* glsl_version = "#version 130";
    if (!window || !gl_ctx) {
        log_verbose("Primary OpenGL 3.0 Core init failed (%s); trying compatibility GL 2.1 fallback", SDL_GetError());
        std::tie(window, gl_ctx) = create_gl_window(false, 2, 1);
        glsl_version = nullptr;
    }
    if (!window || !gl_ctx) {
        log_startup_error("Failed to create SDL2 OpenGL window/context: %s", SDL_GetError());
        SDL_Quit();
        single_instance_.release();
        return 1;
    }

    SDL_GL_MakeCurrent(window, gl_ctx);
    SDL_GL_SetSwapInterval(1);
#ifndef _WIN32
    X11XdndState xdnd_state;
    {
        SDL_SysWMinfo wm_info;
        SDL_VERSION(&wm_info.version);
        if (SDL_GetWindowWMInfo(window, &wm_info) && wm_info.subsystem == SDL_SYSWM_X11) {
            Display* dpy = wm_info.info.x11.display;
            if (dpy) {
                xdnd_state.display = dpy;
                xdnd_state.xdnd_enter = XInternAtom(dpy, "XdndEnter", False);
                xdnd_state.xdnd_position = XInternAtom(dpy, "XdndPosition", False);
                xdnd_state.xdnd_leave = XInternAtom(dpy, "XdndLeave", False);
                xdnd_state.xdnd_drop = XInternAtom(dpy, "XdndDrop", False);
                xdnd_state.xdnd_type_list = XInternAtom(dpy, "XdndTypeList", False);
                xdnd_state.uri_list = XInternAtom(dpy, "text/uri-list", False);
                xdnd_state.initialized = true;
            }
        }
    }
#endif

    if (SDL_Surface* icon_surf = SDL_CreateRGBSurfaceFrom(
            const_cast<uint8_t*>(ui::kAppIconRgba64),
            ui::kAppIconSize,
            ui::kAppIconSize,
            32,
            ui::kAppIconSize * 4,
            0x000000FFu,
            0x0000FF00u,
            0x00FF0000u,
            0xFF000000u
        )) {
        SDL_SetWindowIcon(window, icon_surf);
        SDL_FreeSurface(icon_surf);
    }

    IMGUI_CHECKVERSION();
    ImGui::CreateContext();
    ImGuiIO& io = ImGui::GetIO();
    io.IniFilename = nullptr;

    ui::UiFonts fonts;
    ui::apply_obsidian_theme(assets_dir_, fonts);

    ImGui_ImplSDL2_InitForOpenGL(window, gl_ctx);
    ImGui_ImplOpenGL3_Init(glsl_version);
    ui::init_portal_texture();

    // Initialize OS input hooks & monitors
    input_hook_ = create_platform_input_hook();
    input_hook_->set_verbose(verbose_);
    HookCallbacks hook_cbs;
    hook_cbs.on_local_pointer_abs = [this](const std::string& sid, double lx, double ly) {
        if (verbose_) {
            static auto last_block_log = std::chrono::steady_clock::time_point{};
            if (const auto* sc = workspace_.find_screen(sid)) {
                if (lx < 0.0 || lx >= sc->logical_width() || ly < 0.0 || ly >= sc->logical_height()) {
                    auto tr = workspace_.evaluate_crossing(sid, lx, ly);
                    if (tr) {
                        log_verbose(
                            "Edge crossing eval on %s local=(%.1f,%.1f) bounds=(%.0fx%.0f) edges=0x%x -> TARGET=%s",
                            sid.c_str(), lx, ly, sc->logical_width(), sc->logical_height(),
                            static_cast<unsigned>(sc->active_edges), tr->target_id.c_str()
                        );
                    } else {
                        auto now = std::chrono::steady_clock::now();
                        if (now - last_block_log >= std::chrono::milliseconds(300)) {
                            last_block_log = now;
                            std::string reason = workspace_.explain_crossing_block(sid, lx, ly);
                            log_verbose(
                                "Edge crossing eval on %s local=(%.1f,%.1f) bounds=(%.0fx%.0f) edges=0x%x -> BLOCKED(%s)",
                                sid.c_str(), lx, ly, sc->logical_width(), sc->logical_height(),
                                static_cast<unsigned>(sc->active_edges), reason.c_str()
                            );
                        }
                    }
                }
            }
        }
        handle_input_actions(state_machine_.on_local_pointer_abs(sid, lx, ly));
    };
    hook_cbs.on_remote_pointer_delta = [this](double dx, double dy) {
        handle_input_actions(state_machine_.on_pointer_delta(dx, dy));
    };
    hook_cbs.on_mouse_button = [this](MouseButton b, bool down) {
        handle_input_actions(state_machine_.on_mouse_button(b, down));
    };
    hook_cbs.on_scroll = [this](double dx, double dy, bool discrete_wheel) {
        handle_input_actions(state_machine_.on_scroll(dx, dy, 120.0, discrete_wheel));
    };
    hook_cbs.on_key_event = [this](KeyCode k, bool down, uint32_t uc) {
        if (down && state_machine_.owner() == ControlOwner::RemoteAndroid &&
            k == KeyCode::V &&
            has_modifier(state_machine_.held_modifiers(), Modifiers::Ctrl) &&
            !has_modifier(state_machine_.held_modifiers(), Modifiers::Alt) &&
            !has_modifier(state_machine_.held_modifiers(), Modifiers::Super) &&
            clipboard_has_files_ && !copied_local_files_.empty()) {
            std::string target = state_machine_.active_screen_id();
            std::vector<std::string> files = copied_local_files_;
            enqueue_ui_task([this, target, files]() {
                send_files_to_device(target, files, 0x01);
            });
            return;
        }
        handle_input_actions(state_machine_.on_key_event(k, down, uc));
    };
    hook_cbs.on_panic_hotkey = [this]() {
        auto pc_id = workspace_.screens().empty() ? std::string("pc-0") : workspace_.screens().front().id;
        handle_input_actions(state_machine_.trigger_panic_reclaim(pc_id));
    };
    input_hook_->initialize(hook_cbs);

    // Record baseline clipboard without sending it on startup or initial connection.
    last_clipboard_text_ = input_hook_->get_clipboard_text();
    last_clipboard_seq_ = input_hook_->clipboard_sequence();
    observed_clipboard_seq_ = last_clipboard_seq_;
    {
        auto init_files = input_hook_->get_clipboard_files();
        if (!init_files.empty()) {
            copied_local_files_ = std::move(init_files);
            clipboard_has_files_ = true;
        }
    }

    load_prefs();
    load_transfer_history();
    if (!config_.onboarding_completed && !config_.start_minimized) {
        config_.show_onboarding_modal = true;
    }

    for (const auto& m : input_hook_->enumerate_monitors()) {
        workspace_.upsert_screen(m);
    }
    load_layout();
    if (!workspace_.screens().empty()) {
        selected_screen_id_ = workspace_.screens().front().id;
        state_machine_.sync_local_cursor(selected_screen_id_, 200.0, 200.0);
    }

    // Initialize System Tray
    tray_ = create_platform_tray();
    TrayCallbacks tray_cbs;
    tray_cbs.on_show_window = [this, window]() {
        enqueue_ui_task([this, window]() {
            window_visible_ = true;
            SDL_ShowWindow(window);
            SDL_RaiseWindow(window);
        });
    };
    tray_cbs.on_reclaim_control = [this]() {
        enqueue_ui_task([this]() {
            auto pc_id = workspace_.screens().empty() ? std::string("pc-0") : workspace_.screens().front().id;
            handle_input_actions(state_machine_.trigger_panic_reclaim(pc_id));
        });
    };
    tray_cbs.on_disconnect_all = [this]() {
        enqueue_ui_task([this]() {
            std::vector<std::string> active_ids;
            for (const auto& d : devices_) {
                if (d.connected || d.connecting) active_ids.push_back(d.id);
            }
            for (const auto& id : active_ids) {
                disconnect_device(id, "Disconnected from tray");
            }
            net_.disconnect_all();
            auto pc_id = workspace_.screens().empty() ? std::string("pc-0") : workspace_.screens().front().id;
            handle_input_actions(state_machine_.trigger_panic_reclaim(pc_id));
            update_tray_indicator();
        });
    };
    tray_cbs.on_quit = [this]() { quit_requested_.store(true); };
    if (!tray_->initialize(tray_cbs, assets_dir_)) {
        log_verbose("System tray initialization unavailable; continuing with main window.");
    }

    // Initialize wired USB transport
    UsbTransportCallbacks net_cbs;
    net_cbs.on_device_connected = [this](const ManagedDevice& dev) {
        enqueue_ui_task([this, dev]() {
            bool found = false;
            for (auto& d : devices_) {
                if (d.id == dev.id) {
                    d.connected = true;
                    d.connecting = false;
                    d.transport = dev.transport;
                    d.status_message = dev.status_message;
                    if (!dev.name.empty()) d.name = dev.name;
                    found = true;
                    break;
                }
            }
            if (!found) devices_.push_back(dev);
            const bool had_existing_node = (workspace_.find_screen(dev.id) != nullptr);

            // Place new Android screen on the preferred side of the primary PC monitor if not yet positioned
            if (!had_existing_node) {
                double right_x = 1920.0;
                double top_y = 0.0;
                if (!workspace_.screens().empty()) {
                    right_x = workspace_.screens().front().right();
                    top_y = workspace_.screens().front().y;
                }
                ScreenNode sn;
                sn.id = dev.id;
                sn.name = dev.name;
                sn.is_pc = false;
                sn.transport = dev.transport;
                sn.x = right_x;
                sn.y = top_y;
                sn.width_px = dev.width_px;
                sn.height_px = dev.height_px;
                sn.dpi_scale = static_cast<double>(dev.density_dpi) / 160.0;
                sn.connected = true;
                workspace_.upsert_screen(sn);
                load_layout(dev.id);
                if (!workspace_.infer_alignment_side(dev.id).has_value()) {
                    workspace_.align_device_to_host(dev.id, config_.preferred_placement);
                }
                ensure_screen_attached(dev.id);
                save_layout();
            } else if (auto* sn = workspace_.find_screen(dev.id)) {
                sn->connected = true;
                sn->transport = dev.transport;
                if (!dev.name.empty()) sn->name = dev.name;
                if (!workspace_.infer_alignment_side(dev.id).has_value()) {
                    workspace_.align_device_to_host(dev.id, config_.preferred_placement);
                }
                ensure_screen_attached(dev.id);
            }
            if (selected_screen_id_.empty() || selected_screen_id_ == "pc-0") {
                selected_screen_id_ = dev.id;
            }
            const bool aligned = workspace_.infer_alignment_side(dev.id).has_value();
            if (!config_.suppress_drag_device_hint && (!config_.device_position_chosen || !aligned)) {
                config_.show_drag_device_callout = true;
            }
            config_.canvas_needs_frame = true;
            if (const auto* sn = workspace_.find_screen(dev.id)) {
                log_verbose(
                    "Device connected in workspace: %s (%s) pos=(%.1f,%.1f) size=%.1fx%.1f edges=0x%x",
                    sn->id.c_str(), sn->name.c_str(), sn->x, sn->y,
                    sn->logical_width(), sn->logical_height(),
                    static_cast<unsigned>(sn->active_edges)
                );
                if (state_machine_.owner() == ControlOwner::RemoteAndroid &&
                    state_machine_.active_screen_id() == dev.id) {
                    InputAction sync_mv;
                    sync_mv.type = InputAction::Type::PointerMove;
                    sync_mv.target_device_id = dev.id;
                    sync_mv.logical_x = state_machine_.cursor_x();
                    sync_mv.logical_y = state_machine_.cursor_y();
                    WorkspaceEngine::logical_to_device_coords(
                        *sn, sync_mv.logical_x, sync_mv.logical_y,
                        sync_mv.px_x, sync_mv.px_y, sync_mv.norm_x, sync_mv.norm_y
                    );
                    sync_mv.reliable = true;
                    net_.send_input_action(sync_mv);
                }
            }
            update_tray_indicator();
            // Push persisted LWW cursor style on connect so every device stays aligned (defaults to white/black).
            if (config_.cursor_style_rev > 0) {
                proto::CursorStylePayload cs{
                    .fill_argb = config_.cursor_fill_argb,
                    .border_argb = config_.cursor_border_argb,
                    .revision = config_.cursor_style_rev,
                    .origin_id = config_.cursor_style_origin,
                    .scope = config_.cursor_style_scope.empty() ? "global" : config_.cursor_style_scope,
                };
                net_.send_cursor_style(dev.id, cs);
            }
        });
    };
    net_cbs.on_metrics_updated = [this](const std::string& id, const proto::DisplayMetricsPayload& m) {
        enqueue_ui_task([this, id, m]() {
            if (m.width_px < 2 || m.height_px < 2) {
                return;
            }
            const uint16_t safe_dpi = (m.density_dpi >= 72 && m.density_dpi <= 1200) ? m.density_dpi : 160;
            const Orientation new_ori = normalize_orientation(m.orientation);
            for (auto& d : devices_) {
                if (d.id == id) {
                    d.width_px = m.width_px;
                    d.height_px = m.height_px;
                    d.density_dpi = safe_dpi;
                    d.orientation = new_ori;
                    d.battery_pct = m.battery_pct;
                }
            }
            if (auto* sn = workspace_.find_screen(id)) {
                const auto prev_side = workspace_.infer_alignment_side(id);
                const double prev_x = sn->x;
                const double prev_y = sn->y;
                const double prev_right = sn->right();
                const double prev_bottom = sn->bottom();
                const int prev_ow = sn->oriented_width_px();
                const int prev_oh = sn->oriented_height_px();
                const Orientation prev_ori = sn->orientation;
                const double prev_dpi_scale = sn->dpi_scale;

                sn->width_px = m.width_px;
                sn->height_px = m.height_px;
                sn->dpi_scale = std::max(1.0, static_cast<double>(safe_dpi) / 160.0);
                sn->orientation = new_ori;

                const bool geom_changed =
                    prev_ow != sn->oriented_width_px() ||
                    prev_oh != sn->oriented_height_px() ||
                    prev_ori != sn->orientation ||
                    std::abs(prev_dpi_scale - sn->dpi_scale) > 0.001;

                // Keep Left/Top-aligned devices anchored along their shared edge when rotating.
                if (geom_changed && prev_side.has_value()) {
                    if (*prev_side == PlacementSide::Left) {
                        sn->x = prev_right - sn->logical_width();
                    } else if (*prev_side == PlacementSide::Top) {
                        sn->y = prev_bottom - sn->logical_height();
                    }
                }

                workspace_.snap_to_nearest_edge(id, 64.0);
                ensure_screen_attached(id);
                if (geom_changed || std::abs(prev_x - sn->x) > 0.5 || std::abs(prev_y - sn->y) > 0.5) {
                    save_layout();
                }
                log_verbose(
                    "Metrics updated for %s: %dx%d @ %ddpi rot=%u -> oriented=%dx%d logical=%.1fx%.1f pos=(%.1f,%.1f)",
                    id.c_str(), sn->width_px, sn->height_px, safe_dpi,
                    static_cast<unsigned>(sn->orientation),
                    sn->oriented_width_px(), sn->oriented_height_px(),
                    sn->logical_width(), sn->logical_height(), sn->x, sn->y
                );
                if (state_machine_.owner() == ControlOwner::RemoteAndroid &&
                    state_machine_.active_screen_id() == id) {
                    if (geom_changed) {
                        handle_input_actions(state_machine_.on_device_orientation_changed(id));
                    } else {
                        state_machine_.on_pointer_delta(0.0, 0.0);
                        InputAction sync_mv;
                        sync_mv.type = InputAction::Type::PointerMove;
                        sync_mv.target_device_id = id;
                        sync_mv.logical_x = state_machine_.cursor_x();
                        sync_mv.logical_y = state_machine_.cursor_y();
                        WorkspaceEngine::logical_to_device_coords(
                            *sn, sync_mv.logical_x, sync_mv.logical_y,
                            sync_mv.px_x, sync_mv.px_y, sync_mv.norm_x, sync_mv.norm_y
                        );
                        sync_mv.reliable = true;
                        net_.send_input_action(sync_mv);
                    }
                }
            }
        });
    };
    net_cbs.on_latency_updated = [this](const std::string& id, double rtt_ms) {
        enqueue_ui_task([this, id, rtt_ms]() {
            for (auto& d : devices_) {
                if (d.id == id) d.latency_ms = rtt_ms;
            }
            if (auto* sn = workspace_.find_screen(id)) {
                sn->latency_ms = rtt_ms;
            }
        });
    };
    net_cbs.on_device_disconnected = [this](const std::string& id, const std::string& reason) {
        enqueue_ui_task([this, id, reason]() {
            if (!net_.is_device_connected(id)) {
                disconnect_device(id, reason);
            }
        });
    };
    net_cbs.on_connect_failed = [this](const std::string& id, const std::string& reason) {
        enqueue_ui_task([this, id, reason]() {
            if (net_.is_device_connected(id)) return;
            log_verbose("Connect failed for %s: %s", id.c_str(), reason.c_str());
            for (auto& d : devices_) {
                if (d.id == id) {
                    d.connecting = false;
                    d.connected = false;
                    d.status_message = reason;
                }
            }
            if (auto* sn = workspace_.find_screen(id)) {
                sn->connected = false;
            }
            update_tray_indicator();
        });
    };
    net_cbs.on_remote_clipboard = [this](const std::string& src_id, const std::string& text) {
        enqueue_ui_task([this, src_id, text]() {
            if (config_.clipboard_sync && !text.empty()) {
                ignore_clipboard_echo_text_ = text;
                ignore_clipboard_echo_until_ = std::chrono::steady_clock::now() + std::chrono::milliseconds(2000);
                last_clipboard_text_ = text;
                clipboard_has_files_ = false;
                copied_local_files_.clear();
                input_hook_->set_clipboard_text(text);
                last_clipboard_seq_ = input_hook_->clipboard_sequence();
                observed_clipboard_seq_ = last_clipboard_seq_;
                for (const auto& d : devices_) {
                    if (d.connected && d.id != src_id) {
                        net_.send_clipboard(d.id, text);
                    }
                }
            }
        });
    };
    net_cbs.on_cursor_style = [this](const std::string& src_id, const proto::CursorStylePayload& incoming) {
        enqueue_ui_task([this, src_id, incoming]() {
            proto::CursorStylePayload cur{
                .fill_argb = config_.cursor_fill_argb,
                .border_argb = config_.cursor_border_argb,
                .revision = config_.cursor_style_rev,
                .origin_id = config_.cursor_style_origin,
                .scope = config_.cursor_style_scope,
            };
            if (!proto::cursor_style_should_apply(cur, incoming, "desktop")) {
                return;
            }
            config_.cursor_fill_argb = incoming.fill_argb;
            config_.cursor_border_argb = incoming.border_argb;
            config_.cursor_style_rev = incoming.revision;
            config_.cursor_style_origin = incoming.origin_id;
            config_.cursor_style_scope = incoming.scope.empty() ? "global" : incoming.scope;
            save_prefs();
            for (const auto& d : devices_) {
                if (d.connected && d.id != src_id) {
                    net_.send_cursor_style(d.id, incoming);
                }
            }
        });
    };
    net_cbs.on_file_transfer_updated = [this](const FileTransferStatus& st) {
        enqueue_ui_task([this, st]() {
            upsert_transfer_status(st);
            if (config_.clipboard_sync && st.direction == FileTransferDirection::Incoming && st.completed && !st.local_path.empty()) {
                ignore_file_echo_paths_ = {st.local_path};
                ignore_file_echo_until_ = std::chrono::steady_clock::now() + std::chrono::milliseconds(2500);
                copied_local_files_.clear();
                clipboard_has_files_ = false;
                input_hook_->set_clipboard_files({st.local_path});
                last_clipboard_seq_ = input_hook_->clipboard_sequence();
                observed_clipboard_seq_ = last_clipboard_seq_;
            }
        });
    };
    net_.start(net_cbs);
    log_verbose("UsbTransportServer started (wired USB/ADB mode)");

    // Start ADB polling
    adb_.start([this](std::vector<ManagedDevice> usb_list) {
        enqueue_ui_task([this, usb_list = std::move(usb_list)]() {
            std::vector<std::string> vanished_active;
            for (const auto& existing : devices_) {
                if (!existing.connected && !existing.connecting) continue;
                bool still_ready = false;
                for (const auto& usb : usb_list) {
                    if (usb.id == existing.id && usb.adb_status == AdbDeviceStatus::Ready) {
                        still_ready = true;
                        break;
                    }
                }
                if (!still_ready) {
                    vanished_active.push_back(existing.id);
                }
            }
            std::vector<ManagedDevice> merged;
            for (auto usb : usb_list) {
                for (const auto& existing : devices_) {
                    if (existing.id == usb.id && usb.adb_status == AdbDeviceStatus::Ready) {
                        usb.connected = existing.connected;
                        usb.connecting = existing.connecting;
                        usb.width_px = existing.width_px;
                        usb.height_px = existing.height_px;
                        usb.density_dpi = existing.density_dpi;
                        usb.orientation = existing.orientation;
                        usb.battery_pct = existing.battery_pct;
                        usb.latency_ms = existing.latency_ms;
                        if (existing.connected || existing.connecting) {
                            usb.status_message = existing.status_message;
                        }
                        break;
                    }
                }
                merged.push_back(std::move(usb));
            }
            devices_ = std::move(merged);
            for (const auto& vanished_id : vanished_active) {
                disconnect_device(vanished_id, "USB cable or ADB debugging disconnected");
            }
            update_tray_indicator();
        });
    });

    ui::UiActions ui_actions;
    ui_actions.on_connect_device = [this](const std::string& id) { connect_adb_device(id); };
    ui_actions.on_disconnect_device = [this](const std::string& id) { disconnect_device(id, "Disconnected by user"); };
    ui_actions.on_rotate_device = [this](const std::string& id) { rotate_device(id); };
    ui_actions.on_align_device = [this](PlacementSide side) {
        config_.preferred_placement = side;
        config_.device_position_chosen = true;
        config_.show_drag_device_callout = false;

        bool aligned_any = false;
        std::string aligned_target_id;
        if (!selected_screen_id_.empty()) {
            if (const auto* sel = workspace_.find_screen(selected_screen_id_); sel && !sel->is_pc && sel->connected) {
                if (workspace_.align_device_to_host(sel->id, side)) {
                    aligned_any = true;
                    aligned_target_id = sel->id;
                }
            }
        }
        if (!aligned_any) {
            for (const auto& d : devices_) {
                if (d.connected && workspace_.align_device_to_host(d.id, side)) {
                    selected_screen_id_ = d.id;
                    aligned_any = true;
                    aligned_target_id = d.id;
                    break;
                }
            }
        }
        if (!aligned_any && !selected_screen_id_.empty()) {
            if (const auto* sel = workspace_.find_screen(selected_screen_id_); sel && !sel->is_pc) {
                if (workspace_.align_device_to_host(sel->id, side)) {
                    aligned_any = true;
                    aligned_target_id = sel->id;
                }
            }
        }
        if (!aligned_any) {
            for (const auto& s : workspace_.screens()) {
                if (!s.is_pc && workspace_.align_device_to_host(s.id, side)) {
                    selected_screen_id_ = s.id;
                    aligned_any = true;
                    aligned_target_id = s.id;
                    break;
                }
            }
        }
        config_.canvas_needs_frame = true;
        save_layout();
        save_prefs();
        log_verbose(
            "Aligned workspace device %s to %s side (framed=%s)",
            aligned_target_id.empty() ? "<none>" : aligned_target_id.c_str(),
            placement_side_label(side),
            aligned_any ? "yes" : "no"
        );
    };
    ui_actions.on_refresh_adb = [this]() { adb_.trigger_scan_now(); };
    ui_actions.on_panic_reclaim = [this]() {
        auto pc_id = workspace_.screens().empty() ? std::string("pc-0") : workspace_.screens().front().id;
        handle_input_actions(state_machine_.trigger_panic_reclaim(pc_id));
    };
    ui_actions.on_save_layout = [this]() { save_layout(); };
    ui_actions.on_save_prefs = [this]() { save_prefs(); };
    ui_actions.on_reset_prefs = [this]() {
        config_.clipboard_sync = true;
        config_.minimize_to_tray = true;
        config_.start_minimized = false;
        config_.dev_mode = false;
        config_.verbose_diagnostics = cli_verbose_;
        config_.suppress_drag_device_hint = false;
        config_.show_drag_device_callout = false;
        config_.device_position_chosen = false;
        config_.preferred_placement = PlacementSide::Right;
        config_.canvas_needs_frame = true;
        save_prefs();
        log_verbose("Local preferences reset to Obsidian & Nether Portal defaults.");
    };
    ui_actions.on_edge_toggled = [this](const std::string& sid, Edge edge, bool enabled) {
        if (const auto* sn = workspace_.find_screen(sid)) {
            log_verbose(
                "Edge toggled on %s: edge=0x%x enabled=%s -> active_edges=0x%x",
                sid.c_str(), static_cast<unsigned>(edge), enabled ? "true" : "false",
                static_cast<unsigned>(sn->active_edges)
            );
        }
    };
    ui_actions.on_snap_screen = [this](const std::string& sid) {
        if (workspace_.snap_to_nearest_edge(sid, 2000.0)) {
            save_layout();
            if (const auto* sn = workspace_.find_screen(sid)) {
                log_verbose("Snapped %s to (%.1f,%.1f)", sid.c_str(), sn->x, sn->y);
            }
        }
    };
    ui_actions.on_paste_copied_files = [this](const std::string& did) {
        if (!copied_local_files_.empty()) {
            send_files_to_device(did, copied_local_files_, 0x01);
        }
    };
    ui_actions.on_cancel_transfer = [this](const std::string& did, uint32_t tid) {
        net_.cancel_file_transfer(did, tid);
    };
    ui_actions.on_reveal_file = [this](const std::string& local_path) {
        launch_bg_worker([local_path]() {
            reveal_file_native(local_path);
        });
    };
    ui_actions.on_open_file = [this](const std::string& local_path) {
        launch_bg_worker([local_path]() {
            open_file_native(local_path);
        });
    };
    ui_actions.on_delete_received_transfer = [this](const std::string& did, uint32_t tid, const std::string& local_path) {
        delete_received_transfer(did, tid, local_path);
    };
    ui_actions.on_clear_transfer_history = [this]() {
        clear_transfer_history();
    };
    ui_actions.on_cursor_style_changed = [this](uint32_t fill_argb, uint32_t border_argb) {
        const uint64_t next_rev = std::max<uint64_t>(now_epoch_ms(), config_.cursor_style_rev + 1);
        config_.cursor_fill_argb = fill_argb;
        config_.cursor_border_argb = border_argb;
        config_.cursor_style_rev = next_rev;
        if (config_.cursor_style_origin.empty()) {
#ifdef _WIN32
            if (const char* cn = std::getenv("COMPUTERNAME"); cn && cn[0] != '\0') {
                config_.cursor_style_origin = std::string("desktop-") + cn;
            } else {
                config_.cursor_style_origin = "desktop";
            }
#else
            char hbuf[128]{};
            if (gethostname(hbuf, sizeof(hbuf) - 1) == 0 && hbuf[0] != '\0') {
                config_.cursor_style_origin = std::string("desktop-") + hbuf;
            } else {
                config_.cursor_style_origin = "desktop";
            }
#endif
        }
        config_.cursor_style_scope = "global";
        save_prefs();
        proto::CursorStylePayload cs{
            .fill_argb = config_.cursor_fill_argb,
            .border_argb = config_.cursor_border_argb,
            .revision = config_.cursor_style_rev,
            .origin_id = config_.cursor_style_origin,
            .scope = config_.cursor_style_scope,
        };
        for (const auto& d : devices_) {
            if (d.connected) {
                net_.send_cursor_style(d.id, cs);
            }
        }
    };
    ui_actions.on_sync_clipboard_now = [this]() {
        if (!config_.clipboard_sync) return;
        std::string clip = input_hook_->get_clipboard_text();
        if (!clip.empty()) {
            last_clipboard_text_ = clip;
            for (const auto& d : devices_) {
                if (d.connected) net_.send_clipboard(d.id, clip);
            }
        }
    };
    ui_actions.on_copy_releases_url = [this]() {
        SDL_SetClipboardText(ui::kGithubReleasesUrl);
        releases_copy_feedback_ = "Copied GitHub Releases link to clipboard!";
    };
    ui_actions.on_copy_diagnostics_logs = [this]() {
        std::string combined;
        {
            std::lock_guard<std::mutex> lk(log_mtx_);
            for (const auto& line : diagnostic_logs_) {
                combined += line;
                combined.push_back('\n');
            }
        }
        SDL_SetClipboardText(combined.c_str());
        log_copy_feedback_ = "Copied session logs!";
    };
    ui_actions.on_clear_diagnostics_logs = [this]() {
        {
            std::lock_guard<std::mutex> lk(log_mtx_);
            diagnostic_logs_.clear();
        }
        log_copy_feedback_.clear();
    };
    ui_actions.on_complete_onboarding = [this]() {
        config_.onboarding_completed = true;
        config_.show_onboarding_modal = false;
        save_prefs();
    };
    ui_actions.on_quit_app = [this]() { quit_requested_.store(true); };

    Uint64 last_ticks = SDL_GetTicks64();
    Uint64 last_render_ticks = 0;
    Uint64 last_drag_watchdog_ticks = 0;
    int current_swap_interval = 1;
    while (!quit_requested_.load() && !g_sig_quit_requested) {
        Uint64 frame_start = SDL_GetTicks64();
        switch (single_instance_.poll_ipc_request()) {
            case SingleInstanceGuard::IpcRequest::Show:
                window_visible_ = true;
                SDL_ShowWindow(window);
                SDL_RaiseWindow(window);
                break;
            case SingleInstanceGuard::IpcRequest::Quit:
                quit_requested_.store(true);
                break;
            case SingleInstanceGuard::IpcRequest::None:
                break;
        }

        SDL_Event event;
        while (SDL_PollEvent(&event)) {
            ImGui_ImplSDL2_ProcessEvent(&event);
#ifndef _WIN32
            if (xdnd_state.initialized &&
                event.type == SDL_SYSWMEVENT &&
                event.syswm.msg &&
                event.syswm.msg->subsystem == SDL_SYSWM_X11) {
                const XEvent& xe = event.syswm.msg->msg.x11.event;
                if (xe.type == ClientMessage) {
                    const Atom mtype = xe.xclient.message_type;
                    if (mtype == xdnd_state.xdnd_enter) {
                        xdnd_state.active_source = static_cast<Window>(xe.xclient.data.l[0]);
                        xdnd_state.has_file_uri = x11_xdnd_source_has_uri_list(
                            xdnd_state.display,
                            xdnd_state.active_source,
                            xdnd_state.xdnd_type_list,
                            xdnd_state.uri_list,
                            xe.xclient.data.l
                        );
                        if (xdnd_state.has_file_uri) {
                            portal_drag_hover_active_ = true;
                        }
                    } else if (mtype == xdnd_state.xdnd_position) {
                        if (xdnd_state.has_file_uri) {
                            const int root_x = static_cast<int>(static_cast<int16_t>((xe.xclient.data.l[2] >> 16) & 0xFFFF));
                            const int root_y = static_cast<int>(static_cast<int16_t>(xe.xclient.data.l[2] & 0xFFFF));
                            int wx = 0, wy = 0;
                            SDL_GetWindowPosition(window, &wx, &wy);
                            portal_drag_hover_x_ = static_cast<float>(root_x - wx);
                            portal_drag_hover_y_ = static_cast<float>(root_y - wy);
                            portal_drag_has_pos_ = true;
                            portal_drag_hover_active_ = true;
                            if (config_.active_page == DesktopPage::Transfers) {
                                const float tsec = static_cast<float>(SDL_GetTicks64()) * 0.001f;
                                portal_drag_overlay_.notify_move(portal_drag_hover_x_, portal_drag_hover_y_, tsec);
                            }
                        }
                    } else if (mtype == xdnd_state.xdnd_leave) {
                        xdnd_state.active_source = 0;
                        xdnd_state.has_file_uri = false;
                        portal_drag_hover_active_ = false;
                        portal_drag_has_pos_ = false;
                        portal_drag_overlay_.clear();
                    } else if (mtype == xdnd_state.xdnd_drop) {
                        // Capture exact Xdnd drop coordinates before SDL_DROPCOMPLETE arrives.
                        xdnd_state.active_source = 0;
                        xdnd_state.has_file_uri = false;
                        portal_drag_hover_active_ = false;
                        portal_drag_overlay_.clear();
                    }
                }
            }
#endif
            if (event.type == SDL_DROPBEGIN) {
                os_file_drag_active_ = true;
                portal_drag_hover_active_ = true;
                pending_drop_files_.clear();
            } else if (event.type == SDL_DROPFILE) {
                if (event.drop.file) {
                    std::string fpath(event.drop.file);
                    SDL_free(event.drop.file);
                    std::error_code ec;
                    if (fs::is_regular_file(fpath, ec)) {
                        pending_drop_files_.push_back(std::move(fpath));
                    }
                }
            } else if (event.type == SDL_DROPCOMPLETE) {
                os_file_drag_active_ = false;
                portal_drag_hover_active_ = false;
                portal_drag_overlay_.clear();
                const bool had_drag_pos = portal_drag_has_pos_;
                const float last_dx = portal_drag_hover_x_;
                const float last_dy = portal_drag_hover_y_;
                portal_drag_has_pos_ = false;
                if (!pending_drop_files_.empty()) {
                    int mx = 0, my = 0;
                    SDL_GetMouseState(&mx, &my);
                    const float drop_x = had_drag_pos ? last_dx : static_cast<float>(mx);
                    const float drop_y = had_drag_pos ? last_dy : static_cast<float>(my);

                    std::vector<ui::TransfersDropTarget> connected_targets;
                    for (const auto& d : devices_) {
                        if (d.connected) {
                            connected_targets.push_back(ui::TransfersDropTarget{d.id, d.name});
                        }
                    }

                    bool send_to_all = false;
                    std::string target_id;

                    if (config_.active_page == DesktopPage::Transfers) {
                        int win_w = 0, win_h = 0;
                        SDL_GetWindowSize(window, &win_w, &win_h);
                        const ui::TransfersDropLayout layout = ui::build_transfers_drop_layout(
                            ImVec2(0.0f, 0.0f),
                            ImVec2(static_cast<float>(win_w), static_cast<float>(win_h)),
                            connected_targets
                        );
                        const ui::TransfersDropHit hit = layout.hit_test(drop_x, drop_y);
                        if (hit.matched) {
                            if (hit.send_to_all) {
                                send_to_all = true;
                            } else {
                                target_id = hit.device_id;
                            }
                        }
                    } else {
                        for (const auto& hb : tile_hitboxes_) {
                            if (!hb.is_pc && hb.connected &&
                                drop_x >= hb.r0.x && drop_x <= hb.r1.x &&
                                drop_y >= hb.r0.y && drop_y <= hb.r1.y) {
                                target_id = hb.screen_id;
                                break;
                            }
                        }
                    }

                    if (!send_to_all && target_id.empty()) {
                        if (connected_targets.size() == 1) {
                            target_id = connected_targets.front().device_id;
                        } else if (connected_targets.size() > 1) {
                            // Never silently default to the first-connected device; prompt explicitly.
                            modal_drop_files_ = pending_drop_files_;
                            drop_target_modal_open_ = true;
                        }
                    }

                    if (send_to_all) {
                        for (const auto& t : connected_targets) {
                            log_verbose("Drop Send-to-All -> %s (%s), %zu file(s)", t.device_name.c_str(), t.device_id.c_str(), pending_drop_files_.size());
                            send_files_to_device(t.device_id, pending_drop_files_, 0x02);
                        }
                    } else if (!target_id.empty()) {
                        log_verbose("Drop target resolved -> %s (pos=(%.0f,%.0f) xdnd=%d), %zu file(s)",
                                    target_id.c_str(), drop_x, drop_y, had_drag_pos ? 1 : 0, pending_drop_files_.size());
                        send_files_to_device(target_id, pending_drop_files_, 0x02);
                    }
                    pending_drop_files_.clear();
                }
            } else if (event.type == SDL_QUIT) {
                if (config_.minimize_to_tray) {
                    window_visible_ = false;
                    SDL_HideWindow(window);
                } else {
                    quit_requested_.store(true);
                }
            } else if (event.type == SDL_WINDOWEVENT &&
                       (event.window.event == SDL_WINDOWEVENT_HIDDEN ||
                        event.window.event == SDL_WINDOWEVENT_MINIMIZED)) {
                portal_drag_hover_active_ = false;
                portal_drag_overlay_.clear();
            } else if (event.type == SDL_WINDOWEVENT &&
                       event.window.event == SDL_WINDOWEVENT_CLOSE) {
                if (config_.minimize_to_tray) {
                    window_visible_ = false;
                    SDL_HideWindow(window);
                } else {
                    quit_requested_.store(true);
                }
            } else if (event.type == SDL_KEYDOWN &&
                       event.key.keysym.sym == SDLK_q &&
                       (event.key.keysym.mod & KMOD_CTRL) != 0 &&
                       state_machine_.owner() == ControlOwner::LocalPc) {
                quit_requested_.store(true);
            }
        }

        input_hook_->poll_events();
        tray_->poll_events();
        drain_ui_tasks();
        poll_clipboard_changes();

        Uint64 now = SDL_GetTicks64();
        float dt = static_cast<float>(now - last_ticks) / 1000.0f;
        last_ticks = now;
        const float anim_time_sec = static_cast<float>(now) * 0.001f;
        if (portal_glow_.intensity > 0.0f) {
            portal_glow_.intensity = std::max(0.0f, portal_glow_.intensity - dt * 1.4f);
        }
#ifndef _WIN32
        if (portal_drag_hover_active_ && xdnd_state.initialized && (now - last_drag_watchdog_ticks >= 150)) {
            last_drag_watchdog_ticks = now;
            if (!x11_pointer_button_down(xdnd_state.display, DefaultRootWindow(xdnd_state.display))) {
                xdnd_state.active_source = 0;
                xdnd_state.has_file_uri = false;
                portal_drag_hover_active_ = false;
                portal_drag_overlay_.clear();
            }
        }
#endif
        if (config_.active_page == DesktopPage::Transfers && portal_drag_hover_active_) {
            portal_drag_overlay_.update(dt);
        } else {
            portal_drag_overlay_.clear();
        }

        const bool remote_active = (state_machine_.owner() == ControlOwner::RemoteAndroid);
        if (window_visible_) {
            const int desired_swap = remote_active ? 0 : 1;
            if (current_swap_interval != desired_swap) {
                SDL_GL_SetSwapInterval(desired_swap);
                current_swap_interval = desired_swap;
            }
            const bool should_render = !remote_active || (now - last_render_ticks >= 16);
            if (should_render) {
                last_render_ticks = now;
                ImGui_ImplOpenGL3_NewFrame();
                ImGui_ImplSDL2_NewFrame();
                ImGui::NewFrame();

                const ImGuiViewport* vp = ImGui::GetMainViewport();
                ImGui::SetNextWindowPos(vp->WorkPos);
                ImGui::SetNextWindowSize(vp->WorkSize);
                ImGui::Begin(
                    "NethrLinkRoot",
                    nullptr,
                    ImGuiWindowFlags_NoTitleBar | ImGuiWindowFlags_NoResize |
                    ImGuiWindowFlags_NoMove | ImGuiWindowFlags_NoCollapse |
                    ImGuiWindowFlags_NoBringToFrontOnFocus
                );

                ui::render_top_header_bar(
                    workspace_, state_machine_, devices_, config_, fonts, ui_actions
                );

                const bool compact_layout = vp->WorkSize.x < 880.0f;
                ui::render_navigation_shell(config_, devices_, adb_.adb_available(), compact_layout, fonts, ui_actions);
                if (!compact_layout) {
                    ImGui::SameLine(0.0f, ui::kSpace8);
                }

                if (config_.active_page != DesktopPage::Displays) {
                    tile_hitboxes_.clear();
                }

                ImGui::BeginChild("ActivePageHost", ImVec2(0.0f, 0.0f), false);
                if (config_.active_page == DesktopPage::Bridge || config_.active_page == DesktopPage::Displays) {
                    ui::render_post_connect_drag_callout(config_, devices_, selected_screen_id_, fonts, ui_actions);
                }
                switch (config_.active_page) {
                    case DesktopPage::Bridge:
                        ui::render_bridge_page(
                            devices_, workspace_, state_machine_, selected_screen_id_,
                            config_, adb_.adb_available(), anim_time_sec, fonts, ui_actions,
                            clipboard_has_files_ ? copied_local_files_.size() : 0
                        );
                        break;
                    case DesktopPage::Displays:
                        ui::render_displays_page(
                            workspace_, state_machine_, portal_glow_, selected_screen_id_,
                            devices_, config_, fonts, ui_actions, anim_time_sec,
                            os_file_drag_active_, &tile_hitboxes_
                        );
                        break;
                    case DesktopPage::Input:
                        ui::render_input_gestures_page(config_, fonts, ui_actions);
                        break;
                    case DesktopPage::Transfers: {
                        DiagnosticsSnapshot diag;
                        diag.adb_available = adb_.adb_available();
                        diag.outbound_packets = outbound_packets_;
                        for (const auto& [did, port] : adb_forwarded_ports_) {
                            diag.forwarded_ports.emplace_back(did, port);
                        }
                        {
                            std::lock_guard<std::mutex> lk(log_mtx_);
                            diag.logs = diagnostic_logs_;
                        }
                        ui::render_transfers_diagnostics_page(
                            devices_, transfers_, diag, log_copy_feedback_,
                            clipboard_has_files_ ? copied_local_files_.size() : 0,
                            config_.dev_mode, fonts, ui_actions,
                            transfer_feedback_, transfer_feedback_is_error_,
                            transfer_history_
                        );
                        break;
                    }
                    case DesktopPage::Settings:
                        ui::render_settings_page(config_, fonts, ui_actions);
                        break;
                    case DesktopPage::About:
                        ui::render_about_page(adb_.adb_available(), config_, fonts, ui_actions);
                        break;
                    case DesktopPage::Privacy:
                        ui::render_privacy_page(releases_copy_feedback_, fonts);
                        break;
                }
                ImGui::EndChild();

                ui::render_usb_assistant_modal(config_.show_usb_assistant, adb_.adb_available(), devices_, fonts, ui_actions);
                ui::render_releases_qr_modal(config_.show_releases_qr_modal, releases_copy_feedback_, fonts, ui_actions);
                ui::render_onboarding_modal(
                    config_.show_onboarding_modal,
                    adb_.adb_available(),
                    releases_copy_feedback_,
                    config_,
                    fonts,
                    ui_actions
                );

                if (drop_target_modal_open_) {
                    ImGui::OpenPopup("Send Dropped Files");
                }
                if (ImGui::BeginPopupModal("Send Dropped Files", &drop_target_modal_open_, ImGuiWindowFlags_AlwaysAutoResize)) {
                    ImGui::Text("Select target device for %zu file(s):", modal_drop_files_.size());
                    size_t modal_conn = 0;
                    for (const auto& d : devices_) {
                        if (!d.connected) continue;
                        ++modal_conn;
                        if (ImGui::Button(d.name.c_str(), ImVec2(260, 0))) {
                            send_files_to_device(d.id, modal_drop_files_, 0x02);
                            modal_drop_files_.clear();
                            drop_target_modal_open_ = false;
                            ImGui::CloseCurrentPopup();
                        }
                    }
                    if (modal_conn >= 2) {
                        if (ImGui::Button("Send to All Connected Devices", ImVec2(260, 0))) {
                            for (const auto& d : devices_) {
                                if (d.connected) send_files_to_device(d.id, modal_drop_files_, 0x02);
                            }
                            modal_drop_files_.clear();
                            drop_target_modal_open_ = false;
                            ImGui::CloseCurrentPopup();
                        }
                    }
                    if (ImGui::Button("Cancel", ImVec2(260, 0))) {
                        modal_drop_files_.clear();
                        drop_target_modal_open_ = false;
                        ImGui::CloseCurrentPopup();
                    }
                    ImGui::EndPopup();
                }

                if (config_.active_page == DesktopPage::Transfers && portal_drag_hover_active_) {
                    std::vector<ui::TransfersDropTarget> connected_targets;
                    for (const auto& d : devices_) {
                        if (d.connected) {
                            connected_targets.push_back(ui::TransfersDropTarget{d.id, d.name});
                        }
                    }
                    ui::render_transfers_portal_drag_overlay(
                        ImGui::GetForegroundDrawList(),
                        vp->Pos,
                        ImVec2(vp->Pos.x + vp->Size.x, vp->Pos.y + vp->Size.y),
                        anim_time_sec,
                        portal_drag_overlay_,
                        fonts.sans_semibold ? fonts.sans_semibold : ImGui::GetFont(),
                        connected_targets,
                        portal_drag_has_pos_,
                        portal_drag_hover_x_,
                        portal_drag_hover_y_
                    );
                }

                ImGui::End();

                ImGui::Render();
                glViewport(0, 0, static_cast<int>(io.DisplaySize.x), static_cast<int>(io.DisplaySize.y));
                const auto& clear_col = ui::current_palette().canvas_bg;
                glClearColor(clear_col.x, clear_col.y, clear_col.z, 1.0f);
                glClear(GL_COLOR_BUFFER_BIT);
                ImGui_ImplOpenGL3_RenderDrawData(ImGui::GetDrawData());
                SDL_GL_SwapWindow(window);
                if (remote_active) {
                    input_hook_->poll_events();
                }
            }
            if (remote_active) {
                Uint64 elapsed = SDL_GetTicks64() - frame_start;
                if (elapsed < 2) {
                    SDL_Delay(static_cast<Uint32>(2 - elapsed));
                }
            }
        } else {
            SDL_Delay(remote_active ? 2 : 8);
        }
    }

    // Remove the tray icon immediately on Quit before slower network/ADB teardown.
    quit_requested_.store(true);
    tray_->shutdown();
    input_hook_->shutdown();
    save_layout();
    save_prefs();
    for (const auto& [did, port] : adb_forwarded_ports_) {
        std::string serial = serial_for_adb_device(did);
        if (!serial.empty()) {
            adb_.remove_forward(serial, port);
        }
    }
    adb_forwarded_ports_.clear();
    adb_.stop();
    net_.stop();
    wait_bg_workers();
    single_instance_.release();

    ui::shutdown_portal_texture();
    ImGui_ImplOpenGL3_Shutdown();
    ImGui_ImplSDL2_Shutdown();
    ImGui::DestroyContext();
    SDL_GL_DeleteContext(gl_ctx);
    SDL_DestroyWindow(window);
    SDL_Quit();
    return 0;
}

} // namespace nethrlink::desktop

#include "net/adb_manager.hpp"

#include <array>
#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <filesystem>
#include <sstream>
#include <vector>

#ifdef _WIN32
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>
#else
#include <cerrno>
#include <dirent.h>
#include <poll.h>
#include <signal.h>
#include <sys/prctl.h>
#include <sys/wait.h>
#include <unistd.h>
#endif

namespace fs = std::filesystem;

namespace nethrlink::desktop {

namespace {

constexpr const char* kDaemonLaunchShell =
    "pkg=$(pm path com.nethrlink.app 2>/dev/null | head -n1 | cut -d: -f2); "
    "if [ -n \"$pkg\" ]; then "
    "pkill -f 'com.nethrlink.app.accessibility.NethrInputDaemon$' 2>/dev/null || true; "
    "CLASSPATH=\"$pkg\" setsid app_process / com.nethrlink.app.accessibility.NethrInputDaemon --ensure-v2 "
    "</dev/null >/dev/null 2>&1 & sleep 0.35; fi";

bool is_valid_adb_serial(const std::string& s) noexcept {
    if (s.empty() || s.front() == '-') return false;
    for (unsigned char c : s) {
        if (c <= 0x20 || c == 0x7f) return false;
    }
    return true;
}

#ifdef _WIN32
void append_win32_arg(std::string& cmdline, const std::string& arg) {
    if (!cmdline.empty()) cmdline.push_back(' ');
    const bool need_quotes = arg.empty() || arg.find_first_of(" \t\n\v\"") != std::string::npos;
    if (!need_quotes) {
        cmdline += arg;
        return;
    }
    cmdline.push_back('"');
    size_t backslashes = 0;
    for (char ch : arg) {
        if (ch == '\\') {
            ++backslashes;
        } else if (ch == '"') {
            cmdline.append(backslashes * 2 + 1, '\\');
            cmdline.push_back('"');
            backslashes = 0;
        } else {
            cmdline.append(backslashes, '\\');
            cmdline.push_back(ch);
            backslashes = 0;
        }
    }
    cmdline.append(backslashes * 2, '\\');
    cmdline.push_back('"');
}
#endif

std::string run_process_capture(
    const std::vector<std::string>& argv,
    int& exit_code,
    const std::atomic<bool>* running_flag = nullptr
) {
    exit_code = -1;
    if (argv.empty() || argv[0].empty()) return {};
#ifdef _WIN32
    SECURITY_ATTRIBUTES sa{};
    sa.nLength = sizeof(sa);
    sa.bInheritHandle = TRUE;

    HANDLE read_pipe = nullptr, write_pipe = nullptr;
    if (!CreatePipe(&read_pipe, &write_pipe, &sa, 0)) return {};
    SetHandleInformation(read_pipe, HANDLE_FLAG_INHERIT, 0);

    STARTUPINFOA si{};
    si.cb = sizeof(si);
    si.dwFlags = STARTF_USESTDHANDLES | STARTF_USESHOWWINDOW;
    si.wShowWindow = SW_HIDE;
    si.hStdOutput = write_pipe;
    si.hStdError = write_pipe;

    std::string mutable_cmd;
    for (const auto& a : argv) {
        append_win32_arg(mutable_cmd, a);
    }

    PROCESS_INFORMATION pi{};
    BOOL ok = CreateProcessA(
        nullptr, mutable_cmd.data(), nullptr, nullptr, TRUE,
        CREATE_NO_WINDOW, nullptr, nullptr, &si, &pi
    );
    CloseHandle(write_pipe);
    if (!ok) {
        CloseHandle(read_pipe);
        return {};
    }

    std::string out;
    char buf[512];
    const auto deadline = std::chrono::steady_clock::now() + std::chrono::milliseconds(4000);
    bool timed_out = false;
    while (true) {
        DWORD avail = 0;
        if (PeekNamedPipe(read_pipe, nullptr, 0, nullptr, &avail, nullptr) && avail > 0) {
            DWORD bytes_read = 0;
            if (ReadFile(read_pipe, buf, sizeof(buf), &bytes_read, nullptr) && bytes_read > 0) {
                out.append(buf, bytes_read);
                continue;
            }
        }
        DWORD wr = WaitForSingleObject(pi.hProcess, 50);
        if (wr == WAIT_OBJECT_0) {
            while (PeekNamedPipe(read_pipe, nullptr, 0, nullptr, &avail, nullptr) && avail > 0) {
                DWORD bytes_read = 0;
                if (!ReadFile(read_pipe, buf, sizeof(buf), &bytes_read, nullptr) || bytes_read == 0) break;
                out.append(buf, bytes_read);
            }
            break;
        }
        if ((running_flag && !running_flag->load()) || std::chrono::steady_clock::now() >= deadline) {
            timed_out = true;
            break;
        }
    }
    if (timed_out) {
        TerminateProcess(pi.hProcess, 1);
        WaitForSingleObject(pi.hProcess, 500);
        exit_code = -2;
        CloseHandle(pi.hProcess);
        CloseHandle(pi.hThread);
        CloseHandle(read_pipe);
        return out + "\n[timeout after 4000ms]";
    }
    DWORD code = 0;
    if (GetExitCodeProcess(pi.hProcess, &code)) {
        exit_code = static_cast<int>(code);
    }
    CloseHandle(pi.hProcess);
    CloseHandle(pi.hThread);
    CloseHandle(read_pipe);
    return out;
#else
    std::vector<char*> exec_argv;
    exec_argv.reserve(argv.size() + 1);
    for (const auto& a : argv) {
        exec_argv.push_back(const_cast<char*>(a.c_str()));
    }
    exec_argv.push_back(nullptr);

    int pipefd[2]{-1, -1};
    if (::pipe(pipefd) != 0) return {};

    pid_t pid = ::fork();
    if (pid < 0) {
        ::close(pipefd[0]);
        ::close(pipefd[1]);
        return {};
    }
    if (pid == 0) {
        ::prctl(PR_SET_PDEATHSIG, SIGKILL);
        ::close(pipefd[0]);
        ::dup2(pipefd[1], STDOUT_FILENO);
        ::dup2(pipefd[1], STDERR_FILENO);
        ::close(pipefd[1]);
        // Never leak parent TCP/UDP sockets into the spawned adb server daemon.
        if (DIR* d = ::opendir("/proc/self/fd")) {
            int dir_fd = ::dirfd(d);
            struct dirent* ent = nullptr;
            while ((ent = ::readdir(d)) != nullptr) {
                char* endp = nullptr;
                long fd = std::strtol(ent->d_name, &endp, 10);
                if (endp != ent->d_name && *endp == '\0' && fd >= 3 && fd != dir_fd) {
                    ::close(static_cast<int>(fd));
                }
            }
            ::closedir(d);
        } else {
            long max_fd = ::sysconf(_SC_OPEN_MAX);
            if (max_fd <= 0 || max_fd > 4096) max_fd = 1024;
            for (int fd = 3; fd < static_cast<int>(max_fd); ++fd) {
                ::close(fd);
            }
        }
        ::execvp(exec_argv[0], exec_argv.data());
        ::_exit(127);
    }

    ::close(pipefd[1]);
    std::string out;
    char buf[512];
    const auto deadline = std::chrono::steady_clock::now() + std::chrono::milliseconds(4000);
    bool timed_out = false;
    while (true) {
        if (running_flag && !running_flag->load()) {
            timed_out = true;
            break;
        }
        auto now = std::chrono::steady_clock::now();
        if (now >= deadline) {
            timed_out = true;
            break;
        }
        int rem_ms = static_cast<int>(std::chrono::duration_cast<std::chrono::milliseconds>(deadline - now).count());
        struct pollfd pfd{pipefd[0], POLLIN, 0};
        int pr = ::poll(&pfd, 1, std::min(100, std::max(1, rem_ms)));
        if (pr > 0) {
            ssize_t n = ::read(pipefd[0], buf, sizeof(buf));
            if (n > 0) {
                out.append(buf, static_cast<size_t>(n));
            } else {
                break;
            }
        } else if (pr == 0) {
            continue;
        } else if (errno != EINTR) {
            break;
        }
    }
    ::close(pipefd[0]);

    if (timed_out) {
        ::kill(pid, SIGKILL);
        int st = 0;
        ::waitpid(pid, &st, 0);
        exit_code = -2;
        return out + "\n[timeout after 4000ms]";
    }

    int status = 0;
    if (::waitpid(pid, &status, 0) > 0) {
        exit_code = WIFEXITED(status) ? WEXITSTATUS(status) : -1;
    }
    return out;
#endif
}

} // namespace

AdbManager::~AdbManager() {
    stop();
}

std::string AdbManager::find_adb_binary() {
#ifdef _WIN32
    const char* exe_name = "adb.exe";
    char exe_buf[MAX_PATH]{};
    if (GetModuleFileNameA(nullptr, exe_buf, MAX_PATH) > 0) {
        fs::path beside = fs::path(exe_buf).parent_path() / exe_name;
        if (fs::exists(beside)) return beside.string();
    }
    const char* local_app = std::getenv("LOCALAPPDATA");
    if (local_app) {
        fs::path sdk_adb = fs::path(local_app) / "Android" / "Sdk" / "platform-tools" / exe_name;
        if (fs::exists(sdk_adb)) return sdk_adb.string();
    }
    return "adb.exe";
#else
    if (const char* home = std::getenv("HOME")) {
        fs::path sdk_adb = fs::path(home) / "Android" / "Sdk" / "platform-tools" / "adb";
        if (fs::exists(sdk_adb)) return sdk_adb.string();
    }
    for (const char* p : {"/usr/bin/adb", "/usr/local/bin/adb"}) {
        if (fs::exists(p)) return p;
    }
    return "adb";
#endif
}

void AdbManager::start(std::function<void(std::vector<ManagedDevice>)> on_devices_changed) {
    if (running_.exchange(true)) return;
    callback_ = std::move(on_devices_changed);
    adb_path_ = find_adb_binary();
    worker_ = std::thread(&AdbManager::worker_loop, this);
}

void AdbManager::stop() {
    if (!running_.exchange(false)) return;
    if (worker_.joinable()) {
        worker_.join();
    }
}

void AdbManager::trigger_scan_now() {
    scan_requested_.store(true);
}

bool AdbManager::forward_device(const std::string& serial, uint16_t local_port, uint16_t remote_port) {
    if (!is_valid_adb_serial(serial)) return false;
    int code = -1;
    std::string out = run_process_capture(
        {
            adb_path_,
            "-s",
            serial,
            "forward",
            "tcp:" + std::to_string(local_port),
            "tcp:" + std::to_string(remote_port),
        },
        code,
        &running_
    );
    if (code != 0) {
        std::fprintf(stderr, "[NethrLink][ADB] forward failed (code=%d): %s\n", code, out.c_str());
    }
    return code == 0;
}

bool AdbManager::remove_forward(const std::string& serial, uint16_t local_port) {
    if (!is_valid_adb_serial(serial)) return false;
    int code = -1;
    run_process_capture(
        {
            adb_path_,
            "-s",
            serial,
            "forward",
            "--remove",
            "tcp:" + std::to_string(local_port),
        },
        code
    );
    return code == 0;
}

void AdbManager::ensure_input_daemon(const std::string& serial) {
    if (!is_valid_adb_serial(serial)) return;
    int code = -1;
    // Launch NethrInputDaemon detached under ADB shell (port 55129); --ensure-v2 upgrades any legacy daemon.
    run_process_capture(
        {adb_path_, "-s", serial, "shell", kDaemonLaunchShell},
        code,
        &running_
    );
}

std::vector<ManagedDevice> AdbManager::query_devices() {
    int code = -1;
    std::string output = run_process_capture({adb_path_, "devices", "-l"}, code, &running_);
    if (code != 0) {
        adb_available_.store(false);
        return {};
    }
    adb_available_.store(true);

    std::vector<ManagedDevice> devices;
    std::istringstream iss(output);
    std::string line;
    while (std::getline(iss, line)) {
        if (line.empty() || line.rfind("List of devices", 0) == 0 || line.rfind("* daemon", 0) == 0) {
            continue;
        }
        std::istringstream ls(line);
        std::string serial, state;
        if (!(ls >> serial >> state)) continue;

        ManagedDevice dev;
        dev.id = "adb:" + serial;
        dev.address = serial;
        dev.transport = TransportType::UsbAdb;

        std::string token;
        std::string model_name;
        while (ls >> token) {
            if (token.rfind("model:", 0) == 0) {
                model_name = token.substr(6);
                for (char& c : model_name) {
                    if (c == '_') c = ' ';
                }
            }
        }
        dev.name = model_name.empty() ? ("Android (" + serial + ")") : model_name;

        if (state == "device") {
            dev.adb_status = AdbDeviceStatus::Ready;
            dev.status_message = "Detected over USB";
        } else if (state == "unauthorized") {
            dev.adb_status = AdbDeviceStatus::Unauthorized;
            dev.status_message = "Tap 'Allow USB debugging' on Android";
        } else if (state == "no" || line.find("no permissions") != std::string::npos) {
            dev.adb_status = AdbDeviceStatus::NoPermissions;
            dev.status_message = "USB permissions required (check udev rules)";
        } else {
            dev.adb_status = AdbDeviceStatus::Offline;
            dev.status_message = "Device offline";
        }
        devices.push_back(std::move(dev));
    }
    return devices;
}

void AdbManager::worker_loop() {
    std::string last_sig;
    std::vector<std::string> last_ready_ids;
    auto extract_ready = [](const std::vector<ManagedDevice>& devs) {
        std::vector<std::string> ids;
        for (const auto& d : devs) {
            if (d.adb_status == AdbDeviceStatus::Ready) ids.push_back(d.id);
        }
        return ids;
    };
    auto contains_id = [](const std::vector<std::string>& ids, const std::string& target) {
        for (const auto& id : ids) {
            if (id == target) return true;
        }
        return false;
    };

    while (running_.load()) {
        auto list = query_devices();
        auto cur_ready = extract_ready(list);
        bool lost_ready = false;
        for (const auto& prev_id : last_ready_ids) {
            if (!contains_id(cur_ready, prev_id)) {
                lost_ready = true;
                break;
            }
        }
        // Debounce transient ADB daemon stalls or RNDIS re-enumeration before dropping active sessions.
        if ((lost_ready || !adb_available_.load()) && !last_ready_ids.empty() && running_.load()) {
            std::this_thread::sleep_for(std::chrono::milliseconds(250));
            if (running_.load()) {
                list = query_devices();
                cur_ready = extract_ready(list);
            }
        }

        std::string sig = adb_available_.load() ? "1:" : "0:";
        for (const auto& d : list) {
            sig += d.id + "#" + std::to_string(static_cast<int>(d.adb_status)) + ";";
        }
        if (sig != last_sig || scan_requested_.exchange(false)) {
            for (const auto& prev_id : last_ready_ids) {
                if (!contains_id(cur_ready, prev_id)) {
                    std::fprintf(
                        stderr,
                        "[NethrLink][ADB] Ready USB device vanished: %s (adb_available=%d)\n",
                        prev_id.c_str(),
                        adb_available_.load() ? 1 : 0
                    );
                }
            }
            last_sig = sig;
            last_ready_ids = std::move(cur_ready);
            if (callback_) {
                callback_(std::move(list));
            }
        }

        for (int i = 0; i < 20 && running_.load(); ++i) {
            if (scan_requested_.load()) break;
            std::this_thread::sleep_for(std::chrono::milliseconds(100));
        }
    }
}

} // namespace nethrlink::desktop

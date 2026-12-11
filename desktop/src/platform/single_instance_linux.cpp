#include "platform/single_instance.hpp"

#include <cctype>
#include <cerrno>
#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <dirent.h>
#include <fcntl.h>
#include <fstream>
#include <set>
#include <signal.h>
#include <string>
#include <sys/file.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/un.h>
#include <thread>
#include <unistd.h>
#include <vector>

namespace nethrlink::desktop {

namespace {

void build_ipc_paths(char* lock_out, size_t lock_sz, char* sock_out, size_t sock_sz) {
    const char* runtime = std::getenv("XDG_RUNTIME_DIR");
    if (runtime && runtime[0] != '\0') {
        std::snprintf(lock_out, lock_sz, "%s/nethrlink.lock", runtime);
        std::snprintf(sock_out, sock_sz, "%s/nethrlink.sock", runtime);
    } else {
        unsigned uid = static_cast<unsigned>(::getuid());
        std::snprintf(lock_out, lock_sz, "/tmp/nethrlink-%u.lock", uid);
        std::snprintf(sock_out, sock_sz, "/tmp/nethrlink-%u.sock", uid);
    }
}

bool send_ipc_command(const char* sock_path, const char* msg) {
    int fd = ::socket(AF_UNIX, SOCK_STREAM, 0);
    if (fd < 0) return false;
    sockaddr_un addr{};
    addr.sun_family = AF_UNIX;
    if (std::strlen(sock_path) >= sizeof(addr.sun_path)) {
        ::close(fd);
        return false;
    }
    std::strcpy(addr.sun_path, sock_path);
    if (::connect(fd, reinterpret_cast<sockaddr*>(&addr), sizeof(addr)) != 0) {
        ::close(fd);
        return false;
    }
    size_t len = std::strlen(msg);
    ssize_t wr = ::write(fd, msg, len);
    (void)wr;
    ::close(fd);
    return true;
}

std::set<pid_t> collect_self_ancestors() {
    std::set<pid_t> anc;
    pid_t cur = ::getpid();
    for (int depth = 0; depth < 32 && cur > 1; ++depth) {
        if (!anc.insert(cur).second) break;
        std::string stat_path = "/proc/" + std::to_string(cur) + "/stat";
        std::ifstream ifs(stat_path);
        if (!ifs) break;
        std::string line;
        std::getline(ifs, line);
        size_t rparen = line.rfind(')');
        if (rparen == std::string::npos || rparen + 2 >= line.size()) break;
        char state = 0;
        pid_t ppid = 0;
        if (std::sscanf(line.c_str() + rparen + 2, "%c %d", &state, &ppid) != 2) break;
        cur = ppid;
    }
    return anc;
}

std::string basename_of(const std::string& p) {
    size_t pos = p.find_last_of('/');
    return (pos == std::string::npos) ? p : p.substr(pos + 1);
}

std::string to_lower_ascii(std::string s) {
    for (char& c : s) {
        c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    }
    return s;
}

bool is_nethrlink_process(pid_t pid, uid_t self_uid) {
    std::string proc_dir = "/proc/" + std::to_string(pid);
    struct stat st{};
    if (::stat(proc_dir.c_str(), &st) != 0 || st.st_uid != self_uid) {
        return false;
    }

    // Ignore zombie/dead processes so we don't wait on already-exited PIDs.
    {
        std::ifstream stat_ifs(proc_dir + "/stat");
        std::string stat_line;
        if (std::getline(stat_ifs, stat_line)) {
            size_t rparen = stat_line.rfind(')');
            if (rparen != std::string::npos && rparen + 2 < stat_line.size()) {
                char state = stat_line[rparen + 2];
                if (state == 'Z' || state == 'X' || state == 'x') {
                    return false;
                }
            }
        }
    }

    // Never target AppImage FUSE runtime daemons (e.g. NethrLink-x86_64.AppImage)
    // or shell wrappers: killing the FUSE daemon unmounts our own/other AppDir
    // mid-execution and triggers SIGBUS. Target only the actual nethrlink binary.
    char exe_buf[512]{};
    ssize_t exe_len = ::readlink((proc_dir + "/exe").c_str(), exe_buf, sizeof(exe_buf) - 1);
    if (exe_len > 0) {
        exe_buf[exe_len] = '\0';
        const char* self_appimage = std::getenv("APPIMAGE");
        if (self_appimage && self_appimage[0] != '\0' && std::strcmp(exe_buf, self_appimage) == 0) {
            return false;
        }
        std::string exe_base = to_lower_ascii(basename_of(exe_buf));
        if (exe_base.find(".appimage") != std::string::npos) {
            return false;
        }
        if (exe_base == "nethrlink") {
            return true;
        }
    }

    std::ifstream comm_ifs(proc_dir + "/comm");
    std::string comm;
    std::getline(comm_ifs, comm);
    if (to_lower_ascii(comm) == "nethrlink") {
        return true;
    }

    std::ifstream cmd_ifs(proc_dir + "/cmdline", std::ios::binary);
    if (!cmd_ifs) return false;
    std::string cmdline((std::istreambuf_iterator<char>(cmd_ifs)), std::istreambuf_iterator<char>());
    if (cmdline.empty()) return false;

    size_t first_nul = cmdline.find('\0');
    std::string argv0 = cmdline.substr(0, first_nul);
    std::string base0 = to_lower_ascii(basename_of(argv0));
    return base0 == "nethrlink";
}

std::vector<pid_t> find_other_nethrlink_pids() {
    std::vector<pid_t> pids;
    const auto ancestors = collect_self_ancestors();
    const uid_t self_uid = ::getuid();

    DIR* dir = ::opendir("/proc");
    if (!dir) return pids;
    while (dirent* ent = ::readdir(dir)) {
        if (!ent->d_name[0] || !std::isdigit(static_cast<unsigned char>(ent->d_name[0]))) {
            continue;
        }
        char* endp = nullptr;
        long v = std::strtol(ent->d_name, &endp, 10);
        if (!endp || *endp != '\0' || v <= 1) continue;
        pid_t pid = static_cast<pid_t>(v);
        if (ancestors.count(pid)) continue;
        if (is_nethrlink_process(pid, self_uid)) {
            pids.push_back(pid);
        }
    }
    ::closedir(dir);
    return pids;
}

void terminate_other_instances(const char* sock_path, int lock_fd) {
    bool sent_quit = send_ipc_command(sock_path, "QUIT\n");
    if (sent_quit && lock_fd >= 0) {
        for (int i = 0; i < 60; ++i) {
            if (::flock(lock_fd, LOCK_EX | LOCK_NB) == 0) {
                break;
            }
            std::this_thread::sleep_for(std::chrono::milliseconds(20));
        }
    }

    auto stragglers = find_other_nethrlink_pids();
    if (stragglers.empty()) return;

    for (pid_t pid : stragglers) {
        ::kill(pid, SIGTERM);
    }
    for (int i = 0; i < 50; ++i) {
        std::this_thread::sleep_for(std::chrono::milliseconds(20));
        auto remaining = find_other_nethrlink_pids();
        if (remaining.empty()) return;
    }

    auto stubborn = find_other_nethrlink_pids();
    for (pid_t pid : stubborn) {
        ::kill(pid, SIGKILL);
    }
    std::this_thread::sleep_for(std::chrono::milliseconds(50));
}

} // namespace

SingleInstanceGuard::~SingleInstanceGuard() {
    release();
}

bool SingleInstanceGuard::acquire_or_notify_existing() {
    char lock_path[256]{};
    build_ipc_paths(lock_path, sizeof(lock_path), sock_path_, sizeof(sock_path_));

    lock_fd_ = ::open(lock_path, O_CREAT | O_RDWR, 0600);
    if (lock_fd_ >= 0) {
        if (::flock(lock_fd_, LOCK_EX | LOCK_NB) != 0) {
            if (errno == EWOULDBLOCK || errno == EAGAIN) {
                terminate_other_instances(sock_path_, lock_fd_);
            }
        } else if (!find_other_nethrlink_pids().empty()) {
            // Also clean up older AppImages/instances that predate lock-file coordination.
            terminate_other_instances(sock_path_, lock_fd_);
        }

        if (::flock(lock_fd_, LOCK_EX | LOCK_NB) != 0) {
            // Final attempt after straggler cleanup
            std::this_thread::sleep_for(std::chrono::milliseconds(100));
            if (::flock(lock_fd_, LOCK_EX | LOCK_NB) != 0) {
                // Fall back to notifying existing socket if lock is still held
                send_ipc_command(sock_path_, "SHOW\n");
                ::close(lock_fd_);
                lock_fd_ = -1;
                return false;
            }
        }
    } else if (!find_other_nethrlink_pids().empty()) {
        terminate_other_instances(sock_path_, -1);
    }

    ::unlink(sock_path_);
    listen_fd_ = ::socket(AF_UNIX, SOCK_STREAM | SOCK_NONBLOCK, 0);
    if (listen_fd_ >= 0) {
        sockaddr_un addr{};
        addr.sun_family = AF_UNIX;
        if (std::strlen(sock_path_) < sizeof(addr.sun_path)) {
            std::strcpy(addr.sun_path, sock_path_);
            if (::bind(listen_fd_, reinterpret_cast<sockaddr*>(&addr), sizeof(addr)) == 0) {
                ::chmod(sock_path_, 0600);
                ::listen(listen_fd_, 4);
            } else {
                ::close(listen_fd_);
                listen_fd_ = -1;
            }
        } else {
            ::close(listen_fd_);
            listen_fd_ = -1;
        }
    }
    return true;
}

SingleInstanceGuard::IpcRequest SingleInstanceGuard::poll_ipc_request() {
    if (listen_fd_ < 0) return IpcRequest::None;
    IpcRequest req = IpcRequest::None;
    for (;;) {
        int cfd = ::accept(listen_fd_, nullptr, nullptr);
        if (cfd < 0) break;
        char buf[32]{};
        ssize_t n = ::read(cfd, buf, sizeof(buf) - 1);
        if (n > 0) {
            if (std::strncmp(buf, "QUIT", 4) == 0) {
                req = IpcRequest::Quit;
            } else if (std::strncmp(buf, "SHOW", 4) == 0 && req != IpcRequest::Quit) {
                req = IpcRequest::Show;
            }
        }
        ::close(cfd);
    }
    return req;
}

void SingleInstanceGuard::release() {
    if (listen_fd_ >= 0) {
        ::close(listen_fd_);
        listen_fd_ = -1;
    }
    if (sock_path_[0] != '\0') {
        ::unlink(sock_path_);
        sock_path_[0] = '\0';
    }
    if (lock_fd_ >= 0) {
        ::flock(lock_fd_, LOCK_UN);
        ::close(lock_fd_);
        lock_fd_ = -1;
    }
}

} // namespace nethrlink::desktop

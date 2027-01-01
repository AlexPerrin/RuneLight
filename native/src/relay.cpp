#include "relay.h"

#include <arpa/inet.h>
#include <fcntl.h>
#include <netinet/tcp.h>
#include <sys/socket.h>
#include <unistd.h>

#include <algorithm>
#include <cerrno>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <memory>
#include <set>
#include <thread>

#include "log.h"

namespace relay {
namespace {

constexpr int kGamePort = 43594;  // where the game connects to a world

std::string g_file, g_address;
int g_port = 0;

struct Pair {
    const int client, server;
    Pair(int c, int s) : client(c), server(s) {}
    Pair(const Pair&) = delete;
    ~Pair() {
        close(client);
        close(server);
    }
};

bool send_all(int to, const char* buf, size_t size) {
    for (size_t sent = 0; sent < size;) {
        ssize_t n = send(to, buf + sent, size - sent, MSG_NOSIGNAL);
        if (n < 0 && errno != EINTR) return false;
        if (n > 0) sent += n;
    }
    return true;
}

// One direction. Its end is passed on and the other direction runs on.
void carry(const std::shared_ptr<Pair>& p, int from, int to) {
    char buf[16384];
    ssize_t n;
    while ((n = recv(from, buf, sizeof buf, 0)) > 0 || (n < 0 && errno == EINTR))
        if (n > 0 && !send_all(to, buf, n)) {
            shutdown(from, SHUT_RD);  // the other side is gone: what comes still has nowhere to go
            return;
        }
    shutdown(to, SHUT_WR);
}

// The browser's request for the sign-in form is answered here: go to the server itself. Android freezes this app soon after the
// browser covers it, and a form that came through it could not be sent. `first` gets what was read of any other request.
bool sends_browser_on(int client, std::string* first) {
    static const std::string kForm = "GET /oauth2/auth?";
    char buf[4096];
    for (;;) {
        ssize_t n = recv(client, buf, sizeof buf, 0);
        if (n < 0 && errno == EINTR) continue;
        if (n <= 0) return false;
        first->append(buf, n);
        if (first->compare(0, kForm.size(), kForm, 0, std::min(first->size(), kForm.size())) != 0) return false;
        if (first->find("\r\n\r\n") != std::string::npos) break;
        if (first->size() > 65536) return false;
    }
    // From /oauth2/auth? to the first space or control character: no line of the answer is the request's to write.
    auto path_end = std::find_if(first->begin() + 4, first->end(), [](unsigned char c) { return c <= ' ' || c == 127; });
    std::string path(first->begin() + 4, path_end);
    std::string answer = "HTTP/1.1 302 Found\r\nLocation: http://" + g_address + path +
                         "\r\nCache-Control: no-store\r\nContent-Length: 0\r\nConnection: close\r\n\r\n";
    send_all(client, answer.data(), answer.size());
    return true;
}

void connection(int client, sockaddr_in to, bool http) {
    std::string first;
    if (http && sends_browser_on(client, &first)) {
        close(client);
        return;
    }
    int server = socket(AF_INET, SOCK_STREAM | SOCK_CLOEXEC, 0);
    if (server < 0) {
        close(client);
        return;
    }
    auto p = std::make_shared<Pair>(client, server);
    int on = 1;
    for (int fd : {client, server}) {
        setsockopt(fd, IPPROTO_TCP, TCP_NODELAY, &on, sizeof on);
        setsockopt(fd, SOL_SOCKET, SO_KEEPALIVE, &on, sizeof on);
    }
    if (connect(server, reinterpret_cast<sockaddr*>(&to), sizeof to) != 0) {
        LOGE("relay: the server does not answer on port %d: %s", ntohs(to.sin_port), strerror(errno));
        return;
    }
    if (!send_all(server, first.data(), first.size())) return;
    std::thread([p] { carry(p, p->server, p->client); }).detach();
    carry(p, client, server);
}

void listen_on(int port, sockaddr_in to, bool http) {
    int fd = socket(AF_INET, SOCK_STREAM | SOCK_CLOEXEC, 0), on = 1;
    sockaddr_in at{};
    at.sin_family = AF_INET;
    at.sin_port = htons(static_cast<uint16_t>(port));
    at.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
    setsockopt(fd, SOL_SOCKET, SO_REUSEADDR, &on, sizeof on);
    if (fd < 0 || bind(fd, reinterpret_cast<sockaddr*>(&at), sizeof at) != 0 || listen(fd, 64) != 0) {
        LOGE("relay: port %d is another's (adb reverse?): %s", port, strerror(errno));
        if (fd >= 0) close(fd);
        return;
    }
    LOGI("relay: loopback port %d goes to the server's %d", port, ntohs(to.sin_port));
    std::thread([fd, to, http] {
        for (;;) {
            int client = accept4(fd, nullptr, nullptr, SOCK_CLOEXEC);
            if (client >= 0) std::thread(connection, client, to, http).detach();
            else if (errno != EINTR && errno != ECONNABORTED) usleep(100000);  // out of descriptors: until one is free
        }
    }).detach();
}

// An address as text, for the file and the browser: of what the relay connects to, never of what was typed.
std::string host_of(const sockaddr_in& at) {
    char host[INET_ADDRSTRLEN] = {};
    inet_ntop(AF_INET, &at.sin_addr, host, sizeof host);
    return host;
}

std::string text_of(const sockaddr_in& at) { return host_of(at) + ":" + std::to_string(ntohs(at.sin_port)); }

}  // namespace

std::string parse(const std::string& text, sockaddr_in* to) {
    size_t colon = text.find(':');
    std::string host = text.substr(0, colon), port = colon == std::string::npos ? "" : text.substr(colon + 1);
    sockaddr_in at{};
    at.sin_family = AF_INET;
    // Android takes 010.8.8.8 for 10.8.8.8, and a browser for 8.8.8.8: an address is taken only as it is written back.
    if (inet_pton(AF_INET, host.c_str(), &at.sin_addr) != 1 || host_of(at) != host) return "Type its IP address, such as 192.168.1.20:8084";
    if (port.empty() || port.size() > 5 || port.find_first_not_of("0123456789") != std::string::npos || atoi(port.c_str()) < 1 || atoi(port.c_str()) > 65535)
        return "Add its port, such as " + host + ":8084";
    unsigned a = ntohl(at.sin_addr.s_addr) >> 24, b = ntohl(at.sin_addr.s_addr) >> 16 & 255;
    if (!(a == 10 || (a == 172 && b / 16 == 1) || (a == 192 && b == 168) || (a == 100 && b / 64 == 1)))
        return "Only an address of a home network or of Tailscale is taken";
    at.sin_port = htons(static_cast<uint16_t>(atoi(port.c_str())));
    *to = at;
    return "";
}

int loopback_port(const char* data, size_t size) {
    static constexpr char kUrl[] = "http://127.0.0.1:", kPath[] = "/jav_config.ws";
    const char* end = data + size;
    for (const char* p = data; (p = static_cast<const char*>(memmem(p, end - p, kUrl, sizeof kUrl - 1))); p++) {
        const char* q = p + sizeof kUrl - 1;
        int port = 0;
        for (; q < end && *q >= '0' && *q <= '9' && port <= 65535; q++) port = port * 10 + (*q - '0');
        if (static_cast<size_t>(end - q) >= sizeof kPath - 1 && memcmp(q, kPath, sizeof kPath - 1) == 0) return port;
    }
    return 0;
}

void start(const std::string& file, int port) {
    g_file = file;
    g_port = port;
    if (!port) return;
    char text[32] = {};
    if (FILE* f = fopen(file.c_str(), "r")) {
        if (!fgets(text, sizeof text, f)) text[0] = 0;
        fclose(f);
    }
    if (!text[0]) return;
    sockaddr_in to;
    if (std::string why = parse(text, &to); !why.empty()) {
        LOGE("relay: the address kept is refused: %s", why.c_str());
        return;
    }
    g_address = text_of(to);
    // The server's jav_config may name its http port as it is: the world list is read there.
    for (int p : std::set<int>{port, ntohs(to.sin_port)}) listen_on(p, to, true);
    sockaddr_in game = to;
    game.sin_port = htons(kGamePort);
    listen_on(kGamePort, game, false);
}

bool takes_address() { return g_port != 0; }

std::string address() { return g_address; }

std::string set_address(const std::string& text) {
    sockaddr_in to;
    if (std::string why = parse(text, &to); !why.empty()) return why;
    std::string next = g_file + ".new";
    FILE* f = fopen(next.c_str(), "w");
    bool kept = f && fputs(text_of(to).c_str(), f) >= 0;
    if (f) kept = fclose(f) == 0 && kept;
    if (!kept || rename(next.c_str(), g_file.c_str()) != 0) return std::string("The address could not be kept: ") + strerror(errno);
    return "";
}

}  // namespace relay

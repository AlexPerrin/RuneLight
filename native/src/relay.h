// The server's address as set on the phone. An APK built for the phone's own loopback (SERVER=127.0.0.1:<port>) reaches a server
// through `adb reverse`; with an address set it needs no cable: libosrsrl listens on the same loopback ports and carries each
// connection there. So everything that names loopback (the jav_config, the world list, the sign-in) stays true.
// The browser alone is sent on to the server itself, for the form it shows.
// Only a build with ASK_SERVER (CMakeLists.txt) does it, which no release is.
#pragma once
#include <netinet/in.h>

#include <string>

namespace relay {

// "<IPv4>:<port>" of a private network: 10/8, 172.16/12, 192.168/16, 100.64/10 (Tailscale's). Returns why it is refused, or "".
std::string parse(const std::string& text, sockaddr_in* to);

// The loopback port of the jav_config URL in that part of the game library; 0 when it has none there.
int loopback_port(const char* data, size_t size);

// Reads the address kept in `file` and, when there is one, listens. `port`: loopback_port's. Call it before the game's first request.
void start(const std::string& file, int port);

// Whether this app takes an address (false where start was not called); the one it has ("" none).
bool takes_address();
std::string address();

// Keeps an address for the next start. Returns why it is refused, or "".
std::string set_address(const std::string& text);

}  // namespace relay

// Opt-in friends-list probe (setprop debug.osrsrl.friendprobe 1, then restart the game), for the
// mobile friends tab stuck at "Loading friends list" after login (state 1, FRIENDLIST_LOADED,
// never followed by state 2 from UPDATE_FRIENDLIST although the server sends both in order).
// It logs every change of the state across a server packet (game::set_packet_probe), and by inline hooks (ELF vaddrs, build 242):
//   0x401174 UPDATE_FRIENDLIST reader (FriendSystem*, buf, len, ...) (case 0x19): entry/exit;
//   0x40151c friends clear (FriendSystem*, ...) (writes state 0): entry, with its caller.
// FriendSystem = *(Client +0x46c0); state +0x150 (0 none, 1 loaded, 2 list received).
// Off unless the property is set at startup, so normal builds run these unhooked.
#include "friends_probe.h"

#include <sys/system_properties.h>

#include "game.h"
#include "got_hook.h"
#include "inline_hook.h"
#include "log.h"

namespace {

constexpr uintptr_t kUpdateFriends = 0x403bc4;
constexpr uintptr_t kClearFriends = 0x403f6c;
constexpr uint32_t kSmallPrologue[4] = {0xa9be7bfd, 0xf9000bf3, 0x910003fd, 0xaa0003f3};
constexpr uint32_t kFriendSystem = 0x4718;
constexpr uint32_t kState = 0x150;

using Fn = __uint128_t (*)(uint64_t, uint64_t, uint64_t, uint64_t, uint64_t, uint64_t, uint64_t, uint64_t);
Fn g_update = nullptr, g_clear = nullptr;
uintptr_t g_base = 0;
int g_last_state = -100;
unsigned long g_calls = 0;

int state_of_fs(uintptr_t fs) { return fs ? *reinterpret_cast<const int32_t*>(fs + kState) : -1; }
int state_of_client(uintptr_t client) {
    return client ? state_of_fs(*reinterpret_cast<const uintptr_t*>(client + kFriendSystem)) : -1;
}

void on_packet(uintptr_t client, bool after) {
    static int before = -1;
    int now = state_of_client(client);
    if (!after) { before = now; return; }
    g_calls++;
    if (now != before || now != g_last_state)
        LOGI("friendprobe dispatch #%lu cycle %d: state %d -> %d (last seen %d)", g_calls, game::cycle(), before, now, g_last_state);
    g_last_state = now;
}

__uint128_t hook_update(uint64_t a0, uint64_t a1, uint64_t a2, uint64_t a3, uint64_t a4, uint64_t a5, uint64_t a6, uint64_t a7) {
    int before = state_of_fs(a0);
    __uint128_t r = g_update(a0, a1, a2, a3, a4, a5, a6, a7);
    LOGI("friendprobe UPDATE_FRIENDLIST len %u cycle %d: state %d -> %d", static_cast<unsigned>(a2), game::cycle(), before,
         state_of_fs(a0));
    return r;
}

__uint128_t hook_clear(uint64_t a0, uint64_t a1, uint64_t a2, uint64_t a3, uint64_t a4, uint64_t a5, uint64_t a6, uint64_t a7) {
    uintptr_t caller = reinterpret_cast<uintptr_t>(__builtin_return_address(0)) - g_base;
    int before = state_of_fs(a0);
    __uint128_t r = g_clear(a0, a1, a2, a3, a4, a5, a6, a7);
    LOGI("friendprobe clear from 0x%lx cycle %d: state %d -> %d", static_cast<unsigned long>(caller), game::cycle(), before,
         state_of_fs(a0));
    return r;
}

}  // namespace

void friends_probe_install(const char* module) {
    char value[PROP_VALUE_MAX] = "";
    if (__system_property_get("debug.osrsrl.friendprobe", value) <= 0 || value[0] != '1') return;
    g_base = module_base(module);
    if (!g_base) return;
    g_update = reinterpret_cast<Fn>(inline_hook(g_base + kUpdateFriends, kSmallPrologue, reinterpret_cast<void*>(hook_update)));
    g_clear = reinterpret_cast<Fn>(inline_hook(g_base + kClearFriends, kSmallPrologue, reinterpret_cast<void*>(hook_clear)));
    game::set_packet_probe(on_packet);
    LOGI("friendprobe: update %s, clear %s", g_update ? "hooked" : "failed", g_clear ? "hooked" : "failed");
}

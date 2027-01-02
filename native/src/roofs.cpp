// Roof removal in the scene's own draw (0x6fabf0). For each tile the draw compares the level the tile stands on (Tile +0x14c)
// with the highest level it was asked for, and leaves the tile out, and out of picking, when it is higher. The viewport asks for the player's
// plane under a roof, else for all. Here it is asked for all, and the tiles over a roof to hide stand one level higher for that call alone.
#include "roofs.h"

#include <algorithm>
#include <array>
#include <atomic>
#include <cstdlib>
#include <utility>

#include "game.h"
#include "inline_hook.h"
#include "log.h"

namespace roofs {
namespace {

// (scene, renderer, camera x, height, y, pitch, yaw, highest level, cycle): docs/offsets.md "Scene draw"
using DrawFn = void (*)(uintptr_t, uintptr_t, int, int, int, int, int, int, int);
constexpr uintptr_t kSceneDraw = 0x6fabf0;
constexpr uint32_t kSceneDrawCode[4] = {0xd10343ff, 0xa9077bfd, 0xa9086ffc, 0xa90967fa};
constexpr uintptr_t kZoneRenderer = 0x1ddcc30;  // byte: the game's experimental renderer, which draws levels of 8 x 8 tiles in one piece
constexpr uint32_t kPlanes = 0x944, kSizeX = 0x948, kSizeY = 0x94c, kTiles = 0x968, kTileLevel = 0x14c;
constexpr uint32_t kOccluderLevel = 0x42c;  // whose walls may hide what is behind them: those up to this level
constexpr int kLowPitch = 2480;             // of 16384 a turn: from above it no roof is between

uintptr_t g_base = 0;
DrawFn g_draw = nullptr;
std::atomic<int> g_mode{0};
int g_loads = 0;
std::vector<int32_t> g_roofs;  // empty until the host has built them for this scene
int g_hovered[2] = {-1, -1};

using Hidden = std::vector<int32_t>;  // roof numbers, sorted
Hidden g_hidden;                      // the last frame's, with its plane and the tiles under them
int g_plane = -1, g_highest = 0;
std::vector<uint16_t> g_cells;  // x * kSize + y
std::vector<std::pair<int32_t*, int32_t>> g_raised;

template <typename T>
T at(uintptr_t p) { return *reinterpret_cast<const T*>(p); }

bool inside(int x, int y) { return x >= 0 && y >= 0 && x < kSize && y < kSize; }

int32_t cell(int plane, int x, int y) { return g_roofs[(static_cast<size_t>(plane) * kSize + x) * kSize + y]; }

int32_t* level_of(uintptr_t scene, int plane, int cell) {
    auto tile = at<uintptr_t>(at<uintptr_t>(scene + kTiles) + (static_cast<size_t>(plane) * kSize * kSize + cell) * 0x10 + 8);
    return tile ? reinterpret_cast<int32_t*>(tile + kTileLevel) : nullptr;
}

/** As desktop's client chooses them each frame. */
Hidden to_hide(int mode, int plane, int cam_x, int cam_y, int pitch) {
    Hidden out;
    auto add = [&](int x, int y) {
        if (!inside(x, y)) return;
        int32_t id = cell(plane, x, y) & ~kFlagged;
        if (id && std::find(out.begin(), out.end(), id) == out.end()) out.push_back(id);
    };
    game::Point fine = game::player_fine();
    int px = fine.x >> 7, py = fine.y >> 7;
    if (mode & 1) add(px, py);
    if ((mode & 2) && game::menu_open()) add(g_hovered[0], g_hovered[1]);
    if (mode & 4) {
        game::Point d = game::walk_destination();
        add(d.x, d.y);
    }
    int x = cam_x >> 7, y = cam_y >> 7;
    if ((mode & 8) && pitch < kLowPitch && inside(px, py) && inside(x, y)) {
        int dx = std::abs(px - x), dy = -std::abs(py - y), sx = x < px ? 1 : -1, sy = y < py ? 1 : -1, e = dx + dy;
        while (x != px || y != py) {
            if (cell(plane, x, y) & kFlagged) add(x, y);
            if (2 * e >= dy) {
                e += dy;
                x += sx;
            } else {
                e += dx;
                y += sy;
            }
        }
    }
    std::sort(out.begin(), out.end());
    return out;
}

void hide(Hidden hidden, int plane) {
    if (hidden == g_hidden && plane == g_plane) return;
    g_hidden = std::move(hidden);
    g_plane = plane;
    g_cells.clear();
    if (g_hidden.empty()) return;
    for (int i = 0; i < kSize * kSize; i++)
        if (std::binary_search(g_hidden.begin(), g_hidden.end(), g_roofs[static_cast<size_t>(plane) * kSize * kSize + i] & ~kFlagged))
            g_cells.push_back(static_cast<uint16_t>(i));
}

void hook_draw(uintptr_t scene, uintptr_t renderer, int cam_x, int height, int cam_y, int pitch, int yaw, int highest, int cycle) {
    if (scene != game::scene_address()) return g_draw(scene, renderer, cam_x, height, cam_y, pitch, yaw, highest, cycle);  // a boat's
    int mode = g_mode.load(std::memory_order_relaxed), plane = game::scene_plane(), planes = at<int32_t>(scene + kPlanes);
    if (!mode || g_roofs.empty() || at<uint8_t>(g_base + kZoneRenderer) || plane < 0 || plane >= planes || planes > 4 ||
        at<int32_t>(scene + kSizeX) != kSize || at<int32_t>(scene + kSizeY) != kSize || !at<uintptr_t>(scene + kTiles)) {
        hide({}, plane);
        g_highest = highest;
        return g_draw(scene, renderer, cam_x, height, cam_y, pitch, yaw, highest, cycle);
    }
    hide(to_hide(mode, plane, cam_x, cam_y, pitch), plane);
    g_highest = planes - 1;
    g_raised.clear();
    for (uint16_t c : g_cells)
        for (int p = 0; p < planes; p++)
            if (int32_t* level = level_of(scene, p, c); level && *level > plane) {
                g_raised.emplace_back(level, *level);
                *level = planes;
            }
    // A wall that is not drawn hides nothing: with a roof left out, only the walls of the player's plane and below are taken to.
    auto* occluders = reinterpret_cast<int32_t*>(scene + kOccluderLevel);
    int32_t before = *occluders;
    *occluders = g_hidden.empty() ? planes - 1 : plane;
    g_draw(scene, renderer, cam_x, height, cam_y, pitch, yaw, planes - 1, cycle);
    *occluders = before;
    for (auto [level, was] : g_raised) *level = was;
}

}  // namespace

void install(uintptr_t base) {
    g_base = base;
    g_draw = reinterpret_cast<DrawFn>(inline_hook(g_base + kSceneDraw, kSceneDrawCode, reinterpret_cast<void*>(hook_draw)));
    LOGI("roofs: scene draw hook %s", g_draw ? "installed" : "FAILED");
}

void set_mode(int mode) { g_mode.store(mode, std::memory_order_relaxed); }

void set_roofs(std::vector<int32_t> cells) {
    g_roofs = cells.size() == size_t{4} * kSize * kSize ? std::move(cells) : std::vector<int32_t>{};
    g_plane = -1;
}

void set_hovered(int x, int y) {
    g_hovered[0] = x;
    g_hovered[1] = y;
}

void scene_loaded() {
    g_loads++;
    set_roofs({});
    set_hovered(-1, -1);
}

int scene_loads() { return g_loads; }

bool drawn(int x, int y) {
    uintptr_t scene = game::scene_address();
    if (!g_draw || !scene || !inside(x, y) || !at<uintptr_t>(scene + kTiles) || at<int32_t>(scene + kSizeX) != kSize || at<int32_t>(scene + kSizeY) != kSize) return false;
    int c = x * kSize + y, plane = game::scene_plane();
    if (std::find(g_cells.begin(), g_cells.end(), c) != g_cells.end()) return false;
    for (int p = 0; p < std::min(at<int32_t>(scene + kPlanes), 4); p++)
        if (int32_t* level = level_of(scene, p, c); level && *level > plane && *level <= g_highest) return true;
    return false;
}

}  // namespace roofs

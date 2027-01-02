#pragma once
#include <cstdint>
#include <vector>

// RuneLite's roof removal (Scene.setRoofRemovalMode, buildRoofs): which tiles over the player's plane the scene's draw leaves out.
// The game hides every roof at once; with a mode set and the roofs known, only those the mode asks for are hidden.
// Game thread, but for set_mode.
namespace roofs {
constexpr int kSize = 104;              // tiles of the scene, a side
constexpr int32_t kFlagged = 1 << 30;   // in a cell of set_roofs: the map marks the tile as under a roof

void install(uintptr_t base);           // before the scene is first drawn
void set_mode(int mode);                // 1 over the player, 2 over the hovered tile, 4 over the destination, 8 between camera and player; 0 the game's own
void set_roofs(std::vector<int32_t> cells);  // [plane][x][y]: the roof's number, or 0, with kFlagged; of the scene as it stands
void set_hovered(int x, int y);         // the scene tile the open menu is for
void scene_loaded();                    // the game builds the top scene anew: the roofs are another's
int scene_loads();                      // how often it did
bool drawn(int x, int y);               // the last frame drew something over the player's plane at that scene tile
}  // namespace roofs

#pragma once
#include <cstdint>

// Makes the game's HTTPS safe on its several HTTP threads. `base` is the game library's load base; the library must be
// the build the offsets are for (game::init() was true). Call it from JNI_OnLoad, before the game's first request.
void https_locks_install(uintptr_t base);

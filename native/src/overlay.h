#pragma once
#include <cstdint>
#include <EGL/egl.h>
#include <vector>

// Draws the overlay into `surface`; call on the render thread just before eglSwapBuffers.
void overlay_frame(EGLDisplay display, EGLSurface surface);
// The game destroys this context: what the overlay made in it goes too. Android may give the next one the same handle.
void overlay_context_gone(EGLContext context);

// Plugin overlay frames, produced by the Java host on the game thread.
void overlay_screen_size(int* width, int* height);
// Back buffer of width*height RGBA (premultiplied) pixels for the producer to fill.
uint8_t* overlay_back_buffer(int width, int height);
// The layers plugins draw in, by where the game's own drawing leaves room for them: after the scene, after what is over the
// heads (the two lie in the game's interface buffer, so every interface is drawn over them), and over the finished frame.
enum OverlayLayer { kAboveScene, kUnderWidgets, kOverGame, kOverlayLayers };
// Makes the back buffer that layer's picture; width 0 empties the layer.
void overlay_publish(int layer, int width, int height);
// Blends kAboveScene or kUnderWidgets into the game's interface buffer (ARGB, not premultiplied, 0 where nothing is drawn).
void overlay_draw(int layer, uint32_t* pixels, int width, int height);

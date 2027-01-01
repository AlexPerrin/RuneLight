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
// The layers plugins draw in, by where the game's own drawing leaves room for them: after the scene, after what is over the
// heads, and after the interfaces, before the game's menu. All lie in the game's interface buffer, so what it draws later is over them.
enum OverlayLayer { kAboveScene, kUnderWidgets, kAboveWidgets };
// Has the layer drawn (client_thread::draw_layer) and blended into the game's interface buffer: ARGB, not premultiplied, 0 where nothing is drawn.
void overlay_draw(int layer, uint32_t* pixels, int width, int height);
// The picture of the layer that is drawn now, premultiplied RGBA.
void overlay_picture(const uint8_t* picture, int width, int height, int stride);

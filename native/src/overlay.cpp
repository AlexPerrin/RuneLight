#include <EGL/egl.h>
#include <GLES3/gl3.h>
#include <sys/system_properties.h>
#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstdlib>
#include <atomic>
#include <mutex>
#include <unistd.h>
#include <cfloat>
#include <cstring>
#include <string>
#include <unordered_map>
#include <vector>

#include "client_thread.h"
#include "game.h"
#include "imgui.h"
#include "jni_bridge.h"
#include "imgui_impl_opengl3.h"
#include "log.h"
#include "overlay.h"

namespace {

// The game swaps from more than one thread/context (loader + main renderer), so
// each EGL context gets its own ImGui context and GL backend objects. ImGui's
// current-context pointer is process-global, hence the mutex.
struct ContextState {
    ImGuiContext* imgui = nullptr;
    GLuint plugin_tex = 0;
    uint64_t plugin_seq = 0;  // frame uploaded into plugin_tex
    std::chrono::steady_clock::time_point last_frame = std::chrono::steady_clock::now();
    uint64_t frames = 0;
};

std::mutex g_mutex;
std::unordered_map<EGLContext, ContextState> g_states;

std::atomic<int> g_screen_w{0}, g_screen_h{0};
// The picture over the finished frame, premultiplied RGBA; the drawing thread writes it, each context uploads it once.
std::mutex g_frame_mutex;
std::vector<uint8_t> g_front;
int g_front_w = 0, g_front_h = 0;
uint64_t g_front_seq = 0;

// The game's interface buffer while a layer of the scene is drawn into it; the drawing thread's.
struct Target { uint32_t* pixels = nullptr; int width = 0, height = 0; };
Target g_target;

uint32_t over(uint32_t s, uint32_t d) {
    const uint32_t a = s >> 24;
    if (a == 255 || !d) return s;
    if (!a) return d;
    const uint32_t under = (d >> 24) * (255 - a) / 255, sum = a + under;
    auto mix = [&](int at) { return ((s >> at & 0xff) * a + (d >> at & 0xff) * under) / sum << at; };
    return sum << 24 | mix(16) | mix(8) | mix(0);
}

// Most of a layer is empty. Its pixels are premultiplied ABGR words.
void blend(const uint8_t* picture, int stride) {
    for (int y = 0; y < g_target.height; y++) {
        const uint8_t* row = picture + static_cast<size_t>(y) * stride;
        uint32_t* to = g_target.pixels + static_cast<size_t>(y) * g_target.width;
        for (int x = 0; x < g_target.width; x++) {
            uint64_t two;
            while (x + 2 <= g_target.width && (memcpy(&two, row + x * 4, 8), !two)) x += 2;
            if (x >= g_target.width) break;
            uint32_t v;
            memcpy(&v, row + x * 4, 4);
            if (!v) continue;
            uint32_t a = v >> 24, r = v & 0xff, g = v >> 8 & 0xff, b = v >> 16 & 0xff;
            if (a && a < 255) {
                r = std::min(255u, (r * 255 + a / 2) / a);
                g = std::min(255u, (g * 255 + a / 2) / a);
                b = std::min(255u, (b * 255 + a / 2) / a);
            }
            to[x] = over(a << 24 | r << 16 | g << 8 | b, to[x]);
        }
    }
}

// The bitmap is premultiplied; ImGui's backend blends with SRC_ALPHA.
void premultiplied_blend(const ImDrawList*, const ImDrawCmd*) { glBlendFuncSeparate(GL_ONE, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA); }

// Uploads the newest plugin frame into this context's texture; false if none is shown.
bool update_plugin_texture(ContextState& st) {
    std::lock_guard lock(g_frame_mutex);
    if (g_front_w <= 0) return false;
    if (st.plugin_seq != g_front_seq) {
        if (!st.plugin_tex) {
            glGenTextures(1, &st.plugin_tex);
            glBindTexture(GL_TEXTURE_2D, st.plugin_tex);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        }
        glBindTexture(GL_TEXTURE_2D, st.plugin_tex);
        glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, g_front_w, g_front_h, 0, GL_RGBA, GL_UNSIGNED_BYTE, g_front.data());
        st.plugin_seq = g_front_seq;
    }
    return true;
}

// Our own debug window is drawn only when asked: `setprop debug.osrsrl.overlay 1` shows a compact
// status block, `2` shows it in full (NPC list and recent events); checked about once a second.
// It takes no touches (ImGui is given none), but a full one covers much of
// the game's left side.
int debug_window_mode() {
    static std::atomic<int64_t> next_check{0};
    static std::atomic<int> mode{0};
    int64_t now = std::chrono::steady_clock::now().time_since_epoch().count();
    if (now >= next_check.load(std::memory_order_relaxed)) {
        char value[PROP_VALUE_MAX] = {};
        __system_property_get("debug.osrsrl.overlay", value);
        mode = !strcmp(value, "1") ? 1 : !strcmp(value, "2") ? 2 : 0;
        next_check = now + std::chrono::nanoseconds(std::chrono::seconds(1)).count();
    }
    return mode;
}

ContextState& state_for(EGLContext ctx, int height) {
    auto [it, inserted] = g_states.try_emplace(ctx);
    ContextState& st = it->second;
    if (inserted) {
        st.imgui = ImGui::CreateContext();
        ImGui::SetCurrentContext(st.imgui);
        ImGuiIO& io = ImGui::GetIO();
        io.IniFilename = nullptr;  // the game's own ImGui uses imgui.ini; don't collide
        ImGui::StyleColorsDark();
        // Phones run at 1080p+; scale against a 720p baseline.
        float scale = height > 720 ? height / 720.0f : 1.0f;
        ImGui::GetStyle().ScaleAllSizes(scale);
        io.FontGlobalScale = scale;
        ImGui_ImplOpenGL3_Init("#version 300 es");
        LOGI("overlay initialised for context %p on tid %d (scale %.2f)", ctx, gettid(), scale);
    }
    ImGui::SetCurrentContext(st.imgui);
    return st;
}

}  // namespace

void overlay_screen_size(int* width, int* height) {
    *width = g_screen_w;
    *height = g_screen_h;
}

void overlay_draw(int layer, uint32_t* pixels, int width, int height) {
    g_target = {pixels, width, height};
    client_thread::draw_layer(layer);
    g_target = {};
}

void overlay_picture(int layer, const uint8_t* picture, int width, int height, int stride) {
    if (layer != kOverGame) {
        if (g_target.pixels && width == g_target.width && height == g_target.height) blend(picture, stride);
        return;
    }
    const size_t row = static_cast<size_t>(width) * 4;
    std::lock_guard lock(g_frame_mutex);
    bool same = width == g_front_w && height == g_front_h;
    if (!same) g_front.resize(row * height);
    for (int y = 0; y < height; y++) {
        uint8_t* to = g_front.data() + y * row;
        if (same && !memcmp(to, picture + static_cast<size_t>(y) * stride, row)) continue;
        memcpy(to, picture + static_cast<size_t>(y) * stride, row);
        g_front_seq++;
    }
    g_front_w = width;
    g_front_h = height;
}

void overlay_context_gone(EGLContext context) {
    std::lock_guard lock(g_mutex);
    auto it = g_states.find(context);
    if (it == g_states.end()) return;
    EGLContext current = eglGetCurrentContext();
    if (current == context || current == EGL_NO_CONTEXT) {  // in another's, the same names are other objects
        ImGui::SetCurrentContext(it->second.imgui);
        ImGui_ImplOpenGL3_Shutdown();
        ImGui::DestroyContext(it->second.imgui);
    }
    g_states.erase(it);
}

void overlay_frame(EGLDisplay display, EGLSurface surface) {
    EGLContext ctx = eglGetCurrentContext();
    if (ctx == EGL_NO_CONTEXT) return;

    EGLint w = 0, h = 0;
    eglQuerySurface(display, surface, EGL_WIDTH, &w);
    eglQuerySurface(display, surface, EGL_HEIGHT, &h);
    if (w <= 0 || h <= 0) return;

    g_screen_w = w;
    g_screen_h = h;

    std::lock_guard lock(g_mutex);
    ContextState& st = state_for(ctx, h);

    auto now = std::chrono::steady_clock::now();
    ImGuiIO& io = ImGui::GetIO();
    io.DisplaySize = ImVec2((float)w, (float)h);
    io.DeltaTime = std::max(1e-4f, std::chrono::duration<float>(now - st.last_frame).count());
    st.last_frame = now;
    st.frames++;

    GLint prev_fbo = 0;
    glGetIntegerv(GL_DRAW_FRAMEBUFFER_BINDING, &prev_fbo);
    glBindFramebuffer(GL_DRAW_FRAMEBUFFER, 0);

    ImGui_ImplOpenGL3_NewFrame();
    ImGui::NewFrame();
    if (update_plugin_texture(st)) {
        ImDrawList* bg = ImGui::GetBackgroundDrawList();
        bg->AddCallback(premultiplied_blend, nullptr);
        bg->AddImage(static_cast<ImTextureID>(st.plugin_tex), ImVec2(0, 0), ImVec2((float)w, (float)h));
        bg->AddCallback(ImDrawCallback_ResetRenderState, nullptr);
    }
    if (int mode = debug_window_mode()) {
        bool full = mode == 2;
        ImGui::SetNextWindowPos(ImVec2(16, 16), ImGuiCond_Always);
        ImGui::SetNextWindowBgAlpha(full ? 0.6f : 0.4f);
        ImGui::Begin("osrsrl", nullptr,
                     ImGuiWindowFlags_NoDecoration | ImGuiWindowFlags_AlwaysAutoResize | ImGuiWindowFlags_NoInputs);
        if (!full) ImGui::SetWindowFontScale(0.8f);
        ImGui::Text("RuneLite host: hooked (build %s)", game::build_name());
        ImGui::Text("%dx%d  %.0f fps  frame %llu  tid %d", w, h, io.Framerate, (unsigned long long)st.frames, gettid());
        if (game::available()) {
            ImGui::Text("gameState %d  cycle %d  server tick %d", game::game_state(), game::cycle(), game::server_tick());
            if (game::game_state() == 30) {
                game::Point w = game::player_world(), l = game::player_local_tile(), f = game::player_fine();
                ImGui::Text("player world %d,%d,%d  scene %d,%d  local %d,%d", w.x, w.y, game::player_plane(), l.x, l.y, f.x, f.y);
                if (full) {
                    for (const game::Npc& n : client_thread::npcs())
                        ImGui::Text("npc #%d %s (%d) at %d,%d", n.index, n.name.c_str(), n.id, n.world_x, n.world_y);
                } else {
                    ImGui::Text("%zu npcs  (setprop debug.osrsrl.overlay 2: full)", client_thread::npcs().size());
                }
            }
            ImGui::Text("client thread: %s, %llu cycles", client_thread::installed() ? "hooked" : "not hooked",
                        (unsigned long long)client_thread::cycles());
            ImGui::Text("plugin host: %s", jni_bridge_status());
            if (full)
                for (const std::string& line : client_thread::recent_events()) ImGui::TextUnformatted(line.c_str());
        }
        ImGui::End();
    }
    ImGui::Render();
    ImGui_ImplOpenGL3_RenderDrawData(ImGui::GetDrawData());

    glBindFramebuffer(GL_DRAW_FRAMEBUFFER, prev_fbo);
}

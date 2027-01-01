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
// Double buffer for plugin overlay frames. The producer fills `back` without the lock
// (only it touches back), then overlay_publish swaps under the lock.
std::mutex g_frame_mutex;
std::vector<uint8_t> g_back, g_front;
int g_front_w = 0, g_front_h = 0;
uint64_t g_front_seq = 0;

// A layer of the scene, as the game's interface buffer holds pixels, and only what is drawn: most of it is empty, and it is
// blended in at each frame.
struct Run { uint32_t at, length; };
struct Runs {
    int width = 0, height = 0;
    std::vector<Run> runs;
    std::vector<uint32_t> pixels;
};
Runs g_runs[kOverGame];

void publish_runs(Runs& out, int width, int height) {
    std::lock_guard lock(g_frame_mutex);
    out.runs.clear();
    out.pixels.clear();
    out.width = width;
    out.height = height;
    const size_t n = static_cast<size_t>(width) * height;
    if (!n || g_back.size() != n * 4) return;
    const uint8_t* p = g_back.data();
    auto word = [p](size_t i) { uint32_t v; memcpy(&v, p + i * 4, 4); return v; };
    auto pair = [p](size_t i) { uint64_t v; memcpy(&v, p + i * 4, 8); return v; };
    for (size_t i = 0; i < n;) {
        while (i + 2 <= n && !pair(i)) i += 2;
        if (i >= n) break;
        if (!word(i)) { i++; continue; }
        const size_t from = i;
        for (uint32_t v; i < n && (v = word(i)) != 0; i++) {  // premultiplied ABGR
            uint32_t a = v >> 24, r = v & 0xff, g = v >> 8 & 0xff, b = v >> 16 & 0xff;
            if (a && a < 255) {
                r = std::min(255u, (r * 255 + a / 2) / a);
                g = std::min(255u, (g * 255 + a / 2) / a);
                b = std::min(255u, (b * 255 + a / 2) / a);
            }
            out.pixels.push_back(a << 24 | r << 16 | g << 8 | b);
        }
        out.runs.push_back({static_cast<uint32_t>(from), static_cast<uint32_t>(i - from)});
    }
}

uint32_t over(uint32_t s, uint32_t d) {
    const uint32_t a = s >> 24;
    if (a == 255 || !d) return s;
    if (!a) return d;
    const uint32_t under = (d >> 24) * (255 - a) / 255, sum = a + under;
    auto mix = [&](int at) { return ((s >> at & 0xff) * a + (d >> at & 0xff) * under) / sum << at; };
    return sum << 24 | mix(16) | mix(8) | mix(0);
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

uint8_t* overlay_back_buffer(int width, int height) {
    if (width <= 0 || height <= 0 || width > 8192 || height > 8192) return nullptr;
    g_back.resize(static_cast<size_t>(width) * height * 4);
    return g_back.data();
}

void overlay_publish(int layer, int width, int height) {
    if (layer != kOverGame) {
        if (layer >= 0 && layer < kOverGame) publish_runs(g_runs[layer], width, height);
        return;
    }
    std::lock_guard lock(g_frame_mutex);
    if (width > 0 && g_back.size() == static_cast<size_t>(width) * height * 4) {
        g_back.swap(g_front);
        g_front_w = width;
        g_front_h = height;
    } else {
        g_front_w = g_front_h = 0;
    }
    g_front_seq++;
}

void overlay_draw(int layer, uint32_t* pixels, int width, int height) {
    std::lock_guard lock(g_frame_mutex);
    const Runs& r = g_runs[layer];
    if (r.width != width || r.height != height) return;  // the canvas was resized: the next picture fits again
    const uint32_t* s = r.pixels.data();
    for (const Run& run : r.runs)
        for (uint32_t *d = pixels + run.at, *end = d + run.length; d != end; d++, s++) *d = over(*s, *d);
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

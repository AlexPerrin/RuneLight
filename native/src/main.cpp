// libosrsrl.so: loaded by the patched com.jagex.android.b.a() right after the game library.
#include <EGL/egl.h>
#include <jni.h>
#include <sys/system_properties.h>

#include "agent.h"
#include "client_thread.h"
#include "crash_log.h"
#include "frame_capture.h"
#include "game.h"
#include "gl_trace.h"
#include "got_hook.h"
#include "https_locks.h"
#include "jni_bridge.h"
#include "log.h"
#include "net_trace.h"
#include "friends_probe.h"
#include "overlay.h"
#include "relay.h"
#include "npc_probe.h"
#include "script_hooks.h"

namespace {

constexpr const char* kGameLib = "liblibs.hal.system.osclient.so";

using SwapFn = EGLBoolean (*)(EGLDisplay, EGLSurface);
SwapFn g_orig_swap = nullptr;

EGLBoolean hook_eglSwapBuffers(EGLDisplay display, EGLSurface surface) {
    overlay_frame(display, surface);
    frame_capture_frame(display, surface);
    gl_trace_frame();
    return g_orig_swap(display, surface);
}

using DestroyContextFn = EGLBoolean (*)(EGLDisplay, EGLContext);
DestroyContextFn g_orig_destroy_context = nullptr;

EGLBoolean hook_eglDestroyContext(EGLDisplay display, EGLContext context) {
    overlay_context_gone(context);
    return g_orig_destroy_context(display, context);
}

}  // namespace

extern "C" JNIEXPORT jint JNI_OnLoad(JavaVM* vm, void*) {
    LOGI("libosrsrl loaded; game lib base %p", reinterpret_cast<void*>(module_base(kGameLib)));
    // `setprop debug.osrsrl.off 1`: install nothing (A/B tests against the stock game code).
    char off[PROP_VALUE_MAX] = {};
    if (__system_property_get("debug.osrsrl.off", off) > 0 && off[0] == '1') {
        LOGI("debug.osrsrl.off=1: no hooks, no host");
        return JNI_VERSION_1_6;
    }
    crash_log_install(kGameLib);
    g_orig_swap = reinterpret_cast<SwapFn>(got_hook(kGameLib, "eglSwapBuffers", reinterpret_cast<void*>(hook_eglSwapBuffers)));
    if (!g_orig_swap) {
        LOGE("eglSwapBuffers hook failed; overlay disabled");
        g_orig_swap = eglSwapBuffers;
    }
    g_orig_destroy_context = reinterpret_cast<DestroyContextFn>(
        got_hook(kGameLib, "eglDestroyContext", reinterpret_cast<void*>(hook_eglDestroyContext)));
    if (!g_orig_destroy_context) LOGE("eglDestroyContext hook failed");
#ifdef ASK_SERVER
    int loopback = 0;
    module_constants(kGameLib, [&](const char* data, size_t size) { if (!loopback) loopback = relay::loopback_port(data, size); });
    relay::start("/data/data/" + package_name() + "/files/server-address", loopback);
#endif
    net_trace_init(kGameLib);
    gl_trace_init(kGameLib);
    npc_probe_install(kGameLib);
    friends_probe_install(kGameLib);
    if (game::init()) {
        https_locks_install(module_base(kGameLib));
        if (client_thread::install()) script_hooks::install();
    }
    agent_start();
    jni_bridge_start(vm);
    return JNI_VERSION_1_6;
}

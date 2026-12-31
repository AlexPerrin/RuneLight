// The game links OpenSSL 1.0.2o and libcurl into its library and runs requests on several threads. Both leave part of their
// thread safety to the application, and the game does neither:
//   OpenSSL calls the application's lock function around its shared state; with none set its locks do nothing. Two requests
//   that end together then change the table of per-thread error states at once and free it twice (curl_easy_cleanup ->
//   ERR_remove_thread_state 0x269254), which aborts the app.
//   curl_global_init is to run once before any thread does. Left out, the first curl_easy_init runs it, and a second
//   thread that asks meanwhile goes on with an OpenSSL that is half set up.
#include "https_locks.h"

#include <mutex>

#include "log.h"

namespace {

constexpr uintptr_t kSetLockingCallback = 0x267ed8;  // CRYPTO_set_locking_callback(void (*)(int, int, const char*, int))
constexpr uintptr_t kCurlGlobalInit = 0x275148;      // curl_global_init(long flags)
constexpr int kLocks = 41;                           // what the library's CRYPTO_num_locks returns
constexpr int kLock = 1;                             // CRYPTO_LOCK in `mode`; without it the call unlocks
constexpr long kCurlGlobalAll = 3;                   // CURL_GLOBAL_ALL, as curl_easy_init passes it

// Never freed: the game's threads still use them while the process exits.
std::mutex* g_locks = nullptr;

void lock_or_unlock(int mode, int n, const char*, int) {
    if (mode & kLock) g_locks[n].lock();
    else g_locks[n].unlock();
}

}  // namespace

void https_locks_install(uintptr_t base) {
    g_locks = new std::mutex[kLocks];
    reinterpret_cast<void (*)(void (*)(int, int, const char*, int))>(base + kSetLockingCallback)(lock_or_unlock);
    int rc = reinterpret_cast<int (*)(long)>(base + kCurlGlobalInit)(kCurlGlobalAll);
    if (rc == 0) LOGI("https: OpenSSL locks installed, curl initialised");
    else LOGE("https: OpenSSL locks installed, curl_global_init failed (%d)", rc);
}

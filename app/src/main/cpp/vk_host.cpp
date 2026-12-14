// A small libretro frontend for cores that render with Vulkan.
//
// LibretroDroid only offers an OpenGL ES context. Some phones (Adreno 830 on Android 17, for example)
// show a black picture with OpenGL ES for the hardware-rendered cores, while their Vulkan driver works.
// This host loads one core, negotiates a Vulkan device with it, takes the images the core renders,
// copies them to a swapchain on the Android surface, plays the audio and feeds the inputs.
//
// One game at a time: every libretro call (retro_run, serialization, options, input polling) is made
// from the single thread that owns the host; only the surface, the audio callback and the input and
// option setters are called from other threads, and they only touch the guarded or atomic members.
#include <aaudio/AAudio.h>
#include <android/log.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>
#include <dlfcn.h>
#include <jni.h>
#include <time.h>

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cmath>
#include <cstdarg>
#include <cstdio>
#include <cstring>
#include <map>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

#include <libretro.h>
#include <libretro_vulkan.h>

#include "audio_ring.h"

#define TAG "RetroHubVk"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

namespace {

// Result codes shared with NativeVulkan.kt.
constexpr int kOk = 0;
constexpr int kErrLoadLibrary = 1;
constexpr int kErrLoadGame = 2;
constexpr int kErrVulkan = 3;
constexpr int kRunIdle = 1;
constexpr int kRunShutdown = 2;
constexpr int kRunFailed = 3;

// Frames in flight; also the number of images the core cycles through (get_sync_index_mask).
constexpr uint32_t kSyncCount = 3;

struct Variable {
    std::string key;
    std::string label;
    std::string value;
    std::vector<std::string> values;
};

struct Frame {
    VkCommandPool pool = VK_NULL_HANDLE;
    VkCommandBuffer cmd = VK_NULL_HANDLE;
    VkFence fence = VK_NULL_HANDLE;
    VkSemaphore acquire = VK_NULL_HANDLE;
};

struct Host;
Host* g = nullptr;

struct Host {
    // Core.
    void* lib = nullptr;
    void (*c_init)() = nullptr;
    void (*c_deinit)() = nullptr;
    void (*c_run)() = nullptr;
    void (*c_reset)() = nullptr;
    void (*c_get_system_info)(retro_system_info*) = nullptr;
    void (*c_get_av_info)(retro_system_av_info*) = nullptr;
    bool (*c_load_game)(const retro_game_info*) = nullptr;
    void (*c_unload_game)() = nullptr;
    size_t (*c_serialize_size)() = nullptr;
    bool (*c_serialize)(void*, size_t) = nullptr;
    bool (*c_unserialize)(const void*, size_t) = nullptr;
    void* (*c_memory_data)(unsigned) = nullptr;
    size_t (*c_memory_size)(unsigned) = nullptr;
    void (*c_set_port_device)(unsigned, unsigned) = nullptr;
    void (*c_cheat_reset)() = nullptr;
    void (*c_cheat_set)(unsigned, bool, const char*) = nullptr;
    std::string corePath, gamePath, systemDir, saveDir;
    retro_system_info sysInfo{};
    retro_system_av_info av{};
    std::vector<char> gameData;
    unsigned language = RETRO_LANGUAGE_ENGLISH;
    bool initialized = false;
    bool gameLoaded = false;
    bool shutdownRequested = false;

    // Options. Read by the core through retro_environment, changed by the app.
    std::mutex optionMutex;
    std::vector<Variable> variables;
    std::map<std::string, std::string> overrides;
    std::atomic<bool> variablesDirty{false};

    // Input.
    std::atomic<uint32_t> pad[4];
    std::atomic<int> analog[4][2][2];
    // Touch: pointer position over the picture (-32767..32767) and whether a finger is down.
    std::atomic<int> pointerX{0}, pointerY{0}, pointerDown{0};
    std::atomic<float> rumbleWeak{0}, rumbleStrong{0};

    // Hardware rendering.
    retro_hw_render_callback hw{};
    bool hwSet = false;
    retro_hw_render_context_negotiation_interface_vulkan negotiation{};
    bool negotiationSet = false;
    retro_hw_render_interface_vulkan iface{};
    unsigned rotation = 0;

    // Vulkan.
    VkInstance instance = VK_NULL_HANDLE;
    VkPhysicalDevice gpu = VK_NULL_HANDLE;
    VkDevice device = VK_NULL_HANDLE;
    VkQueue queue = VK_NULL_HANDLE;
    uint32_t queueFamily = 0;
    bool ownsDevice = false;
    std::mutex queueMutex;
    Frame frames[kSyncCount];
    std::vector<VkSemaphore> renderDone;
    uint32_t syncIndex = 0;
    VkApplicationInfo appInfo{};

    // Presentation. presentMutex guards the window, the surface and the swapchain.
    std::recursive_mutex presentMutex;
    ANativeWindow* window = nullptr;
    VkSurfaceKHR surface = VK_NULL_HANDLE;
    VkSwapchainKHR swapchain = VK_NULL_HANDLE;
    std::vector<VkImage> swapImages;
    VkFormat swapFormat = VK_FORMAT_UNDEFINED;
    VkExtent2D swapExtent{};
    VkSurfaceCapabilitiesKHR cachedCaps{};
    std::vector<VkSurfaceFormatKHR> cachedFormats;
    std::vector<VkPresentModeKHR> cachedModes;
    bool capsCached = false;

    // The picture of the current frame, as announced by the core.
    VkImage frameImage = VK_NULL_HANDLE;
    VkImageLayout frameLayout = VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
    VkFormat frameFormat = VK_FORMAT_UNDEFINED;
    bool frameReady = false;
    unsigned frameWidth = 0, frameHeight = 0;
    std::atomic<int64_t> framesPresented{0};
    std::atomic<uint64_t> swapchainBuilds{0}, suboptimal{0};
    std::mutex viewMutex;
    float viewLeft = 0, viewTop = 0, viewWidth = 1, viewHeight = 1;
    float aspectOverride = 0;

    // Audio.
    AAudioStream* stream = nullptr;
    AudioRing audio;
    int coreRate = 48000;
    int deviceRate = 48000;
    std::atomic<bool> audioEnabled{true};
    bool lowLatency = true;
    std::atomic<bool> fastForward{false};

    // Frame pacing figures for the reports: how long the core takes per frame and how regularly frames
    // come, over the last kSamples frames. Written by the emulation thread, read by `stats`.
    static constexpr uint32_t kSamples = 512;
    std::atomic<uint32_t> runUs[kSamples]{};
    std::atomic<uint32_t> intervalUs[kSamples]{};
    std::atomic<uint32_t> recorded{0};
    std::atomic<uint64_t> timedFrames{0}, slowFrames{0}, hitches{0};
    std::atomic<uint32_t> worstRunUs{0}, worstIntervalUs{0};
    std::chrono::steady_clock::time_point lastEntry;
    bool hasLastEntry = false;

    // The GPU the core renders on.
    char gpuName[256] = "unknown";
    uint32_t gpuApi = 0, gpuDriver = 0, gpuVendor = 0;

    // Pacing.
    std::chrono::steady_clock::time_point deadline;
};

// ---------------------------------------------------------------------------------------------
// Options
// ---------------------------------------------------------------------------------------------

void addVariable(Host& h, const char* key, const char* label, const std::vector<std::string>& values, const char* fallback) {
    if (!key) return;
    Variable v;
    v.key = key;
    v.label = label ? label : key;
    v.values = values;
    v.value = fallback ? fallback : (values.empty() ? "" : values.front());
#ifndef NDEBUG
    // Debug builds list every option with its valid values, to tune the profiles with real names and values.
    {
        std::string joined;
        for (const auto& value : values) joined += (joined.empty() ? "" : ",") + value;
        LOGI("option %s default=%s values=%s", key, v.value.c_str(), joined.c_str());
    }
#endif
    auto override = h.overrides.find(v.key);
    if (override != h.overrides.end()) v.value = override->second;
    for (auto& existing : h.variables) {
        if (existing.key == v.key) {
            std::string kept = existing.value;
            existing = v;
            if (h.overrides.find(v.key) == h.overrides.end()) existing.value = kept;
            return;
        }
    }
    h.variables.push_back(std::move(v));
}

void parseLegacyVariables(Host& h, const retro_variable* vars) {
    for (; vars && vars->key; ++vars) {
        std::string description = vars->value ? vars->value : "";
        auto semicolon = description.find(';');
        std::string label = semicolon == std::string::npos ? description : description.substr(0, semicolon);
        std::vector<std::string> values;
        if (semicolon != std::string::npos) {
            std::string rest = description.substr(semicolon + 1);
            size_t begin = rest.find_first_not_of(' ');
            rest = begin == std::string::npos ? "" : rest.substr(begin);
            size_t start = 0;
            while (start <= rest.size()) {
                size_t bar = rest.find('|', start);
                std::string part = rest.substr(start, bar == std::string::npos ? std::string::npos : bar - start);
                if (!part.empty()) values.push_back(part);
                if (bar == std::string::npos) break;
                start = bar + 1;
            }
        }
        addVariable(h, vars->key, label.c_str(), values, nullptr);
    }
}

void parseDefinitions(Host& h, const retro_core_option_definition* defs) {
    for (; defs && defs->key; ++defs) {
        std::vector<std::string> values;
        for (const auto& v : defs->values) {
            if (!v.value) break;
            values.push_back(v.value);
        }
        addVariable(h, defs->key, defs->desc, values, defs->default_value);
    }
}

void parseDefinitionsV2(Host& h, const retro_core_option_v2_definition* defs) {
    for (; defs && defs->key; ++defs) {
        std::vector<std::string> values;
        for (const auto& v : defs->values) {
            if (!v.value) break;
            values.push_back(v.value);
        }
        addVariable(h, defs->key, defs->desc, values, defs->default_value);
    }
}

const std::string* findValue(Host& h, const char* key) {
    for (auto& v : h.variables) {
        if (v.key == key) return &v.value;
    }
    auto it = h.overrides.find(key);
    return it == h.overrides.end() ? nullptr : &it->second;
}

// ---------------------------------------------------------------------------------------------
// Libretro callbacks
// ---------------------------------------------------------------------------------------------

void logCallback(enum retro_log_level level, const char* fmt, ...) {
    int priority = level == RETRO_LOG_ERROR ? ANDROID_LOG_ERROR : level == RETRO_LOG_WARN ? ANDROID_LOG_WARN
                 : level == RETRO_LOG_INFO ? ANDROID_LOG_INFO : ANDROID_LOG_DEBUG;
    va_list args;
    va_start(args, fmt);
    __android_log_vprint(priority, "RetroCore", fmt, args);
    va_end(args);
}

retro_time_t perfTimeUsec() {
    timespec now{};
    clock_gettime(CLOCK_MONOTONIC, &now);
    return static_cast<retro_time_t>(now.tv_sec) * 1000000 + now.tv_nsec / 1000;
}

retro_perf_tick_t perfCounter() {
    timespec now{};
    clock_gettime(CLOCK_MONOTONIC, &now);
    return static_cast<retro_perf_tick_t>(now.tv_sec) * 1000000000ULL + static_cast<uint64_t>(now.tv_nsec);
}

uint64_t perfCpuFeatures() { return 0; }
void perfRegister(struct retro_perf_counter*) {}
void perfStart(struct retro_perf_counter*) {}
void perfStop(struct retro_perf_counter*) {}
void perfLog() {}

bool setRumble(unsigned port, enum retro_rumble_effect effect, uint16_t strength) {
    if (!g || port != 0) return false;
    float level = static_cast<float>(strength) / 65535.0f;
    (effect == RETRO_RUMBLE_STRONG ? g->rumbleStrong : g->rumbleWeak).store(level);
    return true;
}

bool environment(unsigned cmd, void* data) {
    Host* h = g;
    if (!h) return false;
    switch (cmd) {
        case RETRO_ENVIRONMENT_SET_ROTATION:
            h->rotation = *static_cast<const unsigned*>(data);
            return true;
        case RETRO_ENVIRONMENT_GET_OVERSCAN:
            *static_cast<bool*>(data) = false;
            return true;
        case RETRO_ENVIRONMENT_GET_CAN_DUPE:
            *static_cast<bool*>(data) = true;
            return true;
        case RETRO_ENVIRONMENT_SET_MESSAGE:
            if (data) LOGI("core message: %s", static_cast<const retro_message*>(data)->msg);
            return true;
        case RETRO_ENVIRONMENT_SHUTDOWN:
            h->shutdownRequested = true;
            return true;
        case RETRO_ENVIRONMENT_SET_PERFORMANCE_LEVEL:
            return true;
        case RETRO_ENVIRONMENT_GET_SYSTEM_DIRECTORY:
        case RETRO_ENVIRONMENT_GET_CORE_ASSETS_DIRECTORY:
            *static_cast<const char**>(data) = h->systemDir.c_str();
            return true;
        case RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY:
            *static_cast<const char**>(data) = h->saveDir.c_str();
            return true;
        case RETRO_ENVIRONMENT_GET_LIBRETRO_PATH:
            *static_cast<const char**>(data) = h->corePath.c_str();
            return true;
        case RETRO_ENVIRONMENT_SET_PIXEL_FORMAT:
        case RETRO_ENVIRONMENT_SET_INPUT_DESCRIPTORS:
        case RETRO_ENVIRONMENT_SET_SUPPORT_NO_GAME:
        case RETRO_ENVIRONMENT_SET_CONTROLLER_INFO:
        case RETRO_ENVIRONMENT_SET_MEMORY_MAPS:
        case RETRO_ENVIRONMENT_SET_SERIALIZATION_QUIRKS:
        case RETRO_ENVIRONMENT_SET_SUPPORT_ACHIEVEMENTS:
        case RETRO_ENVIRONMENT_SET_MINIMUM_AUDIO_LATENCY:
        case RETRO_ENVIRONMENT_SET_FASTFORWARDING_OVERRIDE:
        case RETRO_ENVIRONMENT_SET_CONTENT_INFO_OVERRIDE:
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_DISPLAY:
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_UPDATE_DISPLAY_CALLBACK:
        case RETRO_ENVIRONMENT_SET_MESSAGE_EXT:
        case RETRO_ENVIRONMENT_SET_HW_SHARED_CONTEXT:
            return true;
        case RETRO_ENVIRONMENT_SET_HW_RENDER: {
            auto* callback = static_cast<retro_hw_render_callback*>(data);
            if (callback->context_type != RETRO_HW_CONTEXT_VULKAN) return false;
            h->hw = *callback;
            h->hwSet = true;
            return true;
        }
        case RETRO_ENVIRONMENT_GET_PREFERRED_HW_RENDER:
            *static_cast<unsigned*>(data) = RETRO_HW_CONTEXT_VULKAN;
            return true;
        case RETRO_ENVIRONMENT_SET_HW_RENDER_CONTEXT_NEGOTIATION_INTERFACE: {
            auto* base = static_cast<const retro_hw_render_context_negotiation_interface*>(data);
            if (!base || base->interface_type != RETRO_HW_RENDER_CONTEXT_NEGOTIATION_INTERFACE_VULKAN) return false;
            std::memset(&h->negotiation, 0, sizeof(h->negotiation));
            // Older cores pass a smaller structure; copy only what their version declares.
            size_t size = base->interface_version >= 2 ? sizeof(h->negotiation) : offsetof(retro_hw_render_context_negotiation_interface_vulkan, create_instance);
            std::memcpy(&h->negotiation, data, size);
            h->negotiationSet = true;
            return true;
        }
        case RETRO_ENVIRONMENT_GET_HW_RENDER_CONTEXT_NEGOTIATION_INTERFACE_SUPPORT: {
            auto* support = static_cast<retro_hw_render_context_negotiation_interface*>(data);
            if (support->interface_type != RETRO_HW_RENDER_CONTEXT_NEGOTIATION_INTERFACE_VULKAN) return false;
            support->interface_version = RETRO_HW_RENDER_CONTEXT_NEGOTIATION_INTERFACE_VULKAN_VERSION;
            return true;
        }
        case RETRO_ENVIRONMENT_GET_HW_RENDER_INTERFACE:
            if (h->device == VK_NULL_HANDLE) return false;
            *static_cast<const retro_hw_render_interface**>(data) = reinterpret_cast<const retro_hw_render_interface*>(&h->iface);
            return true;
        case RETRO_ENVIRONMENT_GET_VARIABLE: {
            auto* variable = static_cast<retro_variable*>(data);
            std::lock_guard<std::mutex> lock(h->optionMutex);
            const std::string* value = variable->key ? findValue(*h, variable->key) : nullptr;
            variable->value = value ? value->c_str() : nullptr;
            return value != nullptr;
        }
        case RETRO_ENVIRONMENT_SET_VARIABLE: {
            auto* variable = static_cast<const retro_variable*>(data);
            if (!variable || !variable->key) return false;
            std::lock_guard<std::mutex> lock(h->optionMutex);
            for (auto& v : h->variables) {
                if (v.key == variable->key) {
                    v.value = variable->value ? variable->value : "";
                    return true;
                }
            }
            return false;
        }
        case RETRO_ENVIRONMENT_SET_VARIABLES: {
            std::lock_guard<std::mutex> lock(h->optionMutex);
            parseLegacyVariables(*h, static_cast<const retro_variable*>(data));
            return true;
        }
        case RETRO_ENVIRONMENT_GET_VARIABLE_UPDATE:
            *static_cast<bool*>(data) = h->variablesDirty.exchange(false);
            return true;
        case RETRO_ENVIRONMENT_GET_CORE_OPTIONS_VERSION:
            *static_cast<unsigned*>(data) = 2;
            return true;
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS: {
            std::lock_guard<std::mutex> lock(h->optionMutex);
            parseDefinitions(*h, static_cast<const retro_core_option_definition*>(data));
            return true;
        }
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_INTL: {
            std::lock_guard<std::mutex> lock(h->optionMutex);
            parseDefinitions(*h, static_cast<const retro_core_options_intl*>(data)->us);
            return true;
        }
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_V2: {
            std::lock_guard<std::mutex> lock(h->optionMutex);
            parseDefinitionsV2(*h, static_cast<const retro_core_options_v2*>(data)->definitions);
            return true;
        }
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_V2_INTL: {
            std::lock_guard<std::mutex> lock(h->optionMutex);
            auto* us = static_cast<const retro_core_options_v2_intl*>(data)->us;
            if (us) parseDefinitionsV2(*h, us->definitions);
            return true;
        }
        case RETRO_ENVIRONMENT_GET_RUMBLE_INTERFACE: {
            static retro_rumble_interface rumble{setRumble};
            *static_cast<retro_rumble_interface*>(data) = rumble;
            return true;
        }
        case RETRO_ENVIRONMENT_GET_INPUT_DEVICE_CAPABILITIES:
            *static_cast<uint64_t*>(data) = (1ULL << RETRO_DEVICE_JOYPAD) | (1ULL << RETRO_DEVICE_ANALOG) | (1ULL << RETRO_DEVICE_POINTER);
            return true;
        case RETRO_ENVIRONMENT_GET_LOG_INTERFACE:
            static_cast<retro_log_callback*>(data)->log = logCallback;
            return true;
        case RETRO_ENVIRONMENT_GET_PERF_INTERFACE: {
            auto* perf = static_cast<retro_perf_callback*>(data);
            perf->get_time_usec = perfTimeUsec;
            perf->get_cpu_features = perfCpuFeatures;
            perf->get_perf_counter = perfCounter;
            perf->perf_register = perfRegister;
            perf->perf_start = perfStart;
            perf->perf_stop = perfStop;
            perf->perf_log = perfLog;
            return true;
        }
        case RETRO_ENVIRONMENT_SET_SYSTEM_AV_INFO:
            h->av = *static_cast<const retro_system_av_info*>(data);
            return true;
        case RETRO_ENVIRONMENT_SET_GEOMETRY:
            h->av.geometry = *static_cast<const retro_game_geometry*>(data);
            return true;
        case RETRO_ENVIRONMENT_GET_USERNAME:
            *static_cast<const char**>(data) = "RetroHub";
            return true;
        case RETRO_ENVIRONMENT_GET_LANGUAGE:
            *static_cast<unsigned*>(data) = h->language;
            return true;
        case RETRO_ENVIRONMENT_GET_AUDIO_VIDEO_ENABLE:
            *static_cast<int*>(data) = 3;
            return true;
        case RETRO_ENVIRONMENT_GET_FASTFORWARDING:
            *static_cast<bool*>(data) = h->fastForward.load();
            return true;
        case RETRO_ENVIRONMENT_GET_TARGET_REFRESH_RATE:
            *static_cast<float*>(data) = 60.0f;
            return true;
        case RETRO_ENVIRONMENT_GET_INPUT_BITMASKS:
            return true;
        case RETRO_ENVIRONMENT_GET_INPUT_MAX_USERS:
            *static_cast<unsigned*>(data) = 4;
            return true;
        case RETRO_ENVIRONMENT_GET_JIT_CAPABLE:
            *static_cast<bool*>(data) = true;
            return true;
        default:
            return false;
    }
}

void videoRefresh(const void* data, unsigned width, unsigned height, size_t) {
    Host* h = g;
    if (!h) return;
    // Cores draw into the image they passed to set_image and say so with RETRO_HW_FRAME_BUFFER_VALID; some
    // (the PS2 core) pass NULL instead. A core that never set an image has nothing to show.
    if (data != RETRO_HW_FRAME_BUFFER_VALID && (data != nullptr || h->frameImage == VK_NULL_HANDLE)) return;
    h->frameReady = true;
    h->frameWidth = width;
    h->frameHeight = height;
}

size_t audioBatch(const int16_t* samples, size_t frames) {
    Host* h = g;
    if (!h || !h->stream || !h->audioEnabled.load() || h->fastForward.load()) return frames;
    h->audio.write(samples, frames);
    return frames;
}

void audioSample(int16_t left, int16_t right) {
    int16_t pair[2] = {left, right};
    audioBatch(pair, 1);
}

void inputPoll() {}

int16_t inputState(unsigned port, unsigned device, unsigned index, unsigned id) {
    Host* h = g;
    if (!h || port > 3) return 0;
    const unsigned type = device & RETRO_DEVICE_MASK;
    const uint32_t buttons = h->pad[port].load(std::memory_order_relaxed);
    if (type == RETRO_DEVICE_JOYPAD) {
        if (id == RETRO_DEVICE_ID_JOYPAD_MASK) return static_cast<int16_t>(buttons & 0xffff);
        return id < 16 ? static_cast<int16_t>((buttons >> id) & 1) : 0;
    }
    if (type == RETRO_DEVICE_POINTER) {
        if (port != 0 || index != 0) return 0;
        switch (id) {
            case RETRO_DEVICE_ID_POINTER_X: return static_cast<int16_t>(h->pointerX.load(std::memory_order_relaxed));
            case RETRO_DEVICE_ID_POINTER_Y: return static_cast<int16_t>(h->pointerY.load(std::memory_order_relaxed));
            case RETRO_DEVICE_ID_POINTER_PRESSED: return static_cast<int16_t>(h->pointerDown.load(std::memory_order_relaxed));
            default: return 0;
        }
    }
    if (type == RETRO_DEVICE_ANALOG) {
        if (index == RETRO_DEVICE_INDEX_ANALOG_BUTTON) return id < 16 && ((buttons >> id) & 1) ? 0x7fff : 0;
        if (index > 1 || id > 1) return 0;
        return static_cast<int16_t>(h->analog[port][index][id].load(std::memory_order_relaxed));
    }
    return 0;
}

// ---------------------------------------------------------------------------------------------
// Audio output (AAudio)
// ---------------------------------------------------------------------------------------------

aaudio_data_callback_result_t audioCallback(AAudioStream*, void*, void* audioData, int32_t numFrames) {
    Host* h = g;
    auto* out = static_cast<int16_t*>(audioData);
    if (!h) {
        std::memset(out, 0, static_cast<size_t>(numFrames) * 4);
        return AAUDIO_CALLBACK_RESULT_CONTINUE;
    }
    h->audio.render(out, numFrames);
    return AAUDIO_CALLBACK_RESULT_CONTINUE;
}

void startAudio(Host& h) {
    h.coreRate = static_cast<int>(h.av.timing.sample_rate > 0 ? h.av.timing.sample_rate : 48000);
    AAudioStreamBuilder* builder = nullptr;
    if (AAudio_createStreamBuilder(&builder) != AAUDIO_OK) return;
    AAudioStreamBuilder_setDirection(builder, AAUDIO_DIRECTION_OUTPUT);
    AAudioStreamBuilder_setFormat(builder, AAUDIO_FORMAT_PCM_I16);
    AAudioStreamBuilder_setChannelCount(builder, 2);
    AAudioStreamBuilder_setSampleRate(builder, h.coreRate);
    AAudioStreamBuilder_setPerformanceMode(builder, h.lowLatency ? AAUDIO_PERFORMANCE_MODE_LOW_LATENCY : AAUDIO_PERFORMANCE_MODE_NONE);
    // Usage is API 28: look it up so that Android 8 and 8.1 keep working.
    using SetUsage = void (*)(AAudioStreamBuilder*, aaudio_usage_t);
    if (auto setUsage = reinterpret_cast<SetUsage>(dlsym(RTLD_DEFAULT, "AAudioStreamBuilder_setUsage"))) setUsage(builder, AAUDIO_USAGE_GAME);
    AAudioStreamBuilder_setDataCallback(builder, audioCallback, nullptr);
    aaudio_result_t result = AAudioStreamBuilder_openStream(builder, &h.stream);
    AAudioStreamBuilder_delete(builder);
    if (result != AAUDIO_OK) {
        LOGW("audio stream: %s", AAudio_convertResultToText(result));
        h.stream = nullptr;
        return;
    }
    h.deviceRate = AAudioStream_getSampleRate(h.stream);
    // Two seconds of room; after a hole the output waits for 25 ms of sound before it resumes.
    h.audio.reset(h.coreRate, h.deviceRate, static_cast<size_t>(h.coreRate) * 2, static_cast<size_t>(h.coreRate) / 40);
    AAudioStream_requestStart(h.stream);
    LOGI("audio: core %d Hz, device %d Hz, %s, burst %d frames, buffer %d of %d frames", h.coreRate, h.deviceRate,
         AAudioStream_getPerformanceMode(h.stream) == AAUDIO_PERFORMANCE_MODE_LOW_LATENCY ? "low latency" : "standard latency",
         AAudioStream_getFramesPerBurst(h.stream), AAudioStream_getBufferSizeInFrames(h.stream), AAudioStream_getBufferCapacityInFrames(h.stream));
}

void stopAudio(Host& h) {
    if (!h.stream) return;
    AAudioStream_requestStop(h.stream);
    AAudioStream_close(h.stream);
    h.stream = nullptr;
}

// ---------------------------------------------------------------------------------------------
// Frame pacing figures
// ---------------------------------------------------------------------------------------------

// Records one frame for `stats`. `entered` and `produced` bracket the core's run and the presentation.
void recordFrame(Host& h, std::chrono::steady_clock::time_point entered, std::chrono::steady_clock::time_point produced,
                 std::chrono::duration<double> frameTime) {
    using std::chrono::duration_cast;
    using std::chrono::microseconds;
    const auto run = static_cast<uint32_t>(duration_cast<microseconds>(produced - entered).count());
    uint32_t interval = 0;
    if (h.hasLastEntry) {
        const auto gap = duration_cast<microseconds>(entered - h.lastEntry).count();
        // A gap over a second is a pause, not a hitch.
        if (gap < 1000000) {
            interval = static_cast<uint32_t>(gap);
            if (gap > 100000) h.hitches.fetch_add(1, std::memory_order_relaxed);
        }
    }
    h.lastEntry = entered;
    h.hasLastEntry = true;
    const uint32_t slot = h.recorded.load(std::memory_order_relaxed) % Host::kSamples;
    h.runUs[slot].store(run, std::memory_order_relaxed);
    h.intervalUs[slot].store(interval, std::memory_order_relaxed);
    h.recorded.fetch_add(1, std::memory_order_release);
    h.timedFrames.fetch_add(1, std::memory_order_relaxed);
    if (run > duration_cast<microseconds>(frameTime).count()) h.slowFrames.fetch_add(1, std::memory_order_relaxed);
    if (run > h.worstRunUs.load(std::memory_order_relaxed)) h.worstRunUs.store(run, std::memory_order_relaxed);
    if (interval > h.worstIntervalUs.load(std::memory_order_relaxed)) h.worstIntervalUs.store(interval, std::memory_order_relaxed);
}

// The value below which a fraction `q` of the samples fall, in milliseconds (0 if there are none).
double percentileMs(std::vector<uint32_t>& values, double q) {
    if (values.empty()) return 0;
    const size_t index = std::min(values.size() - 1, static_cast<size_t>(q * static_cast<double>(values.size() - 1) + 0.5));
    std::nth_element(values.begin(), values.begin() + static_cast<std::ptrdiff_t>(index), values.end());
    return values[index] / 1000.0;
}

std::vector<uint32_t> window(const std::atomic<uint32_t>* ring, uint32_t recorded, bool skipZero) {
    std::vector<uint32_t> values;
    const uint32_t count = std::min(recorded, Host::kSamples);
    values.reserve(count);
    for (uint32_t i = 0; i < count; ++i) {
        const uint32_t value = ring[i].load(std::memory_order_relaxed);
        if (!skipZero || value > 0) values.push_back(value);
    }
    return values;
}

// ---------------------------------------------------------------------------------------------
// Vulkan
// ---------------------------------------------------------------------------------------------

#define VK_TRY(call, what)                                                       \
    do {                                                                         \
        VkResult vk_result_ = (call);                                            \
        if (vk_result_ != VK_SUCCESS) {                                          \
            LOGE("%s failed: %d", what, static_cast<int>(vk_result_));           \
            return false;                                                        \
        }                                                                        \
    } while (0)

bool isWanted(VkFormat format) {
    return format == VK_FORMAT_B8G8R8A8_UNORM || format == VK_FORMAT_R8G8B8A8_UNORM;
}

// What the core asks about the surface goes to the current one: the core created its idea of the
// surface once, while the Android surface comes and goes with the activity.
VKAPI_ATTR VkResult VKAPI_CALL surfaceCapabilities(VkPhysicalDevice device, VkSurfaceKHR, VkSurfaceCapabilitiesKHR* out) {
    Host* h = g;
    if (!h) return VK_ERROR_SURFACE_LOST_KHR;
    std::lock_guard<std::recursive_mutex> lock(h->presentMutex);
    if (h->surface != VK_NULL_HANDLE) {
        VkResult result = vkGetPhysicalDeviceSurfaceCapabilitiesKHR(device, h->surface, out);
        if (result == VK_SUCCESS) {
            h->cachedCaps = *out;
            h->capsCached = true;
        }
        return result;
    }
    if (!h->capsCached) return VK_ERROR_SURFACE_LOST_KHR;
    *out = h->cachedCaps;
    return VK_SUCCESS;
}

VKAPI_ATTR VkResult VKAPI_CALL surfaceFormats(VkPhysicalDevice device, VkSurfaceKHR, uint32_t* count, VkSurfaceFormatKHR* out) {
    Host* h = g;
    if (!h) return VK_ERROR_SURFACE_LOST_KHR;
    std::lock_guard<std::recursive_mutex> lock(h->presentMutex);
    if (h->surface != VK_NULL_HANDLE) {
        uint32_t total = 0;
        vkGetPhysicalDeviceSurfaceFormatsKHR(device, h->surface, &total, nullptr);
        std::vector<VkSurfaceFormatKHR> all(total);
        vkGetPhysicalDeviceSurfaceFormatsKHR(device, h->surface, &total, all.data());
        h->cachedFormats.clear();
        for (auto& f : all) {
            if (isWanted(f.format)) h->cachedFormats.push_back(f);
        }
        if (h->cachedFormats.empty() && !all.empty()) h->cachedFormats.push_back(all.front());
    }
    if (h->cachedFormats.empty()) return VK_ERROR_SURFACE_LOST_KHR;
    if (!out) {
        *count = static_cast<uint32_t>(h->cachedFormats.size());
        return VK_SUCCESS;
    }
    uint32_t copied = std::min<uint32_t>(*count, static_cast<uint32_t>(h->cachedFormats.size()));
    std::copy_n(h->cachedFormats.begin(), copied, out);
    *count = copied;
    return copied < h->cachedFormats.size() ? VK_INCOMPLETE : VK_SUCCESS;
}

VKAPI_ATTR VkResult VKAPI_CALL surfacePresentModes(VkPhysicalDevice device, VkSurfaceKHR, uint32_t* count, VkPresentModeKHR* out) {
    Host* h = g;
    if (!h) return VK_ERROR_SURFACE_LOST_KHR;
    std::lock_guard<std::recursive_mutex> lock(h->presentMutex);
    if (h->surface != VK_NULL_HANDLE) {
        uint32_t total = 0;
        vkGetPhysicalDeviceSurfacePresentModesKHR(device, h->surface, &total, nullptr);
        h->cachedModes.assign(total, VK_PRESENT_MODE_FIFO_KHR);
        vkGetPhysicalDeviceSurfacePresentModesKHR(device, h->surface, &total, h->cachedModes.data());
    }
    if (h->cachedModes.empty()) h->cachedModes.push_back(VK_PRESENT_MODE_FIFO_KHR);
    if (!out) {
        *count = static_cast<uint32_t>(h->cachedModes.size());
        return VK_SUCCESS;
    }
    uint32_t copied = std::min<uint32_t>(*count, static_cast<uint32_t>(h->cachedModes.size()));
    std::copy_n(h->cachedModes.begin(), copied, out);
    *count = copied;
    return copied < h->cachedModes.size() ? VK_INCOMPLETE : VK_SUCCESS;
}

VKAPI_ATTR VkResult VKAPI_CALL surfaceSupport(VkPhysicalDevice device, uint32_t family, VkSurfaceKHR, VkBool32* supported) {
    Host* h = g;
    if (!h) return VK_ERROR_SURFACE_LOST_KHR;
    std::lock_guard<std::recursive_mutex> lock(h->presentMutex);
    if (h->surface == VK_NULL_HANDLE) {
        *supported = VK_TRUE;
        return VK_SUCCESS;
    }
    return vkGetPhysicalDeviceSurfaceSupportKHR(device, family, h->surface, supported);
}

VKAPI_ATTR PFN_vkVoidFunction VKAPI_CALL hostGetInstanceProcAddr(VkInstance instance, const char* name) {
    if (name) {
        if (!std::strcmp(name, "vkGetPhysicalDeviceSurfaceCapabilitiesKHR")) return reinterpret_cast<PFN_vkVoidFunction>(surfaceCapabilities);
        if (!std::strcmp(name, "vkGetPhysicalDeviceSurfaceFormatsKHR")) return reinterpret_cast<PFN_vkVoidFunction>(surfaceFormats);
        if (!std::strcmp(name, "vkGetPhysicalDeviceSurfacePresentModesKHR")) return reinterpret_cast<PFN_vkVoidFunction>(surfacePresentModes);
        if (!std::strcmp(name, "vkGetPhysicalDeviceSurfaceSupportKHR")) return reinterpret_cast<PFN_vkVoidFunction>(surfaceSupport);
    }
    return vkGetInstanceProcAddr(instance, name);
}

bool hasExtension(const std::vector<VkExtensionProperties>& available, const char* name) {
    for (const auto& e : available) {
        if (!std::strcmp(e.extensionName, name)) return true;
    }
    return false;
}

// The core calls this instead of vkCreateDevice so the frontend can add what it needs.
VkDevice createDeviceForCore(VkPhysicalDevice gpu, void*, const VkDeviceCreateInfo* info) {
    Host* h = g;
    if (!h) return VK_NULL_HANDLE;
    uint32_t count = 0;
    vkEnumerateDeviceExtensionProperties(gpu, nullptr, &count, nullptr);
    std::vector<VkExtensionProperties> available(count);
    vkEnumerateDeviceExtensionProperties(gpu, nullptr, &count, available.data());
    std::vector<const char*> extensions(info->ppEnabledExtensionNames, info->ppEnabledExtensionNames + info->enabledExtensionCount);
    bool hasSwapchain = false;
    for (const char* name : extensions) hasSwapchain = hasSwapchain || !std::strcmp(name, VK_KHR_SWAPCHAIN_EXTENSION_NAME);
    if (!hasSwapchain) extensions.push_back(VK_KHR_SWAPCHAIN_EXTENSION_NAME);
    VkDeviceCreateInfo copy = *info;
    copy.enabledExtensionCount = static_cast<uint32_t>(extensions.size());
    copy.ppEnabledExtensionNames = extensions.data();
    VkDevice device = VK_NULL_HANDLE;
    VkResult result = vkCreateDevice(gpu, &copy, nullptr, &device);
    if (result != VK_SUCCESS) {
        LOGE("vkCreateDevice (core) failed: %d", static_cast<int>(result));
        return VK_NULL_HANDLE;
    }
    h->ownsDevice = true;
    return device;
}

bool pickQueue(Host& h, VkSurfaceKHR surface, uint32_t* family) {
    uint32_t count = 0;
    vkGetPhysicalDeviceQueueFamilyProperties(h.gpu, &count, nullptr);
    std::vector<VkQueueFamilyProperties> families(count);
    vkGetPhysicalDeviceQueueFamilyProperties(h.gpu, &count, families.data());
    for (uint32_t i = 0; i < count; ++i) {
        VkBool32 present = VK_FALSE;
        vkGetPhysicalDeviceSurfaceSupportKHR(h.gpu, i, surface, &present);
        if ((families[i].queueFlags & VK_QUEUE_GRAPHICS_BIT) && (families[i].queueFlags & VK_QUEUE_COMPUTE_BIT) && present) {
            *family = i;
            return true;
        }
    }
    return false;
}

bool createInstance(Host& h) {
    uint32_t count = 0;
    vkEnumerateInstanceExtensionProperties(nullptr, &count, nullptr);
    std::vector<VkExtensionProperties> available(count);
    vkEnumerateInstanceExtensionProperties(nullptr, &count, available.data());
    std::vector<const char*> extensions = {VK_KHR_SURFACE_EXTENSION_NAME, VK_KHR_ANDROID_SURFACE_EXTENSION_NAME};
    if (hasExtension(available, VK_KHR_GET_PHYSICAL_DEVICE_PROPERTIES_2_EXTENSION_NAME)) {
        extensions.push_back(VK_KHR_GET_PHYSICAL_DEVICE_PROPERTIES_2_EXTENSION_NAME);
    }

    h.appInfo = {VK_STRUCTURE_TYPE_APPLICATION_INFO};
    h.appInfo.pApplicationName = "RetroHub";
    h.appInfo.apiVersion = VK_API_VERSION_1_1;
    if (h.negotiationSet && h.negotiation.get_application_info) {
        const VkApplicationInfo* requested = h.negotiation.get_application_info();
        if (requested) h.appInfo = *requested;
    }
    LOGI("core asks for Vulkan %u.%u", VK_VERSION_MAJOR(h.appInfo.apiVersion), VK_VERSION_MINOR(h.appInfo.apiVersion));
    // A core that asks for 1.0 (PPSSPP does) still calls the 1.1 functions of a device that reports more: with a 1.0
    // instance some loaders return null for them, and the core crashes on a null call. 1.1 is the minimum anyway.
    if (h.appInfo.apiVersion < VK_API_VERSION_1_1) h.appInfo.apiVersion = VK_API_VERSION_1_1;
    // Never ask for more than the loader offers.
    uint32_t loaderVersion = VK_API_VERSION_1_0;
    auto enumerate = reinterpret_cast<PFN_vkEnumerateInstanceVersion>(vkGetInstanceProcAddr(VK_NULL_HANDLE, "vkEnumerateInstanceVersion"));
    if (enumerate) enumerate(&loaderVersion);
    if (h.appInfo.apiVersion > loaderVersion) h.appInfo.apiVersion = loaderVersion;

    VkInstanceCreateInfo info{VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO};
    info.pApplicationInfo = &h.appInfo;
    info.enabledExtensionCount = static_cast<uint32_t>(extensions.size());
    info.ppEnabledExtensionNames = extensions.data();
    VK_TRY(vkCreateInstance(&info, nullptr, &h.instance), "vkCreateInstance");
    return true;
}

bool createDevice(Host& h) {
    uint32_t gpuCount = 0;
    vkEnumeratePhysicalDevices(h.instance, &gpuCount, nullptr);
    if (gpuCount == 0) {
        LOGE("no Vulkan device");
        return false;
    }
    std::vector<VkPhysicalDevice> gpus(gpuCount);
    vkEnumeratePhysicalDevices(h.instance, &gpuCount, gpus.data());
    h.gpu = gpus.front();
    VkPhysicalDeviceProperties properties;
    vkGetPhysicalDeviceProperties(h.gpu, &properties);
    std::snprintf(h.gpuName, sizeof(h.gpuName), "%s", properties.deviceName);
    h.gpuApi = properties.apiVersion;
    h.gpuDriver = properties.driverVersion;
    h.gpuVendor = properties.vendorID;
    LOGI("Vulkan device: %s (API %u.%u.%u, driver %u)", properties.deviceName, VK_VERSION_MAJOR(properties.apiVersion),
         VK_VERSION_MINOR(properties.apiVersion), VK_VERSION_PATCH(properties.apiVersion), properties.driverVersion);

    retro_vulkan_context context{};
    bool created = false;
    const auto& n = h.negotiation;
    if (h.negotiationSet && n.interface_version >= 2 && n.create_device2) {
        created = n.create_device2(&context, h.instance, h.gpu, h.surface, hostGetInstanceProcAddr, createDeviceForCore, nullptr);
    } else if (h.negotiationSet && n.create_device) {
        static const char* required[] = {VK_KHR_SWAPCHAIN_EXTENSION_NAME};
        created = n.create_device(&context, h.instance, h.gpu, h.surface, hostGetInstanceProcAddr, required, 1, nullptr, 0, nullptr);
        h.ownsDevice = created;
    }
    if (created && context.device != VK_NULL_HANDLE) {
        h.gpu = context.gpu ? context.gpu : h.gpu;
        h.device = context.device;
        h.queue = context.queue;
        h.queueFamily = context.queue_family_index;
        return true;
    }
    if (created) LOGW("the core reported a device without creating one");

    // Default device.
    if (!pickQueue(h, h.surface, &h.queueFamily)) {
        LOGE("no queue with graphics, compute and presentation");
        return false;
    }
    float priority = 1.0f;
    VkDeviceQueueCreateInfo queueInfo{VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO};
    queueInfo.queueFamilyIndex = h.queueFamily;
    queueInfo.queueCount = 1;
    queueInfo.pQueuePriorities = &priority;
    const char* extensions[] = {VK_KHR_SWAPCHAIN_EXTENSION_NAME};
    VkDeviceCreateInfo info{VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO};
    info.queueCreateInfoCount = 1;
    info.pQueueCreateInfos = &queueInfo;
    info.enabledExtensionCount = 1;
    info.ppEnabledExtensionNames = extensions;
    VK_TRY(vkCreateDevice(h.gpu, &info, nullptr, &h.device), "vkCreateDevice");
    vkGetDeviceQueue(h.device, h.queueFamily, 0, &h.queue);
    h.ownsDevice = true;
    return true;
}

bool createFrames(Host& h) {
    for (auto& f : h.frames) {
        VkCommandPoolCreateInfo poolInfo{VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO};
        poolInfo.flags = VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT;
        poolInfo.queueFamilyIndex = h.queueFamily;
        VK_TRY(vkCreateCommandPool(h.device, &poolInfo, nullptr, &f.pool), "vkCreateCommandPool");
        VkCommandBufferAllocateInfo allocate{VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO};
        allocate.commandPool = f.pool;
        allocate.level = VK_COMMAND_BUFFER_LEVEL_PRIMARY;
        allocate.commandBufferCount = 1;
        VK_TRY(vkAllocateCommandBuffers(h.device, &allocate, &f.cmd), "vkAllocateCommandBuffers");
        VkFenceCreateInfo fenceInfo{VK_STRUCTURE_TYPE_FENCE_CREATE_INFO};
        fenceInfo.flags = VK_FENCE_CREATE_SIGNALED_BIT;
        VK_TRY(vkCreateFence(h.device, &fenceInfo, nullptr, &f.fence), "vkCreateFence");
        VkSemaphoreCreateInfo semaphoreInfo{VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO};
        VK_TRY(vkCreateSemaphore(h.device, &semaphoreInfo, nullptr, &f.acquire), "vkCreateSemaphore");
    }
    return true;
}

// retro_hw_render_interface_vulkan entry points. They run on the core's threads.
void ifSetImage(void*, const retro_vulkan_image* image, uint32_t, const VkSemaphore*, uint32_t) {
    Host* h = g;
    if (!h || !image) return;
    h->frameImage = image->create_info.image;
    h->frameLayout = image->image_layout;
    h->frameFormat = image->create_info.format;
}

uint32_t ifGetSyncIndex(void*) { return g ? g->syncIndex : 0; }

uint32_t ifGetSyncIndexMask(void*) { return (1u << kSyncCount) - 1; }

void ifSetCommandBuffers(void*, uint32_t, const VkCommandBuffer*) {}

void ifWaitSyncIndex(void*) {
    Host* h = g;
    if (!h || h->device == VK_NULL_HANDLE) return;
    vkWaitForFences(h->device, 1, &h->frames[h->syncIndex].fence, VK_TRUE, UINT64_MAX);
}

void ifLockQueue(void*) {
    if (g) g->queueMutex.lock();
}

void ifUnlockQueue(void*) {
    if (g) g->queueMutex.unlock();
}

void ifSetSignalSemaphore(void*, VkSemaphore) {}

void fillInterface(Host& h) {
    h.iface = {};
    h.iface.interface_type = RETRO_HW_RENDER_INTERFACE_VULKAN;
    h.iface.interface_version = RETRO_HW_RENDER_INTERFACE_VULKAN_VERSION;
    h.iface.handle = &h;
    h.iface.instance = h.instance;
    h.iface.gpu = h.gpu;
    h.iface.device = h.device;
    h.iface.get_device_proc_addr = vkGetDeviceProcAddr;
    h.iface.get_instance_proc_addr = hostGetInstanceProcAddr;
    h.iface.queue = h.queue;
    h.iface.queue_index = h.queueFamily;
    h.iface.set_image = ifSetImage;
    h.iface.get_sync_index = ifGetSyncIndex;
    h.iface.get_sync_index_mask = ifGetSyncIndexMask;
    h.iface.set_command_buffers = ifSetCommandBuffers;
    h.iface.wait_sync_index = ifWaitSyncIndex;
    h.iface.lock_queue = ifLockQueue;
    h.iface.unlock_queue = ifUnlockQueue;
    h.iface.set_signal_semaphore = ifSetSignalSemaphore;
}

void destroySwapchain(Host& h) {
    std::lock_guard<std::recursive_mutex> lock(h.presentMutex);
    if (h.device != VK_NULL_HANDLE) {
        {
            std::lock_guard<std::mutex> queueLock(h.queueMutex);
            vkQueueWaitIdle(h.queue);
        }
        for (auto semaphore : h.renderDone) vkDestroySemaphore(h.device, semaphore, nullptr);
        h.renderDone.clear();
        if (h.swapchain != VK_NULL_HANDLE) vkDestroySwapchainKHR(h.device, h.swapchain, nullptr);
    }
    h.swapchain = VK_NULL_HANDLE;
    h.swapImages.clear();
}

void destroySurface(Host& h) {
    destroySwapchain(h);
    std::lock_guard<std::recursive_mutex> lock(h.presentMutex);
    if (h.surface != VK_NULL_HANDLE && h.instance != VK_NULL_HANDLE) vkDestroySurfaceKHR(h.instance, h.surface, nullptr);
    h.surface = VK_NULL_HANDLE;
}

bool createSurface(Host& h) {
    if (h.surface != VK_NULL_HANDLE) return true;
    if (!h.window) return false;
    VkAndroidSurfaceCreateInfoKHR info{VK_STRUCTURE_TYPE_ANDROID_SURFACE_CREATE_INFO_KHR};
    info.window = h.window;
    VK_TRY(vkCreateAndroidSurfaceKHR(h.instance, &info, nullptr, &h.surface), "vkCreateAndroidSurfaceKHR");
    return true;
}

bool ensureSwapchain(Host& h) {
    if (h.swapchain != VK_NULL_HANDLE) return true;
    if (!createSurface(h)) return false;
    VkSurfaceCapabilitiesKHR caps;
    VK_TRY(vkGetPhysicalDeviceSurfaceCapabilitiesKHR(h.gpu, h.surface, &caps), "surface capabilities");
    h.cachedCaps = caps;
    h.capsCached = true;
    uint32_t formatCount = 0;
    vkGetPhysicalDeviceSurfaceFormatsKHR(h.gpu, h.surface, &formatCount, nullptr);
    std::vector<VkSurfaceFormatKHR> formats(formatCount);
    vkGetPhysicalDeviceSurfaceFormatsKHR(h.gpu, h.surface, &formatCount, formats.data());
    VkSurfaceFormatKHR chosen = formats.empty() ? VkSurfaceFormatKHR{VK_FORMAT_B8G8R8A8_UNORM, VK_COLOR_SPACE_SRGB_NONLINEAR_KHR} : formats.front();
    for (const auto& f : formats) {
        if (isWanted(f.format) && f.colorSpace == VK_COLOR_SPACE_SRGB_NONLINEAR_KHR) {
            chosen = f;
            break;
        }
    }
    VkExtent2D extent = caps.currentExtent;
    if (extent.width == 0xffffffffu) {
        extent.width = static_cast<uint32_t>(ANativeWindow_getWidth(h.window));
        extent.height = static_cast<uint32_t>(ANativeWindow_getHeight(h.window));
    }
    if (extent.width == 0 || extent.height == 0) return false;
    uint32_t imageCount = std::max(caps.minImageCount, 3u);
    if (caps.maxImageCount > 0) imageCount = std::min(imageCount, caps.maxImageCount);

    VkSwapchainCreateInfoKHR info{VK_STRUCTURE_TYPE_SWAPCHAIN_CREATE_INFO_KHR};
    info.surface = h.surface;
    info.minImageCount = imageCount;
    info.imageFormat = chosen.format;
    info.imageColorSpace = chosen.colorSpace;
    info.imageExtent = extent;
    info.imageArrayLayers = 1;
    info.imageUsage = VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT;
    info.imageSharingMode = VK_SHARING_MODE_EXCLUSIVE;
    info.preTransform = (caps.supportedTransforms & VK_SURFACE_TRANSFORM_IDENTITY_BIT_KHR) ? VK_SURFACE_TRANSFORM_IDENTITY_BIT_KHR : caps.currentTransform;
    info.compositeAlpha = (caps.supportedCompositeAlpha & VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR) ? VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR : VK_COMPOSITE_ALPHA_INHERIT_BIT_KHR;
    info.presentMode = VK_PRESENT_MODE_FIFO_KHR;
    info.clipped = VK_TRUE;
    VK_TRY(vkCreateSwapchainKHR(h.device, &info, nullptr, &h.swapchain), "vkCreateSwapchainKHR");
    uint32_t count = 0;
    vkGetSwapchainImagesKHR(h.device, h.swapchain, &count, nullptr);
    h.swapImages.resize(count);
    vkGetSwapchainImagesKHR(h.device, h.swapchain, &count, h.swapImages.data());
    h.swapFormat = chosen.format;
    h.swapExtent = extent;
    VkSemaphoreCreateInfo semaphoreInfo{VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO};
    h.renderDone.assign(count, VK_NULL_HANDLE);
    for (auto& semaphore : h.renderDone) VK_TRY(vkCreateSemaphore(h.device, &semaphoreInfo, nullptr, &semaphore), "vkCreateSemaphore");
    h.swapchainBuilds.fetch_add(1);
    LOGI("swapchain %ux%u, %u images, format %d", extent.width, extent.height, count, static_cast<int>(chosen.format));
    return true;
}

void imageBarrier(VkCommandBuffer cmd, VkImage image, VkImageLayout from, VkImageLayout to, VkPipelineStageFlags srcStage, VkAccessFlags srcAccess,
                  VkPipelineStageFlags dstStage, VkAccessFlags dstAccess) {
    VkImageMemoryBarrier barrier{VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER};
    barrier.oldLayout = from;
    barrier.newLayout = to;
    barrier.srcAccessMask = srcAccess;
    barrier.dstAccessMask = dstAccess;
    barrier.srcQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
    barrier.dstQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
    barrier.image = image;
    barrier.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
    vkCmdPipelineBarrier(cmd, srcStage, dstStage, 0, 0, nullptr, 0, nullptr, 1, &barrier);
}

// Copy the core's image to the swapchain, keeping the picture's proportions inside the viewport.
bool presentFrame(Host& h) {
    std::lock_guard<std::recursive_mutex> lock(h.presentMutex);
    if (!h.window || h.frameImage == VK_NULL_HANDLE || h.frameWidth == 0 || h.frameHeight == 0) return false;
    if (!ensureSwapchain(h)) return false;

    Frame& frame = h.frames[h.syncIndex];
    vkWaitForFences(h.device, 1, &frame.fence, VK_TRUE, UINT64_MAX);
    uint32_t imageIndex = 0;
    VkResult acquired = vkAcquireNextImageKHR(h.device, h.swapchain, UINT64_MAX, frame.acquire, VK_NULL_HANDLE, &imageIndex);
    if (acquired == VK_ERROR_OUT_OF_DATE_KHR || acquired == VK_ERROR_SURFACE_LOST_KHR) {
        destroySwapchain(h);
        if (acquired == VK_ERROR_SURFACE_LOST_KHR) destroySurface(h);
        return false;
    }
    if (acquired != VK_SUCCESS && acquired != VK_SUBOPTIMAL_KHR) {
        LOGE("vkAcquireNextImageKHR: %d", static_cast<int>(acquired));
        return false;
    }

    float left, top, width, height, forcedAspect;
    {
        std::lock_guard<std::mutex> viewLock(h.viewMutex);
        left = h.viewLeft;
        top = h.viewTop;
        width = h.viewWidth;
        height = h.viewHeight;
        forcedAspect = h.aspectOverride;
    }
    const float areaW = width * static_cast<float>(h.swapExtent.width);
    const float areaH = height * static_cast<float>(h.swapExtent.height);
    float aspect = forcedAspect > 0 ? forcedAspect : h.av.geometry.aspect_ratio > 0 ? h.av.geometry.aspect_ratio
                   : static_cast<float>(h.frameWidth) / static_cast<float>(h.frameHeight);
    float drawW = areaW, drawH = areaW / aspect;
    if (drawH > areaH) {
        drawH = areaH;
        drawW = areaH * aspect;
    }
    const int32_t x0 = static_cast<int32_t>(left * static_cast<float>(h.swapExtent.width) + (areaW - drawW) / 2);
    const int32_t y0 = static_cast<int32_t>(top * static_cast<float>(h.swapExtent.height) + (areaH - drawH) / 2);
    const int32_t x1 = x0 + std::max(1, static_cast<int32_t>(drawW));
    const int32_t y1 = y0 + std::max(1, static_cast<int32_t>(drawH));

    VkImage target = h.swapImages[imageIndex];
    VkCommandBuffer cmd = frame.cmd;
    vkResetCommandBuffer(cmd, 0);
    VkCommandBufferBeginInfo begin{VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO};
    begin.flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;
    vkBeginCommandBuffer(cmd, &begin);

    const bool general = h.frameLayout == VK_IMAGE_LAYOUT_GENERAL;
    if (!general) {
        imageBarrier(cmd, h.frameImage, h.frameLayout, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT,
                     VK_ACCESS_MEMORY_WRITE_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_ACCESS_TRANSFER_READ_BIT);
    } else {
        VkMemoryBarrier memory{VK_STRUCTURE_TYPE_MEMORY_BARRIER};
        memory.srcAccessMask = VK_ACCESS_MEMORY_WRITE_BIT;
        memory.dstAccessMask = VK_ACCESS_TRANSFER_READ_BIT;
        vkCmdPipelineBarrier(cmd, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT, 0, 1, &memory, 0, nullptr, 0, nullptr);
    }
    imageBarrier(cmd, target, VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VK_PIPELINE_STAGE_TRANSFER_BIT, 0,
                 VK_PIPELINE_STAGE_TRANSFER_BIT, VK_ACCESS_TRANSFER_WRITE_BIT);
    VkClearColorValue black{};
    VkImageSubresourceRange range{VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
    vkCmdClearColorImage(cmd, target, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, &black, 1, &range);
    VkMemoryBarrier clearDone{VK_STRUCTURE_TYPE_MEMORY_BARRIER};
    clearDone.srcAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT;
    clearDone.dstAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT;
    vkCmdPipelineBarrier(cmd, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT, 0, 1, &clearDone, 0, nullptr, 0, nullptr);

    VkImageBlit blit{};
    blit.srcSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1};
    blit.srcOffsets[1] = {static_cast<int32_t>(h.frameWidth), static_cast<int32_t>(h.frameHeight), 1};
    blit.dstSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1};
    blit.dstOffsets[0] = {x0, y0, 0};
    blit.dstOffsets[1] = {x1, y1, 1};
    vkCmdBlitImage(cmd, h.frameImage, general ? VK_IMAGE_LAYOUT_GENERAL : VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, target,
                   VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &blit, VK_FILTER_LINEAR);

    imageBarrier(cmd, target, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VK_IMAGE_LAYOUT_PRESENT_SRC_KHR, VK_PIPELINE_STAGE_TRANSFER_BIT,
                 VK_ACCESS_TRANSFER_WRITE_BIT, VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT, 0);
    if (!general) {
        imageBarrier(cmd, h.frameImage, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, h.frameLayout, VK_PIPELINE_STAGE_TRANSFER_BIT, 0,
                     VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, VK_ACCESS_MEMORY_READ_BIT | VK_ACCESS_MEMORY_WRITE_BIT);
    }
    vkEndCommandBuffer(cmd);

    VkPipelineStageFlags waitStage = VK_PIPELINE_STAGE_TRANSFER_BIT;
    VkSubmitInfo submit{VK_STRUCTURE_TYPE_SUBMIT_INFO};
    submit.waitSemaphoreCount = 1;
    submit.pWaitSemaphores = &frame.acquire;
    submit.pWaitDstStageMask = &waitStage;
    submit.commandBufferCount = 1;
    submit.pCommandBuffers = &cmd;
    submit.signalSemaphoreCount = 1;
    submit.pSignalSemaphores = &h.renderDone[imageIndex];

    VkPresentInfoKHR present{VK_STRUCTURE_TYPE_PRESENT_INFO_KHR};
    present.waitSemaphoreCount = 1;
    present.pWaitSemaphores = &h.renderDone[imageIndex];
    present.swapchainCount = 1;
    present.pSwapchains = &h.swapchain;
    present.pImageIndices = &imageIndex;

    VkResult presented;
    {
        std::lock_guard<std::mutex> queueLock(h.queueMutex);
        vkResetFences(h.device, 1, &frame.fence);
        VkResult submitted = vkQueueSubmit(h.queue, 1, &submit, frame.fence);
        if (submitted != VK_SUCCESS) {
            LOGE("vkQueueSubmit: %d", static_cast<int>(submitted));
            return false;
        }
        presented = vkQueuePresentKHR(h.queue, &present);
    }
    h.syncIndex = (h.syncIndex + 1) % kSyncCount;
    if (presented == VK_SUBOPTIMAL_KHR) {
        // The picture is still shown, only the compositor rotates or scales it. Rebuilding the swapchain here made
        // a driver that always answers "suboptimal" (a rotated panel, the emulator) drain the queue on every frame.
        if (h.suboptimal.fetch_add(1) == 0) LOGI("present is suboptimal, swapchain kept");
    } else if (presented == VK_ERROR_OUT_OF_DATE_KHR) {
        destroySwapchain(h);
    } else if (presented == VK_ERROR_SURFACE_LOST_KHR) {
        destroySurface(h);
    } else if (presented != VK_SUCCESS) {
        LOGE("vkQueuePresentKHR: %d", static_cast<int>(presented));
    }
    h.framesPresented.fetch_add(1);
    return true;
}

void destroyVulkan(Host& h) {
    if (h.device != VK_NULL_HANDLE) {
        {
            std::lock_guard<std::mutex> queueLock(h.queueMutex);
            vkQueueWaitIdle(h.queue);
        }
        destroySwapchain(h);
        for (auto& f : h.frames) {
            if (f.fence) vkDestroyFence(h.device, f.fence, nullptr);
            if (f.acquire) vkDestroySemaphore(h.device, f.acquire, nullptr);
            if (f.pool) vkDestroyCommandPool(h.device, f.pool, nullptr);
            f = {};
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Loading
// ---------------------------------------------------------------------------------------------

template <typename T>
bool symbol(void* lib, const char* name, T* out, bool required = true) {
    *out = reinterpret_cast<T>(dlsym(lib, name));
    if (!*out && required) LOGE("missing %s", name);
    return *out != nullptr || !required;
}

std::string jstringToString(JNIEnv* env, jstring value) {
    if (!value) return {};
    const char* chars = env->GetStringUTFChars(value, nullptr);
    std::string result = chars ? chars : "";
    if (chars) env->ReleaseStringUTFChars(value, chars);
    return result;
}

void release(Host* h) {
    if (!h) return;
    // The libretro order is: content, then graphics context. PPSSPP frees its context object when the content unloads and
    // then crashes on a null pointer if asked to destroy the context afterwards, so it gets the reverse order.
    const bool contextFirst = h->sysInfo.library_name && std::strcmp(h->sysInfo.library_name, "PPSSPP") == 0;
    const bool destroyContext = h->hwSet && h->hw.context_destroy && h->device != VK_NULL_HANDLE;
    if (contextFirst && destroyContext) h->hw.context_destroy();
    if (h->gameLoaded && h->c_unload_game) h->c_unload_game();
    if (!contextFirst && destroyContext) h->hw.context_destroy();
    if (h->negotiationSet && h->negotiation.destroy_device && h->ownsDevice) h->negotiation.destroy_device();
    if (h->initialized && h->c_deinit) h->c_deinit();
    stopAudio(*h);
    destroyVulkan(*h);
    destroySurface(*h);
    if (h->device != VK_NULL_HANDLE && h->ownsDevice) vkDestroyDevice(h->device, nullptr);
    if (h->instance != VK_NULL_HANDLE) vkDestroyInstance(h->instance, nullptr);
    if (h->window) ANativeWindow_release(h->window);
    if (h->lib) dlclose(h->lib);
    if (g == h) g = nullptr;
    delete h;
}

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL Java_ovh_verbois_retrohub_game_NativeVulkan_create(JNIEnv* env, jobject, jstring corePath, jstring gamePath, jstring systemDir,
                                                                            jstring saveDir, jobjectArray options, jint language, jboolean lowLatency) {
    if (g) {
        LOGE("a game is already running");
        return 0;
    }
    auto* h = new Host();
    for (auto& p : h->pad) p = 0;
    for (auto& port : h->analog)
        for (auto& stick : port)
            for (auto& axis : stick) axis = 0;
    h->corePath = jstringToString(env, corePath);
    h->gamePath = jstringToString(env, gamePath);
    h->systemDir = jstringToString(env, systemDir);
    h->saveDir = jstringToString(env, saveDir);
    h->language = static_cast<unsigned>(language);
    h->lowLatency = lowLatency;
    const jsize pairs = options ? env->GetArrayLength(options) / 2 : 0;
    for (jsize i = 0; i < pairs; ++i) {
        auto key = static_cast<jstring>(env->GetObjectArrayElement(options, i * 2));
        auto value = static_cast<jstring>(env->GetObjectArrayElement(options, i * 2 + 1));
        h->overrides[jstringToString(env, key)] = jstringToString(env, value);
        env->DeleteLocalRef(key);
        env->DeleteLocalRef(value);
    }
    h->lib = dlopen(h->corePath.c_str(), RTLD_NOW | RTLD_LOCAL);
    if (!h->lib) {
        LOGE("dlopen %s: %s", h->corePath.c_str(), dlerror());
        delete h;
        return 0;
    }
    bool ok = symbol(h->lib, "retro_init", &h->c_init) && symbol(h->lib, "retro_deinit", &h->c_deinit) && symbol(h->lib, "retro_run", &h->c_run) &&
              symbol(h->lib, "retro_reset", &h->c_reset) && symbol(h->lib, "retro_get_system_info", &h->c_get_system_info) &&
              symbol(h->lib, "retro_get_system_av_info", &h->c_get_av_info) && symbol(h->lib, "retro_load_game", &h->c_load_game) &&
              symbol(h->lib, "retro_unload_game", &h->c_unload_game) && symbol(h->lib, "retro_serialize_size", &h->c_serialize_size) &&
              symbol(h->lib, "retro_serialize", &h->c_serialize) && symbol(h->lib, "retro_unserialize", &h->c_unserialize) &&
              symbol(h->lib, "retro_get_memory_data", &h->c_memory_data) && symbol(h->lib, "retro_get_memory_size", &h->c_memory_size) &&
              symbol(h->lib, "retro_set_controller_port_device", &h->c_set_port_device) && symbol(h->lib, "retro_cheat_reset", &h->c_cheat_reset) &&
              symbol(h->lib, "retro_cheat_set", &h->c_cheat_set);
    void (*setEnvironment)(retro_environment_t) = nullptr;
    void (*setVideo)(retro_video_refresh_t) = nullptr;
    void (*setAudioSample)(retro_audio_sample_t) = nullptr;
    void (*setAudioBatch)(retro_audio_sample_batch_t) = nullptr;
    void (*setInputPoll)(retro_input_poll_t) = nullptr;
    void (*setInputState)(retro_input_state_t) = nullptr;
    ok = ok && symbol(h->lib, "retro_set_environment", &setEnvironment) && symbol(h->lib, "retro_set_video_refresh", &setVideo) &&
         symbol(h->lib, "retro_set_audio_sample", &setAudioSample) && symbol(h->lib, "retro_set_audio_sample_batch", &setAudioBatch) &&
         symbol(h->lib, "retro_set_input_poll", &setInputPoll) && symbol(h->lib, "retro_set_input_state", &setInputState);
    if (!ok) {
        release(h);
        return 0;
    }
    g = h;
    setEnvironment(environment);
    h->c_init();
    h->initialized = true;
    setVideo(videoRefresh);
    setAudioSample(audioSample);
    setAudioBatch(audioBatch);
    setInputPoll(inputPoll);
    setInputState(inputState);
    h->c_get_system_info(&h->sysInfo);
    return reinterpret_cast<jlong>(h);
}

// Loads the game, builds the Vulkan context the core negotiated and starts audio.
JNIEXPORT jint JNICALL Java_ovh_verbois_retrohub_game_NativeVulkan_start(JNIEnv* env, jobject, jlong handle, jobject surface) {
    auto* h = reinterpret_cast<Host*>(handle);
    if (!h) return kErrLoadLibrary;
    {
        std::lock_guard<std::recursive_mutex> lock(h->presentMutex);
        if (surface) h->window = ANativeWindow_fromSurface(env, surface);
    }
    retro_game_info game{};
    game.path = h->gamePath.c_str();
    if (!h->sysInfo.need_fullpath) {
        FILE* file = std::fopen(h->gamePath.c_str(), "rb");
        if (!file) return kErrLoadGame;
        std::fseek(file, 0, SEEK_END);
        long size = std::ftell(file);
        std::fseek(file, 0, SEEK_SET);
        h->gameData.resize(static_cast<size_t>(size));
        size_t read = std::fread(h->gameData.data(), 1, h->gameData.size(), file);
        std::fclose(file);
        if (read != h->gameData.size()) return kErrLoadGame;
        game.data = h->gameData.data();
        game.size = h->gameData.size();
    }
    if (!h->c_load_game(&game)) {
        LOGE("retro_load_game failed");
        return kErrLoadGame;
    }
    h->gameLoaded = true;
    // Like RetroArch, declare a joypad on every port: Dolphin only wires its pads when it is told the device type.
    for (unsigned port = 0; port < 4; ++port) h->c_set_port_device(port, RETRO_DEVICE_JOYPAD);
    if (!h->hwSet) {
        LOGE("the core did not ask for a Vulkan context");
        return kErrVulkan;
    }
    h->c_get_av_info(&h->av);

    if (!createInstance(*h)) return kErrVulkan;
    {
        std::lock_guard<std::recursive_mutex> lock(h->presentMutex);
        if (!createSurface(*h)) return kErrVulkan;
    }
    if (!createDevice(*h) || !createFrames(*h)) return kErrVulkan;
    fillInterface(*h);
    if (h->hw.context_reset) h->hw.context_reset();
    startAudio(*h);
    h->deadline = std::chrono::steady_clock::now();
    LOGI("started: %ux%u, %.2f fps, aspect %.3f", h->av.geometry.base_width, h->av.geometry.base_height, h->av.timing.fps, h->av.geometry.aspect_ratio);
    return kOk;
}

JNIEXPORT void JNICALL Java_ovh_verbois_retrohub_game_NativeVulkan_setSurface(JNIEnv* env, jobject, jlong handle, jobject surface) {
    auto* h = reinterpret_cast<Host*>(handle);
    if (!h) return;
    std::lock_guard<std::recursive_mutex> lock(h->presentMutex);
    if (h->window) {
        if (h->instance != VK_NULL_HANDLE) destroySurface(*h);
        ANativeWindow_release(h->window);
        h->window = nullptr;
    }
    if (surface) h->window = ANativeWindow_fromSurface(env, surface);
}

// Runs `speed` emulated frames, shows the last one and waits for the audio (or the clock).
JNIEXPORT jint JNICALL Java_ovh_verbois_retrohub_game_NativeVulkan_runFrame(JNIEnv*, jobject, jlong handle, jint speed) {
    auto* h = reinterpret_cast<Host*>(handle);
    if (!h || !h->gameLoaded) return kRunFailed;
    {
        std::lock_guard<std::recursive_mutex> lock(h->presentMutex);
        if (!h->window) return kRunIdle;
    }
    h->fastForward = speed > 1;
    const auto entered = std::chrono::steady_clock::now();
    for (int i = 0; i < std::max(1, speed); ++i) {
        h->frameReady = false;
        h->c_run();
        if (h->shutdownRequested) return kRunShutdown;
    }
    if (h->frameReady) presentFrame(*h);
    const auto produced = std::chrono::steady_clock::now();

    const double fps = h->av.timing.fps > 1 ? h->av.timing.fps : 60.0;
    const auto frameTime = std::chrono::duration<double>(1.0 / fps);
    if (speed <= 1) {
        recordFrame(*h, entered, produced, frameTime);
        if (h->stream && h->audioEnabled.load()) {
            // The audio clock paces the game: keep about three frames of sound queued.
            const uint64_t target = static_cast<uint64_t>(h->coreRate / fps * 3);
            for (int waited = 0; waited < 200; ++waited) {
                if (h->audio.queued() <= target) break;
                std::this_thread::sleep_for(std::chrono::milliseconds(1));
            }
            h->deadline = std::chrono::steady_clock::now();
        } else {
            h->deadline += std::chrono::duration_cast<std::chrono::steady_clock::duration>(frameTime);
            auto now = std::chrono::steady_clock::now();
            if (h->deadline < now - std::chrono::milliseconds(100)) h->deadline = now;
            std::this_thread::sleep_until(h->deadline);
        }
    } else {
        h->hasLastEntry = false;
        h->deadline = std::chrono::steady_clock::now();
    }
    return kOk;
}

// One line of figures for the reports, from any thread while the game runs (never after destroy). It avoids
// "/" and URLs so that the report's redaction leaves it untouched.
JNIEXPORT jstring JNICALL Java_ovh_verbois_retrohub_game_NativeVulkan_stats(JNIEnv* env, jobject, jlong handle) {
    auto* h = reinterpret_cast<Host*>(handle);
    if (!h) return env->NewStringUTF("");
    const uint32_t recorded = h->recorded.load(std::memory_order_acquire);
    auto run = window(h->runUs, recorded, false);
    auto frame = window(h->intervalUs, recorded, true);
    char text[640];
    int length = std::snprintf(text, sizeof(text),
                               "frames=%llu slow=%llu hitches=%llu budget_ms=%.1f | core_ms p50=%.1f p95=%.1f p99=%.1f worst=%.1f | frame_ms p50=%.1f p95=%.1f p99=%.1f worst=%.1f",
                               static_cast<unsigned long long>(h->timedFrames.load()), static_cast<unsigned long long>(h->slowFrames.load()),
                               static_cast<unsigned long long>(h->hitches.load()), 1000.0 / (h->av.timing.fps > 1 ? h->av.timing.fps : 60.0), percentileMs(run, 0.50), percentileMs(run, 0.95),
                               percentileMs(run, 0.99), h->worstRunUs.load() / 1000.0, percentileMs(frame, 0.50), percentileMs(frame, 0.95),
                               percentileMs(frame, 0.99), h->worstIntervalUs.load() / 1000.0);
    if (h->stream && length > 0 && length < static_cast<int>(sizeof(text))) {
        const double lowMs = static_cast<double>(h->audio.takeLowWater()) * 1000.0 / h->coreRate;
        std::snprintf(text + length, sizeof(text) - static_cast<size_t>(length),
                      " | audio underruns=%llu silent_ms=%llu dropped=%llu xruns=%d low_ms=%.0f | swapchains=%llu suboptimal=%llu",
                      static_cast<unsigned long long>(h->audio.underruns()),
                      static_cast<unsigned long long>(h->audio.silentFrames() * 1000 / static_cast<uint64_t>(h->deviceRate)),
                      static_cast<unsigned long long>(h->audio.droppedFrames()), AAudioStream_getXRunCount(h->stream), lowMs,
                      static_cast<unsigned long long>(h->swapchainBuilds.load()), static_cast<unsigned long long>(h->suboptimal.load()));
    }
    return env->NewStringUTF(text);
}

// "name|api|driver|vendor" of the GPU in use: api as major.minor.patch, driver and vendor as hexadecimal.
JNIEXPORT jstring JNICALL Java_ovh_verbois_retrohub_game_NativeVulkan_gpuInfo(JNIEnv* env, jobject, jlong handle) {
    auto* h = reinterpret_cast<Host*>(handle);
    if (!h) return env->NewStringUTF("");
    char text[400];
    std::snprintf(text, sizeof(text), "%s|%u.%u.%u|%x|%x", h->gpuName, VK_VERSION_MAJOR(h->gpuApi), VK_VERSION_MINOR(h->gpuApi),
                  VK_VERSION_PATCH(h->gpuApi), h->gpuDriver, h->gpuVendor);
    return env->NewStringUTF(text);
}

JNIEXPORT jlong JNICALL Java_ovh_verbois_retrohub_game_NativeVulkan_frames(JNIEnv*, jobject, jlong handle) {
    auto* h = reinterpret_cast<Host*>(handle);
    return h ? h->framesPresented.load() : 0;
}

JNIEXPORT jfloat JNICALL Java_ovh_verbois_retrohub_game_NativeVulkan_rumble(JNIEnv*, jobject, jlong handle) {
    auto* h = reinterpret_cast<Host*>(handle);
    return h ? std::max(h->rumbleWeak.load(), h->rumbleStrong.load()) : 0.0f;
}

JNIEXPORT void JNICALL Java_ovh_verbois_retrohub_game_NativeVulkan_setAudio(JNIEnv*, jobject, jlong handle, jboolean enabled) {
    auto* h = reinterpret_cast<Host*>(handle);
    if (!h) return;
    h->audioEnabled = enabled;
    // Drop what is queued so that resuming does not replay old sound.
    h->audio.flush();
}

JNIEXPORT void JNICALL Java_ovh_verbois_retrohub_game_NativeVulkan_key(JNIEnv*, jobject, jlong handle, jint port, jint id, jboolean pressed) {
    auto* h = reinterpret_cast<Host*>(handle);
    if (!h || port < 0 || port > 3 || id < 0 || id > 15) return;
    if (pressed) {
        h->pad[port].fetch_or(1u << id);
    } else {
        h->pad[port].fetch_and(~(1u << id));
    }
}

JNIEXPORT void JNICALL Java_ovh_verbois_retrohub_game_NativeVulkan_stick(JNIEnv*, jobject, jlong handle, jint port, jint index, jfloat x, jfloat y) {
    auto* h = reinterpret_cast<Host*>(handle);
    if (!h || port < 0 || port > 3 || index < 0 || index > 1) return;
    h->analog[port][index][0] = static_cast<int>(std::clamp(x, -1.0f, 1.0f) * 32767.0f);
    h->analog[port][index][1] = static_cast<int>(std::clamp(y, -1.0f, 1.0f) * 32767.0f);
}

// A touch at (x, y), both as a fraction of the view, becomes a position over the picture as the core expects it.
JNIEXPORT void JNICALL Java_ovh_verbois_retrohub_game_NativeVulkan_touch(JNIEnv*, jobject, jlong handle, jfloat x, jfloat y, jboolean down) {
    auto* h = reinterpret_cast<Host*>(handle);
    if (!h) return;
    if (!down) {
        h->pointerDown = 0;
        return;
    }
    float left, top, width, height, forcedAspect;
    {
        std::lock_guard<std::mutex> lock(h->viewMutex);
        left = h->viewLeft;
        top = h->viewTop;
        width = h->viewWidth;
        height = h->viewHeight;
        forcedAspect = h->aspectOverride;
    }
    const float viewW = h->swapExtent.width > 0 ? static_cast<float>(h->swapExtent.width) : 1.0f;
    const float viewH = h->swapExtent.height > 0 ? static_cast<float>(h->swapExtent.height) : 1.0f;
    const float areaW = width * viewW, areaH = height * viewH;
    if (areaW <= 0 || areaH <= 0) return;
    float aspect = forcedAspect > 0 ? forcedAspect : h->av.geometry.aspect_ratio > 0 ? h->av.geometry.aspect_ratio
                   : (h->frameHeight > 0 ? static_cast<float>(h->frameWidth) / static_cast<float>(h->frameHeight) : 1.0f);
    float drawW = areaW, drawH = areaW / aspect;
    if (drawH > areaH) {
        drawH = areaH;
        drawW = areaH * aspect;
    }
    const float x0 = left * viewW + (areaW - drawW) / 2;
    const float y0 = top * viewH + (areaH - drawH) / 2;
    const float px = std::clamp((x * viewW - x0) / drawW, 0.0f, 1.0f);
    const float py = std::clamp((y * viewH - y0) / drawH, 0.0f, 1.0f);
    h->pointerX = static_cast<int>((px * 2 - 1) * 32767.0f);
    h->pointerY = static_cast<int>((py * 2 - 1) * 32767.0f);
    h->pointerDown = 1;
}

JNIEXPORT void JNICALL Java_ovh_verbois_retrohub_game_NativeVulkan_setViewport(JNIEnv*, jobject, jlong handle, jfloat left, jfloat top, jfloat width,
                                                                                jfloat height) {
    auto* h = reinterpret_cast<Host*>(handle);
    if (!h) return;
    std::lock_guard<std::mutex> lock(h->viewMutex);
    h->viewLeft = left;
    h->viewTop = top;
    h->viewWidth = width;
    h->viewHeight = height;
}

JNIEXPORT void JNICALL Java_ovh_verbois_retrohub_game_NativeVulkan_setAspect(JNIEnv*, jobject, jlong handle, jfloat aspect) {
    auto* h = reinterpret_cast<Host*>(handle);
    if (!h) return;
    std::lock_guard<std::mutex> lock(h->viewMutex);
    h->aspectOverride = aspect;
}

JNIEXPORT void JNICALL Java_ovh_verbois_retrohub_game_NativeVulkan_setOptions(JNIEnv* env, jobject, jlong handle, jobjectArray options) {
    auto* h = reinterpret_cast<Host*>(handle);
    if (!h || !options) return;
    const jsize pairs = env->GetArrayLength(options) / 2;
    std::lock_guard<std::mutex> lock(h->optionMutex);
    for (jsize i = 0; i < pairs; ++i) {
        auto key = static_cast<jstring>(env->GetObjectArrayElement(options, i * 2));
        auto value = static_cast<jstring>(env->GetObjectArrayElement(options, i * 2 + 1));
        std::string k = jstringToString(env, key), v = jstringToString(env, value);
        h->overrides[k] = v;
        for (auto& variable : h->variables) {
            if (variable.key == k) variable.value = v;
        }
        env->DeleteLocalRef(key);
        env->DeleteLocalRef(value);
    }
    h->variablesDirty = true;
}

// Triples: key, current value, "Label; value1|value2".
JNIEXPORT jobjectArray JNICALL Java_ovh_verbois_retrohub_game_NativeVulkan_variables(JNIEnv* env, jobject, jlong handle) {
    auto* h = reinterpret_cast<Host*>(handle);
    jclass stringClass = env->FindClass("java/lang/String");
    if (!h) return env->NewObjectArray(0, stringClass, nullptr);
    std::lock_guard<std::mutex> lock(h->optionMutex);
    jobjectArray result = env->NewObjectArray(static_cast<jsize>(h->variables.size() * 3), stringClass, nullptr);
    jsize index = 0;
    for (const auto& v : h->variables) {
        std::string description = v.label + "; ";
        for (size_t i = 0; i < v.values.size(); ++i) description += (i ? "|" : "") + v.values[i];
        jstring key = env->NewStringUTF(v.key.c_str());
        jstring value = env->NewStringUTF(v.value.c_str());
        jstring text = env->NewStringUTF(description.c_str());
        env->SetObjectArrayElement(result, index++, key);
        env->SetObjectArrayElement(result, index++, value);
        env->SetObjectArrayElement(result, index++, text);
        env->DeleteLocalRef(key);
        env->DeleteLocalRef(value);
        env->DeleteLocalRef(text);
    }
    return result;
}

JNIEXPORT void JNICALL Java_ovh_verbois_retrohub_game_NativeVulkan_setControllerType(JNIEnv*, jobject, jlong handle, jint port, jint type) {
    auto* h = reinterpret_cast<Host*>(handle);
    if (h && h->gameLoaded) h->c_set_port_device(static_cast<unsigned>(port), static_cast<unsigned>(type));
}

JNIEXPORT void JNICALL Java_ovh_verbois_retrohub_game_NativeVulkan_setCheat(JNIEnv* env, jobject, jlong handle, jint index, jboolean enabled, jstring code) {
    auto* h = reinterpret_cast<Host*>(handle);
    if (!h || !h->gameLoaded) return;
    std::string text = jstringToString(env, code);
    h->c_cheat_set(static_cast<unsigned>(index), enabled, text.c_str());
}

JNIEXPORT void JNICALL Java_ovh_verbois_retrohub_game_NativeVulkan_reset(JNIEnv*, jobject, jlong handle) {
    auto* h = reinterpret_cast<Host*>(handle);
    if (h && h->gameLoaded) h->c_reset();
}

JNIEXPORT jbyteArray JNICALL Java_ovh_verbois_retrohub_game_NativeVulkan_serialize(JNIEnv* env, jobject, jlong handle) {
    auto* h = reinterpret_cast<Host*>(handle);
    if (!h || !h->gameLoaded) return nullptr;
    size_t size = h->c_serialize_size();
    if (size == 0) return nullptr;
    std::vector<char> buffer(size);
    if (!h->c_serialize(buffer.data(), size)) return nullptr;
    jbyteArray result = env->NewByteArray(static_cast<jsize>(size));
    env->SetByteArrayRegion(result, 0, static_cast<jsize>(size), reinterpret_cast<const jbyte*>(buffer.data()));
    return result;
}

JNIEXPORT jboolean JNICALL Java_ovh_verbois_retrohub_game_NativeVulkan_unserialize(JNIEnv* env, jobject, jlong handle, jbyteArray data) {
    auto* h = reinterpret_cast<Host*>(handle);
    if (!h || !h->gameLoaded || !data) return JNI_FALSE;
    jsize size = env->GetArrayLength(data);
    jbyte* bytes = env->GetByteArrayElements(data, nullptr);
    bool ok = h->c_unserialize(bytes, static_cast<size_t>(size));
    env->ReleaseByteArrayElements(data, bytes, JNI_ABORT);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jbyteArray JNICALL Java_ovh_verbois_retrohub_game_NativeVulkan_sram(JNIEnv* env, jobject, jlong handle) {
    auto* h = reinterpret_cast<Host*>(handle);
    if (!h || !h->gameLoaded) return nullptr;
    size_t size = h->c_memory_size(RETRO_MEMORY_SAVE_RAM);
    void* data = h->c_memory_data(RETRO_MEMORY_SAVE_RAM);
    if (!data || size == 0) return env->NewByteArray(0);
    jbyteArray result = env->NewByteArray(static_cast<jsize>(size));
    env->SetByteArrayRegion(result, 0, static_cast<jsize>(size), static_cast<const jbyte*>(data));
    return result;
}

JNIEXPORT jboolean JNICALL Java_ovh_verbois_retrohub_game_NativeVulkan_setSram(JNIEnv* env, jobject, jlong handle, jbyteArray bytes) {
    auto* h = reinterpret_cast<Host*>(handle);
    if (!h || !h->gameLoaded || !bytes) return JNI_FALSE;
    size_t size = h->c_memory_size(RETRO_MEMORY_SAVE_RAM);
    void* data = h->c_memory_data(RETRO_MEMORY_SAVE_RAM);
    if (!data || size == 0) return JNI_FALSE;
    jsize length = env->GetArrayLength(bytes);
    env->GetByteArrayRegion(bytes, 0, std::min<jsize>(length, static_cast<jsize>(size)), static_cast<jbyte*>(data));
    return JNI_TRUE;
}

JNIEXPORT void JNICALL Java_ovh_verbois_retrohub_game_NativeVulkan_destroy(JNIEnv*, jobject, jlong handle) {
    release(reinterpret_cast<Host*>(handle));
}

// Whether the phone has a Vulkan 1.1 driver able to present on an Android surface.
JNIEXPORT jboolean JNICALL Java_ovh_verbois_retrohub_game_NativeVulkan_supported(JNIEnv*, jobject) {
    uint32_t version = VK_API_VERSION_1_0;
    auto enumerate = reinterpret_cast<PFN_vkEnumerateInstanceVersion>(vkGetInstanceProcAddr(VK_NULL_HANDLE, "vkEnumerateInstanceVersion"));
    if (!enumerate || enumerate(&version) != VK_SUCCESS || version < VK_API_VERSION_1_1) return JNI_FALSE;
    uint32_t count = 0;
    vkEnumerateInstanceExtensionProperties(nullptr, &count, nullptr);
    std::vector<VkExtensionProperties> available(count);
    vkEnumerateInstanceExtensionProperties(nullptr, &count, available.data());
    if (!hasExtension(available, VK_KHR_SURFACE_EXTENSION_NAME) || !hasExtension(available, VK_KHR_ANDROID_SURFACE_EXTENSION_NAME)) return JNI_FALSE;
    VkApplicationInfo app{VK_STRUCTURE_TYPE_APPLICATION_INFO};
    app.apiVersion = VK_API_VERSION_1_1;
    const char* extensions[] = {VK_KHR_SURFACE_EXTENSION_NAME, VK_KHR_ANDROID_SURFACE_EXTENSION_NAME};
    VkInstanceCreateInfo info{VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO};
    info.pApplicationInfo = &app;
    info.enabledExtensionCount = 2;
    info.ppEnabledExtensionNames = extensions;
    VkInstance instance = VK_NULL_HANDLE;
    if (vkCreateInstance(&info, nullptr, &instance) != VK_SUCCESS) return JNI_FALSE;
    uint32_t gpus = 0;
    vkEnumeratePhysicalDevices(instance, &gpus, nullptr);
    vkDestroyInstance(instance, nullptr);
    return gpus > 0 ? JNI_TRUE : JNI_FALSE;
}

}  // extern "C"

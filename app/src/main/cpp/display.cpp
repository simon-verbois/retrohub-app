#include <jni.h>
#include <dlfcn.h>
#include <cstdlib>

// Adapter for the pinned LibretroDroid 0.14.0 host. Its Kotlin API does not expose
// libretro rotation. Use its exported environment callback, without object layouts
// or private field offsets. The real-core display test verifies this ABI in both builds.
struct Geometry {
    unsigned width, height, max_width, max_height;
    float aspect;
};
struct AvInfo {
    Geometry geometry;
    double fps, sample_rate;
};

extern "C" JNIEXPORT jboolean JNICALL
Java_ovh_verbois_retrohub_game_NativeDisplay_configure(
        JNIEnv* env, jobject, jstring core_path, jint clockwise_degrees, jfloat aspect) {
    void* host = dlopen("liblibretrodroid.so", RTLD_NOW | RTLD_NOLOAD);
    if (!host) return JNI_FALSE;
    auto callback = reinterpret_cast<bool (*)(unsigned, void*)>(
        dlsym(host, "_ZN11Environment20callback_environmentEjPv"));
    void* instance = dlsym(host, "_ZZN11Environment11getInstanceEvE8instance");
    auto width = reinterpret_cast<unsigned (*)(const void*)>(
        dlsym(host, "_ZNK11Environment20getGameGeometryWidthEv"));
    auto height = reinterpret_cast<unsigned (*)(const void*)>(
        dlsym(host, "_ZNK11Environment21getGameGeometryHeightEv"));
    const char* path = env->GetStringUTFChars(core_path, nullptr);
    void* core = path ? dlopen(path, RTLD_NOW | RTLD_NOLOAD) : nullptr;
    if (path) env->ReleaseStringUTFChars(core_path, path);
    auto av_info = core ? reinterpret_cast<void (*)(AvInfo*)>(dlsym(core, "retro_get_system_av_info")) : nullptr;
    bool applied = false;
    if (callback && instance && width && height && av_info && aspect > 0) {
        AvInfo info{};
        av_info(&info);
        // Preserve dynamic core dimensions and internal resolution; only change aspect.
        if (width(instance) && height(instance)) {
            info.geometry.width = width(instance);
            info.geometry.height = height(instance);
        }
        info.geometry.aspect = aspect;
        unsigned turns = (4 - clockwise_degrees / 90) % 4;
        applied = callback(37 /* RETRO_ENVIRONMENT_SET_GEOMETRY */, &info.geometry)
            && callback(1 /* RETRO_ENVIRONMENT_SET_ROTATION */, &turns);
    }
    if (core) dlclose(core);
    dlclose(host);
    return applied ? JNI_TRUE : JNI_FALSE;
}

// Machine-state capture straight into native memory that outlives the capture.
// LibretroDroid's own serializeState allocates a fresh native buffer for every call, then copies it
// into a second, Java-heap array: for the 60 to 150 MiB states of PS2, 3DS and PSP cores that is
// two cold allocations and a full copy on the emulation thread, on top of the core's own work.
// retro_serialize_size and retro_serialize are called on the emulation thread, the only one that
// runs retro_run, so nothing overlaps the core.

namespace {
using SizeFn = size_t (*)();
using SerializeFn = bool (*)(void*, size_t);

struct Core {
    void* handle = nullptr;
    SizeFn size = nullptr;
    SerializeFn serialize = nullptr;
    ~Core() { if (handle) dlclose(handle); }
};

Core open_core(JNIEnv* env, jstring core_path) {
    Core core;
    const char* path = core_path ? env->GetStringUTFChars(core_path, nullptr) : nullptr;
    if (!path) return core;
    core.handle = dlopen(path, RTLD_NOW | RTLD_NOLOAD);
    env->ReleaseStringUTFChars(core_path, path);
    if (!core.handle) return core;
    core.size = reinterpret_cast<SizeFn>(dlsym(core.handle, "retro_serialize_size"));
    core.serialize = reinterpret_cast<SerializeFn>(dlsym(core.handle, "retro_serialize"));
    return core;
}
}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_ovh_verbois_retrohub_game_NativeState_serializeSize(JNIEnv* env, jobject, jstring core_path) {
    Core core = open_core(env, core_path);
    return core.size ? static_cast<jlong>(core.size()) : -1;
}

extern "C" JNIEXPORT jobject JNICALL
Java_ovh_verbois_retrohub_game_NativeState_allocate(JNIEnv* env, jobject, jlong capacity) {
    if (capacity <= 0) return nullptr;
    void* memory = malloc(static_cast<size_t>(capacity));
    if (!memory) return nullptr;
    jobject buffer = env->NewDirectByteBuffer(memory, capacity);
    if (!buffer) free(memory);
    return buffer;
}

extern "C" JNIEXPORT void JNICALL
Java_ovh_verbois_retrohub_game_NativeState_free(JNIEnv* env, jobject, jobject buffer) {
    if (buffer) free(env->GetDirectBufferAddress(buffer));
}

extern "C" JNIEXPORT jboolean JNICALL
Java_ovh_verbois_retrohub_game_NativeState_serialize(JNIEnv* env, jobject, jstring core_path, jobject buffer, jlong size) {
    Core core = open_core(env, core_path);
    void* memory = buffer ? env->GetDirectBufferAddress(buffer) : nullptr;
    if (!core.serialize || !memory || size <= 0 || env->GetDirectBufferCapacity(buffer) < size) return JNI_FALSE;
    return core.serialize(memory, static_cast<size_t>(size)) ? JNI_TRUE : JNI_FALSE;
}

// Reelmark's JPEG XL encoder: libjxl (BSD-3-Clause, third_party/libjxl) behind one JNI call.
// RGBA in (opaque frame grabs, sRGB), a .jxl file out; null on any failure. No threads of its
// own: the caller is Reelmark's still thread.
//
// Built without C++ exceptions, so a failed std::vector allocation would abort the whole app
// (and lose a take being recorded). Every buffer here is malloc'd and checked instead, sizes are
// capped up front, and a Java array that can't be made returns null with nothing pending (#176).
#include <jni.h>
#include <jxl/decode.h>
#include <jxl/encode.h>
#include <android/log.h>
#include <cstdlib>
#include <cstring>

namespace {
// The largest picture handled: 64 megapixels (8K is 33), the largest file 256 MB.
constexpr long long kMaxPixels = 64LL * 1024 * 1024;
constexpr size_t kMaxBytes = 256u * 1024 * 1024;

// libjxl's own buffers (#192): handed out from a byte budget; past it libjxl gets null and
// reports an error instead of the process running out of memory. Its std::vector growth still
// uses the global allocator (vendored sources are not edited), so the budget is what caps the
// large image buffers, and the caller passes a smaller one while a take is recording.
struct Budget {
    size_t left;
};

void* budgetAlloc(void* opaque, size_t size) {
    auto* b = static_cast<Budget*>(opaque);
    const size_t need = size + 16;   // the block's size is kept in front of it
    if (need < size || need > b->left) return nullptr;
    auto* p = static_cast<uint8_t*>(malloc(need));
    if (p == nullptr) return nullptr;
    b->left -= need;
    memcpy(p, &need, sizeof(need));
    return p + 16;
}

void budgetFree(void* opaque, void* address) {
    if (address == nullptr) return;
    auto* p = static_cast<uint8_t*>(address) - 16;
    size_t need = 0;
    memcpy(&need, p, sizeof(need));
    static_cast<Budget*>(opaque)->left += need;
    free(p);
}

struct Encoder {
    JxlEncoder* e;
    explicit Encoder(const JxlMemoryManager* mm) : e(JxlEncoderCreate(mm)) {}
    ~Encoder() { if (e) JxlEncoderDestroy(e); }
};

struct Decoder {
    JxlDecoder* d = JxlDecoderCreate(nullptr);
    ~Decoder() { if (d) JxlDecoderDestroy(d); }
};

// A malloc'd byte buffer that says when it can't grow (no abort).
struct Buf {
    uint8_t* p = nullptr;
    size_t size = 0;
    ~Buf() { free(p); }
    bool resize(size_t n) {
        if (n > kMaxBytes) return false;
        void* q = realloc(p, n == 0 ? 1 : n);
        if (q == nullptr) return false;
        p = static_cast<uint8_t*>(q);
        size = n;
        return true;
    }
};

bool ok(JxlEncoderStatus s, const char* what) {
    if (s == JXL_ENC_SUCCESS) return true;
    __android_log_print(ANDROID_LOG_ERROR, "rmjxl", "%s failed (%d)", what, static_cast<int>(s));
    return false;
}

bool fail(const char* what) {
    __android_log_print(ANDROID_LOG_ERROR, "rmjxl", "%s", what);
    return false;
}

// A Java byte[] of [n] bytes from [p], or null with no exception left pending.
jbyteArray toJava(JNIEnv* env, const uint8_t* p, size_t n) {
    jbyteArray a = env->NewByteArray(static_cast<jsize>(n));
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        fail("no memory for the result");
        return nullptr;
    }
    if (a != nullptr)
        env->SetByteArrayRegion(a, 0, static_cast<jsize>(n), reinterpret_cast<const jbyte*>(p));
    return a;
}
}  // namespace

extern "C" JNIEXPORT jbyteArray JNICALL
Java_app_reelmark_camera_rec_JxlNative_encodeRgba(JNIEnv* env, jclass, jbyteArray rgba, jint w, jint h,
                                                  jfloat distance, jint effort, jlong budgetBytes) {
    if (rgba == nullptr || w <= 0 || h <= 0 || budgetBytes <= 0) return nullptr;
    if (static_cast<long long>(w) * h > kMaxPixels) {
        fail("picture too large");
        return nullptr;
    }
    const jsize n = env->GetArrayLength(rgba);
    if (static_cast<long long>(n) != 4LL * w * h) return nullptr;
    // RGBA to RGB: the alpha of a frame grab is always opaque
    Buf rgb;
    if (!rgb.resize(static_cast<size_t>(w) * h * 3)) {
        fail("no memory for the picture");
        return nullptr;
    }
    {
        jbyte* p = env->GetByteArrayElements(rgba, nullptr);
        if (p == nullptr) {
            if (env->ExceptionCheck()) env->ExceptionClear();
            return nullptr;
        }
        for (size_t i = 0, o = 0; i < static_cast<size_t>(n); i += 4, o += 3) {
            rgb.p[o] = static_cast<uint8_t>(p[i]);
            rgb.p[o + 1] = static_cast<uint8_t>(p[i + 1]);
            rgb.p[o + 2] = static_cast<uint8_t>(p[i + 2]);
        }
        env->ReleaseByteArrayElements(rgba, p, JNI_ABORT);
    }
    Budget budget{static_cast<size_t>(budgetBytes)};   // outlives the encoder below
    JxlMemoryManager mm{&budget, budgetAlloc, budgetFree};
    Encoder enc(&mm);
    if (enc.e == nullptr) {
        fail("no encoder within the memory budget");
        return nullptr;
    }
    JxlBasicInfo info;
    JxlEncoderInitBasicInfo(&info);
    info.xsize = static_cast<uint32_t>(w);
    info.ysize = static_cast<uint32_t>(h);
    info.bits_per_sample = 8;
    info.num_color_channels = 3;
    info.uses_original_profile = JXL_FALSE;
    if (!ok(JxlEncoderSetBasicInfo(enc.e, &info), "basic info")) return nullptr;
    JxlColorEncoding ce;
    JxlColorEncodingSetToSRGB(&ce, JXL_FALSE);
    if (!ok(JxlEncoderSetColorEncoding(enc.e, &ce), "colour encoding")) return nullptr;
    JxlEncoderFrameSettings* fs = JxlEncoderFrameSettingsCreate(enc.e, nullptr);
    if (fs == nullptr) {   // (#192)
        fail("frame settings can't be made");
        return nullptr;
    }
    if (!ok(JxlEncoderSetFrameDistance(fs, distance), "distance")) return nullptr;
    if (!ok(JxlEncoderFrameSettingsSetOption(fs, JXL_ENC_FRAME_SETTING_EFFORT, effort), "effort")) return nullptr;
    JxlPixelFormat fmt = {3, JXL_TYPE_UINT8, JXL_NATIVE_ENDIAN, 0};
    if (!ok(JxlEncoderAddImageFrame(fs, &fmt, rgb.p, rgb.size), "frame")) return nullptr;
    JxlEncoderCloseInput(enc.e);
    Buf out;
    if (!out.resize(1 << 16)) return nullptr;
    uint8_t* next = out.p;
    size_t avail = out.size;
    JxlEncoderStatus s;
    while ((s = JxlEncoderProcessOutput(enc.e, &next, &avail)) == JXL_ENC_NEED_MORE_OUTPUT) {
        const size_t used = next - out.p;
        if (!out.resize(out.size * 2)) {
            fail("no memory for the file");
            return nullptr;
        }
        next = out.p + used;
        avail = out.size - used;
    }
    if (!ok(s, "encode")) return nullptr;
    return toJava(env, out.p, static_cast<size_t>(next - out.p));
}

// The self-test's check that a .jxl really holds the picture: decodes it to RGBA pixels (returned)
// and its width and height (into size[0], size[1]); null on any error.
extern "C" JNIEXPORT jbyteArray JNICALL
Java_app_reelmark_camera_rec_JxlNative_decodeRgba(JNIEnv* env, jclass, jbyteArray jxl, jintArray size) {
    if (jxl == nullptr || size == nullptr || env->GetArrayLength(size) < 2) return nullptr;
    const jsize n = env->GetArrayLength(jxl);
    Buf in;
    if (!in.resize(static_cast<size_t>(n))) return nullptr;
    env->GetByteArrayRegion(jxl, 0, n, reinterpret_cast<jbyte*>(in.p));
    Decoder dec;
    JxlDecoder* d = dec.d;
    if (d == nullptr) return nullptr;
    Buf px;
    JxlBasicInfo info = {};
    JxlPixelFormat fmt = {4, JXL_TYPE_UINT8, JXL_NATIVE_ENDIAN, 0};
    bool done = false;
    if (JxlDecoderSubscribeEvents(d, JXL_DEC_BASIC_INFO | JXL_DEC_FULL_IMAGE) == JXL_DEC_SUCCESS &&
        JxlDecoderSetInput(d, in.p, in.size) == JXL_DEC_SUCCESS) {
        JxlDecoderCloseInput(d);
        for (;;) {
            JxlDecoderStatus s = JxlDecoderProcessInput(d);
            if (s == JXL_DEC_BASIC_INFO) {
                if (JxlDecoderGetBasicInfo(d, &info) != JXL_DEC_SUCCESS) break;
                if (static_cast<long long>(info.xsize) * info.ysize > kMaxPixels) break;
            } else if (s == JXL_DEC_NEED_IMAGE_OUT_BUFFER) {
                size_t bytes = 0;
                if (JxlDecoderImageOutBufferSize(d, &fmt, &bytes) != JXL_DEC_SUCCESS) break;
                if (!px.resize(bytes)) break;
                if (JxlDecoderSetImageOutBuffer(d, &fmt, px.p, px.size) != JXL_DEC_SUCCESS) break;
            } else if (s == JXL_DEC_FULL_IMAGE) {
                continue;
            } else if (s == JXL_DEC_SUCCESS) {
                done = true;
                break;
            } else {
                break;
            }
        }
    }
    if (!done || px.p == nullptr || px.size == 0) return nullptr;
    jint wh[2] = {static_cast<jint>(info.xsize), static_cast<jint>(info.ysize)};
    env->SetIntArrayRegion(size, 0, 2, wh);
    return toJava(env, px.p, px.size);
}

# Reelmark's native part: libjxl's JPEG XL encoder (third_party/libjxl, vendored by
# tools/vendor_libjxl.py) and its JNI wrapper, built with ndk-build (no CMake, no network).
LOCAL_PATH := $(call my-dir)
JXL_REL := ../../../third_party/libjxl
JXL_ROOT := $(LOCAL_PATH)/$(JXL_REL)
include $(LOCAL_PATH)/sources.mk

include $(CLEAR_VARS)
LOCAL_MODULE := rmjxl
LOCAL_SRC_FILES := rmjxl.cc $(addprefix $(JXL_REL)/,$(JXL_SOURCES))
LOCAL_C_INCLUDES := $(JXL_ROOT) $(JXL_ROOT)/lib/include $(JXL_ROOT)/third_party/highway \
    $(JXL_ROOT)/third_party/brotli/c/include $(JXL_ROOT)/third_party/skcms
# upstream's default library set (JPEG transcoding and boxes on, as tested there; the linker drops
# what the encoder never calls), colour management by skcms, and highway's baseline SIMD target
# only (smaller and quicker to build; one code path per ABI)
# optimised for size (stills only: a slower encode never touches the preview or recording)
LOCAL_CFLAGS := -Os -flto=thin -DNDEBUG -DJXL_INTERNAL_LIBRARY_BUILD -DJXL_STATIC_DEFINE \
    -DJPEGXL_ENABLE_TRANSCODE_JPEG=1 -DJPEGXL_ENABLE_BOXES=1 -DJPEGXL_ENABLE_SKCMS=1 \
    -DHWY_COMPILE_ONLY_STATIC=1 -ffunction-sections -fdata-sections -fvisibility=hidden \
    -Wno-unused-parameter -Wno-sign-compare -Wno-psabi
LOCAL_CPPFLAGS := -std=c++17 -fno-exceptions -fno-rtti
LOCAL_LDFLAGS := -flto=thin -Wl,--gc-sections -Wl,--icf=all -Wl,-z,max-page-size=16384
LOCAL_LDLIBS := -llog
include $(BUILD_SHARED_LIBRARY)

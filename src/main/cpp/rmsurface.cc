// Reelmark's own (0.5.2): tags an encoder's input surface with a colour data space, so the
// encoder writes the colour tags the picture really has. Android's Java API can't set it, and an
// EGL window surface leaves it "unknown", so an encoder picks its own default: for a 4K picture
// that was BT.2020 primaries on an 8-bit BT.709 clip (real-phone run 3). Android NDK only.
#include <jni.h>
#include <android/data_space.h>
#include <android/native_window_jni.h>

extern "C" JNIEXPORT jint JNICALL
Java_app_reelmark_camera_rec_SurfaceTags_setDataSpace(JNIEnv* env, jclass, jobject surface, jint dataSpace) {
  ANativeWindow* w = ANativeWindow_fromSurface(env, surface);
  if (w == nullptr) return -1;
  int r = ANativeWindow_setBuffersDataSpace(w, dataSpace);
  ANativeWindow_release(w);
  return r;
}

extern "C" JNIEXPORT jint JNICALL
Java_app_reelmark_camera_rec_SurfaceTags_getDataSpace(JNIEnv* env, jclass, jobject surface) {
  ANativeWindow* w = ANativeWindow_fromSurface(env, surface);
  if (w == nullptr) return -1;
  int r = ANativeWindow_getBuffersDataSpace(w);
  ANativeWindow_release(w);
  return r;
}

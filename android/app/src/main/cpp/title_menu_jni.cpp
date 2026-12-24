/**
 * title_menu_jni.cpp - native side of the in-game settings menu (TitleMenu.java).
 *
 * The options live in the title pack's hooks (port/src/tb2_hooks.cpp). Weak
 * references: a game without a pack links, and the menu simply has no effect.
 */
#include <jni.h>

#include <cstdint>

extern "C" {
__attribute__((weak)) void tb2_set_option(int id, int value);
__attribute__((weak)) uint32_t tb2_frame_count();

JNIEXPORT void JNICALL Java_com_rexauto_port_TitleMenu_nativeSetOption(JNIEnv*, jclass, jint id,
                                                                       jint value) {
  if (tb2_set_option) tb2_set_option(id, value);
}

JNIEXPORT jint JNICALL Java_com_rexauto_port_TitleMenu_nativeFrameCount(JNIEnv*, jclass) {
  return tb2_frame_count ? static_cast<jint>(tb2_frame_count()) : 0;
}
}  // extern "C"

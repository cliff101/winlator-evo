#include <limits.h>
#include <stdint.h>
#include <sys/mman.h>
#include <sys/syscall.h>
#include <unistd.h>
#include <linux/futex.h>
#include <jni.h>

JNIEXPORT jlong JNICALL
Java_com_winlator_xserver_extensions_SyncExtension_mapShmFence(JNIEnv *env, jclass obj, jint fd) {
    int32_t *value = mmap(NULL, sizeof(int32_t), PROT_READ | PROT_WRITE, MAP_SHARED, fd, 0);
    return value != MAP_FAILED ? (jlong)value : 0;
}

JNIEXPORT void JNICALL
Java_com_winlator_xserver_extensions_SyncExtension_unmapShmFence(JNIEnv *env, jclass obj, jlong ptr) {
    munmap((void*)ptr, sizeof(int32_t));
}

JNIEXPORT void JNICALL
Java_com_winlator_xserver_extensions_SyncExtension_triggerShmFence(JNIEnv *env, jclass obj, jlong ptr) {
    int32_t *value = (int32_t*)ptr;
    if (__sync_val_compare_and_swap(value, 0, 1) != 0 && __sync_val_compare_and_swap(value, -1, 1) == -1) {
        syscall(SYS_futex, value, FUTEX_WAKE, INT_MAX, NULL, NULL, 0);
    }
}

JNIEXPORT void JNICALL
Java_com_winlator_xserver_extensions_SyncExtension_resetShmFence(JNIEnv *env, jclass obj, jlong ptr) {
    __sync_bool_compare_and_swap((int32_t*)ptr, 1, 0);
}

JNIEXPORT jboolean JNICALL
Java_com_winlator_xserver_extensions_SyncExtension_isShmFenceTriggered(JNIEnv *env, jclass obj, jlong ptr) {
    return __atomic_load_n((int32_t*)ptr, __ATOMIC_ACQUIRE) == 1;
}

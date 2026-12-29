/*
 * gt_coverhook — нативный хук для F515 G-Tweaks (твик «Убрать обложку»).
 * Инжектится в com.seres.media.listen через evo-inject (EvoDesk) или собирается
 * отдельно; в фоне выставляет alpha=0/1 корневым View окон-карточек 240x232
 * (штатная F515ProjectionCard), без изменения visibility и логики процесса.
 */
#include <jni.h>
#include <dlfcn.h>
#include <fcntl.h>
#include <pthread.h>
#include <stdio.h>
#include <string.h>
#include <time.h>
#include <unistd.h>

#define GT_DIR "/data/local/tmp/f515gtweaks/"
#define GT_CARD_W 240
#define GT_CARD_H 232

static void gt_log(const char *msg) {
    int fd = open(GT_DIR "cover.log", O_WRONLY | O_APPEND);
    if (fd >= 0) {
        write(fd, msg, strlen(msg));
        write(fd, "\n", 1);
        close(fd);
    }
}

static int gt_mode_on(void) {
    return access(GT_DIR "cover.on", F_OK) == 0;
}

static void gt_heartbeat(void) {
    int fd = open(GT_DIR "cover.hb", O_WRONLY);
    if (fd >= 0) {
        char b[16];
        struct timespec ts;
        clock_gettime(CLOCK_REALTIME, &ts);
        long long ms = (long long) ts.tv_sec * 1000LL + ts.tv_nsec / 1000000LL;
        int n = snprintf(b, sizeof(b), "%013lld", ms);
        if (n > 0) pwrite(fd, b, (size_t) n, 0);
        close(fd);
    }
}

static void gt_clear(JNIEnv *env) {
    if ((*env)->ExceptionCheck(env)) (*env)->ExceptionClear(env);
}

static void *gt_loop(void *arg) {
    (void) arg;
    void *nh = dlopen("/apex/com.android.art/lib64/libnativehelper.so", RTLD_NOW);
    if (!nh) nh = dlopen("/apex/com.android.art/lib/libnativehelper.so", RTLD_NOW);
    if (!nh) nh = dlopen("/apex/com.android.runtime/lib64/libnativehelper.so", RTLD_NOW);
    if (!nh) nh = dlopen("/apex/com.android.runtime/lib/libnativehelper.so", RTLD_NOW);
    if (!nh) nh = dlopen("/system/lib64/libnativehelper.so", RTLD_NOW);
    if (!nh) nh = dlopen("/system/lib/libnativehelper.so", RTLD_NOW);
    if (!nh) {
        gt_log("ERR no libnativehelper");
        return NULL;
    }
    jint (*get_vms)(JavaVM **, jsize, jsize *) =
        (jint (*)(JavaVM **, jsize, jsize *)) dlsym(nh, "JNI_GetCreatedJavaVMs");
    if (!get_vms) {
        gt_log("ERR no JNI_GetCreatedJavaVMs");
        return NULL;
    }
    JavaVM *vm = NULL;
    jsize nv = 0;
    if (get_vms(&vm, 1, &nv) != JNI_OK || !vm) {
        gt_log("ERR no JavaVM");
        return NULL;
    }
    JNIEnv *env = NULL;
    if ((*vm)->GetEnv(vm, (void **) &env, JNI_VERSION_1_6) != JNI_OK) {
        if ((*vm)->AttachCurrentThread(vm, &env, NULL) != JNI_OK || !env) {
            gt_log("ERR attach failed");
            return NULL;
        }
    }

    jclass wmg = (*env)->FindClass(env, "android/view/WindowManagerGlobal");
    jclass listCls = (*env)->FindClass(env, "java/util/ArrayList");
    jclass viewCls = (*env)->FindClass(env, "android/view/View");
    jclass lpCls = (*env)->FindClass(env, "android/view/WindowManager$LayoutParams");
    if (!wmg || !listCls || !viewCls || !lpCls) {
        gt_log("ERR FindClass failed");
        gt_clear(env);
        return NULL;
    }
    jmethodID getInstance = (*env)->GetStaticMethodID(env, wmg, "getInstance",
            "()Landroid/view/WindowManagerGlobal;");
    if (!getInstance || (*env)->ExceptionCheck(env)) { gt_clear(env); gt_log("ERR id getInstance"); return NULL; }
    jfieldID fViews = (*env)->GetFieldID(env, wmg, "mViews", "Ljava/util/ArrayList;");
    if (!fViews || (*env)->ExceptionCheck(env)) { gt_clear(env); gt_log("ERR id fViews"); return NULL; }
    jmethodID listSize = (*env)->GetMethodID(env, listCls, "size", "()I");
    if (!listSize || (*env)->ExceptionCheck(env)) { gt_clear(env); gt_log("ERR id listSize"); return NULL; }
    jmethodID listGet = (*env)->GetMethodID(env, listCls, "get", "(I)Ljava/lang/Object;");
    if (!listGet || (*env)->ExceptionCheck(env)) { gt_clear(env); gt_log("ERR id listGet"); return NULL; }
    jmethodID getLp = (*env)->GetMethodID(env, viewCls, "getLayoutParams",
            "()Landroid/view/ViewGroup$LayoutParams;");
    if (!getLp || (*env)->ExceptionCheck(env)) { gt_clear(env); gt_log("ERR id getLp"); return NULL; }
    jmethodID setAlpha = (*env)->GetMethodID(env, viewCls, "setAlpha", "(F)V");
    if (!setAlpha || (*env)->ExceptionCheck(env)) { gt_clear(env); gt_log("ERR id setAlpha"); return NULL; }
    jfieldID fW = (*env)->GetFieldID(env, lpCls, "width", "I");
    if (!fW || (*env)->ExceptionCheck(env)) { gt_clear(env); gt_log("ERR id fW"); return NULL; }
    jfieldID fH = (*env)->GetFieldID(env, lpCls, "height", "I");
    if (!fH || (*env)->ExceptionCheck(env)) { gt_clear(env); gt_log("ERR id fH"); return NULL; }
    gt_log("hook start");

    for (;;) {
        gt_heartbeat();
        int on = gt_mode_on();
        jobject inst = (*env)->CallStaticObjectMethod(env, wmg, getInstance);
        if ((*env)->ExceptionCheck(env) || !inst) {
            gt_clear(env);
            usleep(700000);
            continue;
        }
        jobject views = (*env)->GetObjectField(env, inst, fViews);
        if (!views || (*env)->ExceptionCheck(env)) {
            gt_clear(env);
            (*env)->DeleteLocalRef(env, inst);
            usleep(700000);
            continue;
        }
        jint sz = (*env)->CallIntMethod(env, views, listSize);
        if ((*env)->ExceptionCheck(env)) {
            gt_clear(env);
            sz = 0;
        }
        for (jint i = 0; i < sz; i++) {
            jobject v = (*env)->CallObjectMethod(env, views, listGet, i);
            if (!v) {
                gt_clear(env);
                continue;
            }
            jobject lp = (*env)->CallObjectMethod(env, v, getLp);
            if ((*env)->ExceptionCheck(env)) {
                gt_clear(env);
                lp = NULL;
            }
            if (lp) {
                jint w = (*env)->GetIntField(env, lp, fW);
                jint h = (*env)->GetIntField(env, lp, fH);
                if (!(*env)->ExceptionCheck(env) && w == GT_CARD_W && h == GT_CARD_H) {
                    (*env)->CallVoidMethod(env, v, setAlpha, on ? 0.0f : 1.0f);
                    gt_clear(env);
                }
                gt_clear(env);
                (*env)->DeleteLocalRef(env, lp);
            }
            (*env)->DeleteLocalRef(env, v);
        }
        (*env)->DeleteLocalRef(env, views);
        (*env)->DeleteLocalRef(env, inst);
        gt_clear(env);
        usleep(700000);
    }
    return NULL;
}

__attribute__((constructor)) static void gt_init(void) {
    pthread_t th;
    if (pthread_create(&th, NULL, gt_loop, NULL) == 0) {
        pthread_detach(th);
    } else {
        gt_log("ERR pthread_create");
    }
}

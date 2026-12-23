#include <android/bitmap.h>
#include <android/log.h>
#include <ass/ass.h>
#include <jni.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

#define LOG_TAG "PureAssJni"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)

typedef struct {
    ASS_Library *lib;
    ASS_Renderer *renderer;
    ASS_Track *track;
    int width;
    int height;
    int fontsConfigured;
} PureAssCtx;

static void ass_msg_cb(int level, const char *fmt, va_list args, void *data) {
    (void)data;
    if (level <= 2) {
        __android_log_vprint(ANDROID_LOG_WARN, LOG_TAG, fmt, args);
    }
}

static const char *pick_android_fallback_font(void) {
    static const char *candidates[] = {
        "/system/fonts/PICOSansSC-Regular.ttf",
        "/system/fonts/NotoSansCJK-Regular.ttc",
        "/system/fonts/NotoSansSC-Regular.otf",
        "/system/fonts/DroidSansFallback.ttf",
        "/system/fonts/Roboto-Regular.ttf",
        "/system/fonts/DroidSans.ttf",
        NULL
    };
    for (int i = 0; candidates[i] != NULL; i++) {
        if (access(candidates[i], R_OK) == 0) {
            return candidates[i];
        }
    }
    return NULL;
}

static void configure_fonts(PureAssCtx *ctx) {
    if (!ctx || !ctx->renderer) return;
    const char *fallback = pick_android_fallback_font();
    ass_set_fonts(ctx->renderer, fallback, "sans-serif", ASS_FONTPROVIDER_NONE, NULL, 0);
    ctx->fontsConfigured = 1;
}

static void reset_track(PureAssCtx *ctx) {
    if (ctx->track) {
        ass_free_track(ctx->track);
        ctx->track = NULL;
    }
}

JNIEXPORT jlong JNICALL
Java_dev_njzy_purevideo_player_AssNativeBridge_nativeCreate(
        JNIEnv *env, jclass clazz, jint width, jint height) {
    (void)env;
    (void)clazz;
    PureAssCtx *ctx = (PureAssCtx *)calloc(1, sizeof(PureAssCtx));
    if (!ctx) return 0;

    ctx->lib = ass_library_init();
    if (!ctx->lib) {
        free(ctx);
        return 0;
    }
    ass_set_message_cb(ctx->lib, ass_msg_cb, NULL);
    ass_set_extract_fonts(ctx->lib, 1);

    ctx->renderer = ass_renderer_init(ctx->lib);
    if (!ctx->renderer) {
        ass_library_done(ctx->lib);
        free(ctx);
        return 0;
    }

    int w = width > 0 ? width : 1920;
    int h = height > 0 ? height : 1080;
    ctx->width = w;
    ctx->height = h;
    ass_set_frame_size(ctx->renderer, w, h);
    ass_set_storage_size(ctx->renderer, w, h);
    ass_set_font_scale(ctx->renderer, 1.0);
    ass_set_use_margins(ctx->renderer, 0);
    configure_fonts(ctx);
    return (jlong)(intptr_t)ctx;
}

JNIEXPORT void JNICALL
Java_dev_njzy_purevideo_player_AssNativeBridge_nativeSetFrameSize(
        JNIEnv *env, jclass clazz, jlong handle, jint width, jint height) {
    (void)env;
    (void)clazz;
    PureAssCtx *ctx = (PureAssCtx *)(intptr_t)handle;
    if (!ctx || !ctx->renderer || width <= 0 || height <= 0) return;
    if (ctx->width == width && ctx->height == height) return;
    ctx->width = width;
    ctx->height = height;
    ass_set_frame_size(ctx->renderer, width, height);
    ass_set_storage_size(ctx->renderer, width, height);
}

JNIEXPORT void JNICALL
Java_dev_njzy_purevideo_player_AssNativeBridge_nativeAddFont(
        JNIEnv *env, jclass clazz, jlong handle, jstring jname, jbyteArray jdata) {
    (void)clazz;
    PureAssCtx *ctx = (PureAssCtx *)(intptr_t)handle;
    if (!ctx || !ctx->lib || !jname || !jdata) return;
    jsize len = (*env)->GetArrayLength(env, jdata);
    if (len <= 0) return;
    const char *name = (*env)->GetStringUTFChars(env, jname, NULL);
    jbyte *bytes = (*env)->GetByteArrayElements(env, jdata, NULL);
    if (name && bytes) {
        ass_add_font(ctx->lib, name, (const char *)bytes, (int)len);
        // Re-apply font table so newly added embedded fonts take effect immediately
        configure_fonts(ctx);
    }
    if (bytes) (*env)->ReleaseByteArrayElements(env, jdata, bytes, JNI_ABORT);
    if (name) (*env)->ReleaseStringUTFChars(env, jname, name);
}

JNIEXPORT jboolean JNICALL
Java_dev_njzy_purevideo_player_AssNativeBridge_nativeSetTrackHeader(
        JNIEnv *env, jclass clazz, jlong handle, jbyteArray jheader) {
    (void)clazz;
    PureAssCtx *ctx = (PureAssCtx *)(intptr_t)handle;
    if (!ctx || !ctx->lib || !jheader) return JNI_FALSE;
    jsize len = (*env)->GetArrayLength(env, jheader);
    if (len <= 0) return JNI_FALSE;
    reset_track(ctx);
    ctx->track = ass_new_track(ctx->lib);
    if (!ctx->track) return JNI_FALSE;
    jbyte *bytes = (*env)->GetByteArrayElements(env, jheader, NULL);
    if (!bytes) return JNI_FALSE;
    ass_process_codec_private(ctx->track, (char *)bytes, (int)len);
    (*env)->ReleaseByteArrayElements(env, jheader, bytes, JNI_ABORT);
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_dev_njzy_purevideo_player_AssNativeBridge_nativeFeedChunk(
        JNIEnv *env, jclass clazz, jlong handle, jbyteArray jdata, jlong startMs, jlong durationMs) {
    (void)clazz;
    PureAssCtx *ctx = (PureAssCtx *)(intptr_t)handle;
    if (!ctx || !ctx->track || !jdata) return;
    jsize len = (*env)->GetArrayLength(env, jdata);
    if (len <= 0) return;
    jbyte *bytes = (*env)->GetByteArrayElements(env, jdata, NULL);
    if (!bytes) return;
    ass_process_chunk(ctx->track, (char *)bytes, (int)len, (long long)startMs, (long long)durationMs);
    (*env)->ReleaseByteArrayElements(env, jdata, bytes, JNI_ABORT);
}

JNIEXPORT jboolean JNICALL
Java_dev_njzy_purevideo_player_AssNativeBridge_nativeLoadFullScript(
        JNIEnv *env, jclass clazz, jlong handle, jbyteArray jscript) {
    (void)clazz;
    PureAssCtx *ctx = (PureAssCtx *)(intptr_t)handle;
    if (!ctx || !ctx->lib || !jscript) return JNI_FALSE;
    jsize len = (*env)->GetArrayLength(env, jscript);
    if (len <= 0) return JNI_FALSE;
    reset_track(ctx);
    jbyte *bytes = (*env)->GetByteArrayElements(env, jscript, NULL);
    if (!bytes) return JNI_FALSE;
    ctx->track = ass_read_memory(ctx->lib, (char *)bytes, (size_t)len, "UTF-8");
    (*env)->ReleaseByteArrayElements(env, jscript, bytes, JNI_ABORT);
    return ctx->track != NULL ? JNI_TRUE : JNI_FALSE;
}

/**
 * Renders libass frame at `timeMs` into an Android ARGB_8888 Bitmap.
 * Returns:
 *   0 = unchanged since last render (caller keeps existing bitmap)
 *   1 = new non-empty subtitle frame drawn into bitmap
 *   2 = frame cleared (no active subtitle at this timestamp)
 *  -1 = error / uninitialized
 */
JNIEXPORT jint JNICALL
Java_dev_njzy_purevideo_player_AssNativeBridge_nativeRenderFrame(
        JNIEnv *env, jclass clazz, jlong handle, jlong timeMs, jobject bitmap, jboolean forceRedraw) {
    (void)clazz;
    PureAssCtx *ctx = (PureAssCtx *)(intptr_t)handle;
    if (!ctx || !ctx->renderer || !ctx->track || !bitmap) return -1;

    int detectChange = 0;
    ASS_Image *img = ass_render_frame(ctx->renderer, ctx->track, (long long)timeMs, &detectChange);
    if (!forceRedraw && detectChange == 0) {
        return 0;
    }

    AndroidBitmapInfo info;
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS) return -1;
    if (info.format != ANDROID_BITMAP_FORMAT_RGBA_8888) return -1;

    void *pixels = NULL;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS || !pixels) {
        return -1;
    }

    // Clear target bitmap to transparent black
    memset(pixels, 0, (size_t)info.stride * (size_t)info.height);
    if (!img) {
        AndroidBitmap_unlockPixels(env, bitmap);
        return 2;
    }

    uint8_t *dstBase = (uint8_t *)pixels;
    int bw = (int)info.width;
    int bh = (int)info.height;
    int stride = (int)info.stride;

    for (ASS_Image *cur = img; cur != NULL; cur = cur->next) {
        if (cur->w <= 0 || cur->h <= 0) continue;
        // ASS_Image->color is 0xRRGGBBAA where AA is inverted opacity (0 = opaque, 255 = transparent)
        uint32_t col = cur->color;
        uint32_t r = (col >> 24) & 0xFFu;
        uint32_t g = (col >> 16) & 0xFFu;
        uint32_t b = (col >> 8) & 0xFFu;
        uint32_t invA = col & 0xFFu;
        uint32_t baseAlpha = 255u - invA;
        if (baseAlpha == 0u) continue;

        int x0 = cur->dst_x;
        int y0 = cur->dst_y;
        int srcX0 = 0;
        int srcY0 = 0;
        int drawW = cur->w;
        int drawH = cur->h;
        if (x0 < 0) { srcX0 = -x0; drawW += x0; x0 = 0; }
        if (y0 < 0) { srcY0 = -y0; drawH += y0; y0 = 0; }
        if (x0 + drawW > bw) drawW = bw - x0;
        if (y0 + drawH > bh) drawH = bh - y0;
        if (drawW <= 0 || drawH <= 0) continue;

        for (int row = 0; row < drawH; row++) {
            const uint8_t *srcRow = cur->bitmap + (size_t)(srcY0 + row) * (size_t)cur->stride + srcX0;
            uint8_t *dstRow = dstBase + (size_t)(y0 + row) * (size_t)stride + (size_t)x0 * 4u;
            for (int colX = 0; colX < drawW; colX++) {
                uint32_t cov = srcRow[colX];
                if (cov == 0u) continue;
                // Effective source alpha in [0, 255]
                uint32_t sa = (cov * baseAlpha + 127u) / 255u;
                if (sa == 0u) continue;
                // Android ARGB_8888 stores premultiplied RGBA bytes (R, G, B, A) in little-endian memory
                uint32_t srP = (r * sa + 127u) / 255u;
                uint32_t sgP = (g * sa + 127u) / 255u;
                uint32_t sbP = (b * sa + 127u) / 255u;

                uint8_t *px = dstRow + (size_t)colX * 4u;
                if (sa == 255u) {
                    px[0] = (uint8_t)srP;
                    px[1] = (uint8_t)sgP;
                    px[2] = (uint8_t)sbP;
                    px[3] = 255u;
                } else {
                    uint32_t invSa = 255u - sa;
                    uint32_t dr = srP + ((uint32_t)px[0] * invSa + 127u) / 255u;
                    uint32_t dg = sgP + ((uint32_t)px[1] * invSa + 127u) / 255u;
                    uint32_t db = sbP + ((uint32_t)px[2] * invSa + 127u) / 255u;
                    uint32_t da = sa + ((uint32_t)px[3] * invSa + 127u) / 255u;
                    px[0] = (uint8_t)(dr > 255u ? 255u : dr);
                    px[1] = (uint8_t)(dg > 255u ? 255u : dg);
                    px[2] = (uint8_t)(db > 255u ? 255u : db);
                    px[3] = (uint8_t)(da > 255u ? 255u : da);
                }
            }
        }
    }

    AndroidBitmap_unlockPixels(env, bitmap);
    return 1;
}

JNIEXPORT void JNICALL
Java_dev_njzy_purevideo_player_AssNativeBridge_nativeDestroy(
        JNIEnv *env, jclass clazz, jlong handle) {
    (void)env;
    (void)clazz;
    PureAssCtx *ctx = (PureAssCtx *)(intptr_t)handle;
    if (!ctx) return;
    reset_track(ctx);
    if (ctx->renderer) ass_renderer_done(ctx->renderer);
    if (ctx->lib) ass_library_done(ctx->lib);
    free(ctx);
}

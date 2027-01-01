/* Spike window layer for iPadOS (throwaway). One headless Metal host, with the same calls the macOS shell
 * makes for a still: open, fonts, text measuring, present, readback and close. No window, no AppKit.
 * Each function forwards to the engine's own ui_metal_* code (pkg/ui/mac/metal_mac.m), as shell_mac.m does.
 * Not for a real app. Signatures follow shell_mac.m. */
#include <stdint.h>
#include <stddef.h>
#include <stdbool.h>
#include "ui_abi.h"

static UiMetal *g_metal;
static uint64_t g_host;

uint64_t blood_ui_open(uint64_t w, uint64_t h, const uint8_t *title, uint64_t title_len, uint64_t kind) {
    (void)title; (void)title_len; (void)kind;
    if (g_metal) return g_host;
    if (w == 0 || h == 0 || w > UINT32_MAX || h > UINT32_MAX) return 0;
    g_metal = ui_metal_create(NULL, (uint32_t)w, (uint32_t)h, 1.0f, true);
    if (!g_metal) return 0;
    g_host = 1;
    return g_host;
}

uint64_t blood_ui_close(uint64_t host) {
    if (!g_metal || host != g_host) return 0;
    ui_metal_destroy(g_metal);
    g_metal = NULL;
    g_host = 0;
    return 0;
}

uint64_t blood_ui_font(uint64_t host, uint64_t face, const uint8_t *spec, uint64_t spec_len, uint64_t weight) {
    if (!g_metal || host != g_host || face > 255u) return 0;
    bool ok = ui_metal_register_face(g_metal, (uint32_t)face, spec, spec_len, (uint32_t)(weight > 3u ? 3u : weight));
    return ok ? 1u : 0u;
}

float blood_ui_measure_text(uint64_t host, const uint8_t *text, uint64_t text_len, float size_pt, uint64_t weight,
                            const uint8_t *family, uint64_t family_len) {
    if (!g_metal || host != g_host || weight > UINT32_MAX) return 0.0f;
    float w = 0.0f;
    if (!family_len && ui_metal_measure_text_cached(g_metal, text, text_len, size_pt, (uint32_t)weight, &w)) return w;
    return ui_metal_measure_text(g_metal, text, text_len, size_pt, (uint32_t)weight, family, family_len);
}

uint64_t blood_ui_font_metrics(uint64_t host, float size_pt, uint64_t face, float *out, uint64_t out_cap) {
    if (!g_metal || host != g_host || !out || out_cap < 4u || face > UINT32_MAX) return 0;
    float m[4] = { 0 };
    if (!ui_metal_font_metrics(g_metal, size_pt, (uint32_t)face, m)) return 0;
    for (int i = 0; i < 4; i++) out[i] = m[i];
    return 4;
}

uint64_t blood_ui_present_frame(
    uint64_t host,
    const QuadInst *quads, uint64_t quad_count,
    const TriInst *tris, uint64_t tri_count,
    const IconRun *icons, uint64_t icon_count,
    const TextRun *runs, uint64_t run_count,
    const uint8_t *text_bytes, uint64_t text_len,
    const StrokeInst *strokes, uint64_t stroke_count,
    const ImageInst *images, uint64_t image_count,
    const ClipRect *clips, uint64_t clip_count,
    uint64_t flags,
    uint64_t sidebar_w_milli
) {
    if (!g_metal || host != g_host) return 0;
    uint32_t frame_flags = UI_METAL_FRAME_OFFSCREEN | UI_METAL_FRAME_SYNC;
    (void)flags;
    return ui_metal_render_frame(
        g_metal,
        quads, (uint32_t)(quad_count < UINT32_MAX ? quad_count : UINT32_MAX),
        tris, (uint32_t)(tri_count < UINT32_MAX ? tri_count : UINT32_MAX),
        icons, (uint32_t)(icon_count < UINT32_MAX ? icon_count : UINT32_MAX),
        runs, (uint32_t)(run_count < UINT32_MAX ? run_count : UINT32_MAX),
        text_bytes, text_len,
        strokes, (uint32_t)(stroke_count < UINT32_MAX ? stroke_count : UINT32_MAX),
        images, (uint32_t)(image_count < UINT32_MAX ? image_count : UINT32_MAX),
        clips, (uint32_t)(clip_count < UINT32_MAX ? clip_count : UINT32_MAX),
        (float)sidebar_w_milli / 256.0f,
        frame_flags
    );
}

uint64_t blood_ui_read_pixels(uint64_t host, uint8_t *dst, uint64_t dst_cap) {
    if (!g_metal || host != g_host) return 0;
    return ui_metal_read_pixels(g_metal, dst, dst_cap);
}

uint64_t blood_ui_gpu_fence(uint64_t host, uint64_t token) {
    if (!g_metal || host != g_host) return 0;
    return ui_metal_gpu_fence(g_metal, token);
}

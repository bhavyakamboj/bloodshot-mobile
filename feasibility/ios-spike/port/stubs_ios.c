/* Spike stubs (throwaway). The UI's macOS window shell (pkg/ui/mac/shell_mac.m) defines these two
 * functions, and it is AppKit-only, so the iPadOS spike links no-op versions instead. Effect: external
 * textures (video frames, image sources bound to a slot) and the post-pass hook do nothing on iPadOS.
 * Not for a real app. Signatures match vendor/ui/mac/ui_abi.h; the function-pointer type is erased. */
#include <stdint.h>

uint64_t blood_mac_set_external_texture(uint64_t host, uint64_t slot, uint64_t kind, uint64_t object, uint64_t flags) {
    (void)host; (void)slot; (void)kind; (void)object; (void)flags;
    return 0;
}

void blood_mac_set_post_pass(uint64_t host, void *fn, void *ctx) {
    (void)host; (void)fn; (void)ctx;
}

/* The Linux text code defines this (src/linux/project_type.h). The macOS text code does not, and a
 * one-frame still starts with no project fonts, so nothing needs resetting. Spike only. */
void bloodshot_project_fonts_reset(void) { }

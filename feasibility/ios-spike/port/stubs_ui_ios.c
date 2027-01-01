/* Spike stubs (throwaway). Every blood_ui_* window-host function that the macOS shell defines, with
 * a no-op body. Capability-gated methods return 0 because blood_ui_capabilities() reports no capabilities.
 * Nothing here opens a window or reads pixels, so a still that needs them will fail at run time, not link time.
 * Generated from pkg/ui/mac/shell_mac.m. Not for a real app. */
#include <stdint.h>
#include <stddef.h>

uint64_t blood_ui_a11y_announce() { return 0; }
uint64_t blood_ui_a11y_update() { return 0; }
uint64_t blood_ui_adopt() { return 0; }
uint64_t blood_ui_capabilities(void) { return 0; }
uint64_t blood_ui_clear_external_texture() { return 0; }
uint64_t blood_ui_clipboard_read() { return 0; }
uint64_t blood_ui_clipboard_write() { return 0; }
uint64_t blood_ui_close() { return 0; }
uint64_t blood_ui_display_at_pointer() { return 0; }
uint64_t blood_ui_evict_icon() { return 0; }
uint64_t blood_ui_field_offsets() { return 0; }
uint64_t blood_ui_font() { return 0; }
uint64_t blood_ui_font_features() { return 0; }
uint64_t blood_ui_font_metrics() { return 0; }
uint64_t blood_ui_gpu_fence() { return 0; }
uint64_t blood_ui_haptic() { return 0; }
uint64_t blood_ui_hide_to_app() { return 0; }
uint64_t blood_ui_image() { return 0; }
uint64_t blood_ui_image_release() { return 0; }
uint64_t blood_ui_ime_commit() { return 0; }
uint64_t blood_ui_ime_preedit() { return 0; }
int32_t blood_ui_launch_prev_pid() { return 0; }
float blood_ui_measure_text() { return 0.0f; }
uint64_t blood_ui_now_ns(void) { return 0; }
uint64_t blood_ui_open() { return 0; }
uint64_t blood_ui_panel_has_key_focus() { return 0; }
uint64_t blood_ui_panel_origin() { return 0; }
uint64_t blood_ui_poll() { return 0; }
uint64_t blood_ui_poll_live() { return 0; }
uint64_t blood_ui_post_event() { return 0; }
uint64_t blood_ui_present_frame() { return 0; }
uint64_t blood_ui_read_pixels() { return 0; }
uint64_t blood_ui_rearm_fd() { return 0; }
uint64_t blood_ui_register_hotkey() { return 0; }
uint64_t blood_ui_reload_shaders() { return 0; }
uint64_t blood_ui_screenshot() { return 0; }
uint64_t blood_ui_set_cursor() { return 0; }
uint64_t blood_ui_set_dock_icon_visible() { return 0; }
uint64_t blood_ui_set_glass() { return 0; }
uint64_t blood_ui_set_ime_cursor() { return 0; }
void blood_ui_set_logical_size() { }
uint64_t blood_ui_set_min_size() { return 0; }
uint64_t blood_ui_set_overlay_hits() { return 0; }
uint64_t blood_ui_set_panel_origin() { return 0; }
uint64_t blood_ui_set_screen_share_private() { return 0; }
uint64_t blood_ui_set_theme() { return 0; }
uint64_t blood_ui_set_title() { return 0; }
uint64_t blood_ui_set_ui_scale() { return 0; }
uint64_t blood_ui_set_visible() { return 0; }
uint64_t blood_ui_set_window_level() { return 0; }
uint64_t blood_ui_shader_reload_status() { return 0; }
uint64_t blood_ui_toggle_fullscreen() { return 0; }
float blood_ui_ui_scale() { return 0.0f; }
uint64_t blood_ui_unregister_hotkey() { return 0; }
uint64_t blood_ui_unwatch_fd() { return 0; }
uint64_t blood_ui_upload_external_pixels() { return 0; }
void blood_ui_wait() { }
uint64_t blood_ui_watch_fd() { return 0; }
uint64_t blood_ui_window_display() { return 0; }

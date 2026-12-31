#!/usr/bin/env python3
"""Spike port (throwaway): writes iPadOS-guarded copies of the 7 macOS-only sources.
usage: make-port.py UPSTREAM_SRC OUT_DIR
Each edit is guarded by TARGET_OS_OSX, so macOS keeps the original behaviour. iPadOS gets
a stub where the feature is macOS-only, or CoreText where it is only a font choice."""
import os, re, shutil, sys

src, out = sys.argv[1], sys.argv[2]
os.makedirs(out, exist_ok=True)
GUARD_IMPORT = ("#import <TargetConditionals.h>\n#if TARGET_OS_OSX\n#import <AppKit/AppKit.h>\n#endif")

def load(name):
    with open(os.path.join(src, "mac", name), encoding="utf-8") as f:
        return f.read()

def save(name, text):
    with open(os.path.join(out, name), "w", encoding="utf-8") as f:
        f.write(text)

def sub1(text, old, new, name):
    if text.count(old) != 1:
        sys.exit(f"{name}: expected 1 match, found {text.count(old)}: {old[:60]!r}")
    return text.replace(old, new)

# 1. pathtrace_pipeline_mac.m: a Metal device property that iOS lacks.
n = "pathtrace_pipeline_mac.m"; t = load(n)
t = sub1(t, "        if (@available(macOS 13.3,*)) device.shouldMaximizeConcurrentCompilation=YES;",
         "#if TARGET_OS_OSX\n        if (@available(macOS 13.3,*)) device.shouldMaximizeConcurrentCompilation=YES;\n#endif", n)
save(n, t)

# 2. avwriter_slots_mac.m: console session check is macOS-only; iPadOS treats the session as unlocked.
n = "avwriter_slots_mac.m"; t = load(n)
t = sub1(t, "    CFDictionaryRef raw = CGSessionCopyCurrentDictionary();",
         "#if !TARGET_OS_OSX\n    return 0uLL;\n#endif\n    CFDictionaryRef raw = CGSessionCopyCurrentDictionary();", n)
save(n, t)

# 3. avwriter_mac.m: the encoder specification key is macOS-only; iPadOS uses the default hardware encoder.
n = "avwriter_mac.m"; t = load(n)
t = sub1(t, "        if (encoder_spec) {\n            NSMutableDictionary *settings = [vsettings mutableCopy];\n            settings[AVVideoEncoderSpecificationKey] = encoder_spec;\n            vsettings = settings;\n        }",
         "#if TARGET_OS_OSX\n        if (encoder_spec) {\n            NSMutableDictionary *settings = [vsettings mutableCopy];\n            settings[AVVideoEncoderSpecificationKey] = encoder_spec;\n            vsettings = settings;\n        }\n#endif", n)
save(n, t)

# 4. project_os_mac.m and text_font_cache_mac.m: AppKit only for NSFont; iPadOS falls through to CoreText.
for n, var in (("project_os_mac.m", "mf"), ("text_font_cache_mac.m", "mono")):
    t = load(n)
    t = sub1(t, "#import <AppKit/AppKit.h>", GUARD_IMPORT, n)
    m = re.search(r"        @autoreleasepool \{\n            NSFont \*%s = [^\n]*\n            if \(%s\) base = \(__bridge_retained CTFontRef\)%s;\n        \}\n" % (var, var, var), t)
    if not m:
        sys.exit(f"{n}: NSFont block not found")
    t = t[:m.start()] + "#if TARGET_OS_OSX\n" + m.group(0) + "#endif\n" + t[m.end():]
    save(n, t)

# 5. viewer_mouse_mac.m: the whole file is an AppKit event monitor.
n = "viewer_mouse_mac.m"; t = load(n)
t = sub1(t, "#import <AppKit/AppKit.h>", GUARD_IMPORT, n)
t = t.rstrip("\n") + "\n#endif\n"
t = t.replace("#import <TargetConditionals.h>\n#if TARGET_OS_OSX\n#import <AppKit/AppKit.h>\n#endif",
              "#import <TargetConditionals.h>\n#if TARGET_OS_OSX\n#import <AppKit/AppKit.h>", 1)
save(n, t)

# 6. image_mac.m: the SF Symbol renderer is AppKit; iPadOS returns a clear error for it.
n = "image_mac.m"; t = load(n)
t = sub1(t, "#import <AppKit/AppKit.h>", GUARD_IMPORT, n)
lines = t.split("\n")
start = next(i for i, l in enumerate(lines) if l.startswith("BLOODSHOT_EXPORT uint64_t bloodshot_sfsymbol_open_slice("))
end = next(i for i in range(start, len(lines)) if lines[i] == "}")
body = lines[start:end + 1]
stub = ["#else",
        "BLOODSHOT_EXPORT uint64_t bloodshot_sfsymbol_open_slice(const uint8_t *name_ptr, uint64_t name_len,",
        "    const float *params_ptr, uint64_t params_len, uint64_t *meta_ptr, uint64_t meta_len) {",
        "    (void)name_ptr; (void)name_len; (void)params_ptr; (void)params_len; (void)meta_ptr; (void)meta_len;",
        "    bs_media_set_error(\"SF Symbols are not ported to iPadOS in this spike\");",
        "    return 0uLL;",
        "}",
        "#endif"]
lines = lines[:start] + ["#if TARGET_OS_OSX"] + body + stub + lines[end + 1:]
save(n, "\n".join(lines))
# 7. Shims for macOS-only constants, so the rest of the file still compiles for iPadOS.
SHIM_SESSION = ("#include <TargetConditionals.h>\n#if !TARGET_OS_OSX\n"
                "#define CGSessionCopyCurrentDictionary() ((CFDictionaryRef)NULL)\n"
                "#define kCGSessionOnConsoleKey CFSTR(\"kCGSessionOnConsoleKey\")\n"
                "#define kCGSessionLoginDoneKey CFSTR(\"kCGSessionLoginDoneKey\")\n#endif\n")
# The SDK declares this constant on iOS as unavailable, so a macro with the same name clashes with it.
# Use a separate name instead, and only at the one use site.
SHIM_FONT = ("#include <TargetConditionals.h>\n#if TARGET_OS_OSX\n"
             "#define BS_FONT_DISALLOW_KEY kCTFontCollectionDisallowAutoActivationOption\n#else\n"
             "#define BS_FONT_DISALLOW_KEY CFSTR(\"kCTFontCollectionDisallowAutoActivationOption\")\n#endif\n")
def load_out(name):  # shims go on top of the edits already written, not on a fresh copy
    with open(os.path.join(out, name), encoding="utf-8") as f:
        return f.read()
n = "avwriter_slots_mac.m"; save(n, SHIM_SESSION + load_out(n))
n = "project_os_mac.m"; t = load_out(n); t = sub1(t, "kCTFontCollectionDisallowAutoActivationOption };", "BS_FONT_DISALLOW_KEY };", n); save(n, SHIM_FONT + t)
print("ok:", out)

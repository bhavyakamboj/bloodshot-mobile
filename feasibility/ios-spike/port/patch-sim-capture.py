# Spike patch (throwaway), simulator builds only. The iOS simulator refuses a linear texture over a shared
# buffer, so the RGB48 capture shades into a private texture and blits it into the shared buffer. On a real
# device and on macOS the original path is kept (TARGET_OS_SIMULATOR is 0 there). Run on mac/avwriter_capture_mac.m.
import sys
p = sys.argv[1]
s = open(p).read()

def once(old, new):
    global s
    if s.count(old) != 1:
        print("anchor not found once: " + old[:60].replace("\n", " | "), file=sys.stderr)
        sys.exit(1)
    s = s.replace(old, new)

once("static bool rgb_alloc(RgbCapture *c, uint32_t w, uint32_t h) {",
     "#include <TargetConditionals.h>\nstatic bool rgb_alloc(RgbCapture *c, uint32_t w, uint32_t h) {")

once("    c->signal = [c->pixels newTextureWithDescriptor:td offset:0 bytesPerRow:c->stride];\n    return c->signal != nil;",
     "#if TARGET_OS_SIMULATOR\n"
     "    td.storageMode = MTLStorageModePrivate;\n"
     "    c->signal = [bs_metal_device() newTextureWithDescriptor:td];\n"
     "#else\n"
     "    c->signal = [c->pixels newTextureWithDescriptor:td offset:0 bytesPerRow:c->stride];\n"
     "#endif\n"
     "    return c->signal != nil;")

once('        if (bs_metal_finish(cb,"RGB48 grade",err,sizeof(err))) return true;',
     '        if (bs_metal_finish(cb,"RGB48 grade",err,sizeof(err))) {\n'
     '#if TARGET_OS_SIMULATOR\n'
     '            id<MTLCommandBuffer> bl = [bs_metal_queue() commandBuffer];\n'
     '            id<MTLBlitCommandEncoder> be = [bl blitCommandEncoder];\n'
     '            [be copyFromTexture:c->signal sourceSlice:0 sourceLevel:0 sourceOrigin:MTLOriginMake(0,0,0)\n'
     '                     sourceSize:MTLSizeMake(c->signal.width, c->signal.height, 1) toBuffer:c->pixels\n'
     '              destinationOffset:0 destinationBytesPerRow:c->stride\n'
     '            destinationBytesPerImage:c->stride*c->signal.height];\n'
     '            [be endEncoding];\n'
     '            if (!bs_metal_finish(bl,"RGB48 readback",err,sizeof(err))) { bs_av_set_error(err); return false; }\n'
     '#endif\n'
     '            return true;\n'
     '        }')

open(p, "w").write(s)
print("patched " + p)

// F3: does Apple's hardware H.264 encoder work from a small program? Mac CLI test (VideoToolbox).
// Encodes 120 synthetic 1280x720 frames and reports whether the hardware encoder was used.
#include <stdio.h>
#include <string.h>
#include <CoreFoundation/CoreFoundation.h>
#include <CoreVideo/CoreVideo.h>
#include <VideoToolbox/VideoToolbox.h>

static int output_count = 0;
static int output_bytes = 0;

static void on_output(void *ref, void *frame_ref, OSStatus status, VTEncodeInfoFlags flags, CMSampleBufferRef sample) {
    (void)ref; (void)frame_ref; (void)flags;
    if (status != noErr || !sample) { fprintf(stderr, "frame error %d\n", (int)status); return; }
    output_count++;
    CMBlockBufferRef block = CMSampleBufferGetDataBuffer(sample);
    if (block) output_bytes += (int)CMBlockBufferGetDataLength(block);
}

int main(void) {
    const int w = 1280, h = 720, frames = 120;
    VTCompressionSessionRef session = NULL;
    CFMutableDictionaryRef spec = CFDictionaryCreateMutable(NULL, 0, &kCFTypeDictionaryKeyCallBacks, &kCFTypeDictionaryValueCallBacks);
    CFDictionarySetValue(spec, kVTVideoEncoderSpecification_EnableHardwareAcceleratedVideoEncoder, kCFBooleanTrue);
    OSStatus st = VTCompressionSessionCreate(NULL, w, h, kCMVideoCodecType_H264, spec, NULL, NULL, on_output, NULL, &session);
    if (st != noErr || !session) { printf("RESULT: FAIL create session (%d)\n", (int)st); return 1; }

    CFBooleanRef hw = NULL;
    if (VTSessionCopyProperty(session, kVTCompressionPropertyKey_UsingHardwareAcceleratedVideoEncoder, NULL, &hw) == noErr && hw) {
        printf("hardware encoder in use: %s\n", hw == kCFBooleanTrue ? "yes" : "no");
        CFRelease(hw);
    } else {
        printf("hardware encoder in use: unknown (property not readable)\n");
    }
    VTSessionSetProperty(session, kVTCompressionPropertyKey_RealTime, kCFBooleanTrue);

    for (int i = 0; i < frames; i++) {
        CVPixelBufferRef pb = NULL;
        CVPixelBufferCreate(NULL, w, h, kCVPixelFormatType_32BGRA, NULL, &pb);
        CVPixelBufferLockBaseAddress(pb, 0);
        unsigned char *base = CVPixelBufferGetBaseAddress(pb);
        size_t stride = CVPixelBufferGetBytesPerRow(pb);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            unsigned char *p = base + y * stride + x * 4;
            p[0] = (unsigned char)(x + i); p[1] = (unsigned char)(y); p[2] = (unsigned char)(i * 2); p[3] = 255;
        }
        CVPixelBufferUnlockBaseAddress(pb, 0);
        CMTime pts = CMTimeMake(i, 24);
        VTCompressionSessionEncodeFrame(session, pb, pts, kCMTimeInvalid, NULL, NULL, NULL);
        CVPixelBufferRelease(pb);
    }
    VTCompressionSessionCompleteFrames(session, kCMTimeInvalid);
    VTCompressionSessionInvalidate(session);
    CFRelease(session);
    printf("encoded frames: %d of %d, total bytes: %d\n", output_count, frames, output_bytes);
    printf(output_count == frames && output_bytes > 0 ? "RESULT: PASS\n" : "RESULT: FAIL (frame count mismatch)\n");
    return output_count == frames ? 0 : 1;
}

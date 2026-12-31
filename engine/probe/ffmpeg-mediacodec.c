/* M0 probe only: runs FFmpeg with the software H.264/HEVC encoder swapped for the phone's hardware
   one, so hardware encoding can be measured before the engine gets a real MediaCodec option (T008).
   REAL_FFMPEG names the FFmpeg program to start. Everything that isn't x264/x265 passes through. */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

int main(int argc, char **argv) {
    const char *real = getenv("REAL_FFMPEG");
    if (!real || !*real) { fputs("ffmpeg-mediacodec: REAL_FFMPEG is not set\n", stderr); return 127; }
    int swap = 0;
    for (int i = 1; i + 1 < argc; i++)
        if (!strcmp(argv[i], "-c:v") && (!strcmp(argv[i + 1], "libx264") || !strcmp(argv[i + 1], "libx265"))) swap = 1;
    char **out = calloc((size_t)argc + 16, sizeof *out);
    if (!out) return 127;
    int n = 0;
    out[n++] = (char *)real;
    for (int i = 1; i < argc; i++) {
        if (swap && i + 1 < argc) {
            if (!strcmp(argv[i], "-crf") || !strcmp(argv[i], "-preset") || !strcmp(argv[i], "-profile:v") ||
                !strcmp(argv[i], "-x264-params") || !strcmp(argv[i], "-x265-params")) { i++; continue; }
            if (!strcmp(argv[i], "-pix_fmt") && !strcmp(argv[i + 1], "yuv420p")) {
                out[n++] = argv[i++]; out[n++] = (char *)"nv12"; continue;
            }
            if (!strcmp(argv[i], "-c:v") && !strncmp(argv[i + 1], "libx26", 6)) {
                int hevc = !strcmp(argv[++i], "libx265");
                out[n++] = (char *)"-c:v"; out[n++] = (char *)(hevc ? "hevc_mediacodec" : "h264_mediacodec");
                out[n++] = (char *)"-b:v"; out[n++] = (char *)"16M";
                out[n++] = (char *)"-g"; out[n++] = (char *)"24";
                continue;
            }
        }
        out[n++] = argv[i];
    }
    out[n] = NULL;
    execv(real, out);
    perror("ffmpeg-mediacodec: cannot start FFmpeg");
    return 127;
}

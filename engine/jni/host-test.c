// Loads the engine as a library and runs it in this process, the way the app does.
// usage: host-test OUT TOOL [--times N] [ARGS...]
#include <dlfcn.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
int main(int argc, char **argv) {
    if (argc < 3) return 64;
    void *h = dlopen("libbloodshot_jni.so", RTLD_NOW | RTLD_LOCAL);
    if (!h) { fprintf(stderr, "%s\n", dlerror()); return 1; }
    int (*run)(int, const char *const *, int, const char *) = (int (*)(int, const char *const *, int, const char *))dlsym(h, "bs_run");
    if (!run) { fprintf(stderr, "%s\n", dlerror()); return 1; }
    const char *sock = getenv("BLOODSHOT_RENDER_SOCKET");  // set: draw in this process too
    int (*serve)(const char *) = (int (*)(const char *))dlsym(h, "bs_serve");
    if (sock && (!serve || !serve(sock))) { fputs("cannot serve drawing requests\n", stderr); return 1; }
    int at = 3, times = 1, rc = 0;
    if (argc > 4 && !strcmp(argv[3], "--times")) { times = atoi(argv[4]); at = 5; }
    for (int i = 0; i < times && rc == 0; i++) {
        rc = run(atoi(argv[2]), (const char *const *)argv + at, argc - at, argv[1]);
        printf("in-process run %d: exit %d\n", i + 1, rc);
    }
    return rc;
}

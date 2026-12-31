// T007: runs the timeline tool and renderer inside an Android app's own process.
// Kotlin side: package studio.bloodshot.engine; object Engine { external fun run(tool: Int, args: Array<String>, out: String): Int }
// tool 0 is the timeline tool, 1 is the renderer. What they print goes to the file `out`.
// Set PATH, TMPDIR and BLOODSHOT_PROJECT_RENDER with android.system.Os.setenv first.
#include <fcntl.h>
#include <jni.h>
#include <pthread.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
#include "bloodshot_android.h"

static pthread_mutex_t one = PTHREAD_MUTEX_INITIALIZER;  // stdout belongs to the whole process

int bs_run(int tool, const char *const *argv, int argc, const char *out) {
    size_t n = 0;
    for (int i = 0; i < argc; i++) {
        if (strchr(argv[i], '\n')) return 64;  // newlines separate the words
        n += strlen(argv[i]) + 1;
    }
    char *raw = malloc(n + 1), *p = raw;
    if (!raw) return 71;
    for (int i = 0; i < argc; i++) {
        size_t k = strlen(argv[i]);
        if (i) *p++ = '\n';
        memcpy(p, argv[i], k);
        p += k;
    }
    int fd = open(out, O_WRONLY | O_CREAT | O_TRUNC | O_CLOEXEC, 0600);
    if (fd < 0) { free(raw); return 73; }
    pthread_mutex_lock(&one);
    int old1 = fcntl(1, F_DUPFD_CLOEXEC, 3), old2 = fcntl(2, F_DUPFD_CLOEXEC, 3);
    dup2(fd, 1);
    dup2(fd, 2);
    size_t len = (size_t)(p - raw);
    int rc = tool ? bloodshot_render_run((const uint8_t *)raw, len) : bloodshot_project_run((const uint8_t *)raw, len);
    if (blood_last_trap_code() != 0) {  // a trap returns 0, which must not look like success
        const char *m = blood_last_trap_msg();
        if (m) (void)!write(2, m, strlen(m));
        rc = 70;
    }
    if (old1 >= 0) { dup2(old1, 1); close(old1); }
    if (old2 >= 0) { dup2(old2, 2); close(old2); }
    pthread_mutex_unlock(&one);
    close(fd);
    free(raw);
    return rc;
}

JNIEXPORT jint JNICALL Java_studio_bloodshot_engine_Engine_run(JNIEnv *env, jobject self, jint tool, jobjectArray args, jstring out) {
    (void)self;
    jsize n = (*env)->GetArrayLength(env, args);
    const char **argv = calloc((size_t)n + 1, sizeof *argv);
    if (!argv) return 71;
    int rc = 71, got = 0;
    const char *o = (*env)->GetStringUTFChars(env, out, NULL);
    for (; o && got < n; got++) {
        jstring s = (*env)->GetObjectArrayElement(env, args, got);
        if (!s || !(argv[got] = (*env)->GetStringUTFChars(env, s, NULL))) break;
    }
    if (o && got == n) rc = bs_run(tool, argv, (int)n, o);
    for (int i = 0; i < got; i++) (*env)->ReleaseStringUTFChars(env, (*env)->GetObjectArrayElement(env, args, i), argv[i]);
    if (o) (*env)->ReleaseStringUTFChars(env, out, o);
    free(argv);
    return rc;
}

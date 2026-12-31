// T007: runs the timeline tool and renderer inside an Android app's own process.
// Kotlin side: package studio.bloodshot.engine; object Native {
//   external fun run(tool: Int, args: Array<String>, out: String): Int   // 0 timeline tool, 1 renderer
//   external fun serve(name: String): Boolean
//   external fun setenv(name: String, value: String) }
// What a run prints goes to the file `out`. Set PATH, TMPDIR and BLOODSHOT_PROJECT_RENDER with
// setenv first. (An Intel emulator gives ARM code its own environment, which Os.setenv doesn't reach.)
// The timeline tool starts its renderer as a program; point it at
// render-client and call serve(BLOODSHOT_RENDER_SOCKET) to draw in this process instead. FFmpeg
// still runs as a program of its own.
#ifndef _GNU_SOURCE
#define _GNU_SOURCE  // pipe2
#endif
#include <fcntl.h>
#include <jni.h>
#include <pthread.h>
#include <stddef.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <sys/un.h>
#include <unistd.h>
#include "bloodshot_android.h"

static pthread_mutex_t one = PTHREAD_MUTEX_INITIALIZER;  // stdout belongs to the whole process

typedef struct { int tool; const char *raw; size_t len; int out, err, rc, done; } Job;

// Runs one tool with stdout and stderr sent elsewhere. While the timeline tool waits for its
// renderer it prints nothing, so the renderer may borrow them.
static void job(Job *j) {
    int old1 = fcntl(1, F_DUPFD_CLOEXEC, 3), old2 = fcntl(2, F_DUPFD_CLOEXEC, 3);
    dup2(j->out, 1);
    dup2(j->err, 2);
    j->rc = j->tool ? bloodshot_render_run((const uint8_t *)j->raw, j->len) : bloodshot_project_run((const uint8_t *)j->raw, j->len);
    if (blood_last_trap_code() != 0) {  // a trap returns 0, which must not look like success
        const char *m = blood_last_trap_msg();
        if (m) (void)!write(2, m, strlen(m));
        j->rc = 70;
    }
    if (old1 >= 0) { dup2(old1, 1); close(old1); } else close(1);
    if (old2 >= 0) { dup2(old2, 2); close(old2); } else close(2);
}

// The engine keeps its graphics device, shaders and fonts per thread and never frees them, because
// its programs draw one film and end. So each tool gets one thread for good, and reuses them: a new
// thread for every film would leave about 140 MB behind each time. App threads also have small stacks.
typedef struct { pthread_mutex_t lock, turn; pthread_cond_t change; Job *next; int started; } Worker;
static Worker workers[2] = {{PTHREAD_MUTEX_INITIALIZER, PTHREAD_MUTEX_INITIALIZER, PTHREAD_COND_INITIALIZER, NULL, 0},
                            {PTHREAD_MUTEX_INITIALIZER, PTHREAD_MUTEX_INITIALIZER, PTHREAD_COND_INITIALIZER, NULL, 0}};

static void *work(void *p) {
    Worker *w = p;
    pthread_mutex_lock(&w->lock);
    for (;;) {
        while (!w->next) pthread_cond_wait(&w->change, &w->lock);
        Job *j = w->next;
        pthread_mutex_unlock(&w->lock);
        job(j);
        pthread_mutex_lock(&w->lock);
        w->next = NULL;
        j->done = 1;
        pthread_cond_broadcast(&w->change);
    }
}

static int run_job(Job *j) {
    Worker *w = &workers[j->tool ? 1 : 0];
    pthread_mutex_lock(&w->turn);
    pthread_mutex_lock(&w->lock);
    if (!w->started) {
        pthread_attr_t a;
        pthread_t t;
        pthread_attr_init(&a);
        pthread_attr_setstacksize(&a, 64u << 20);
        pthread_attr_setdetachstate(&a, PTHREAD_CREATE_DETACHED);
        w->started = pthread_create(&t, &a, work, w) == 0;
        pthread_attr_destroy(&a);
    }
    j->rc = 71;
    if (w->started) {
        j->done = 0;
        w->next = j;
        pthread_cond_broadcast(&w->change);
        while (!j->done) pthread_cond_wait(&w->change, &w->lock);
    }
    pthread_mutex_unlock(&w->lock);
    pthread_mutex_unlock(&w->turn);
    return j->rc;
}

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
    int fd = open(out, O_WRONLY | O_CREAT | O_TRUNC | O_APPEND | O_CLOEXEC, 0600);
    if (fd < 0) { free(raw); return 73; }
    Job j = {tool, raw, (size_t)(p - raw), fd, fd, 0, 0};
    pthread_mutex_lock(&one);
    const char *cwd = getenv("BLOODSHOT_CWD");  // an app can't set its working folder from Kotlin
    if (cwd && chdir(cwd) != 0) { pthread_mutex_unlock(&one); close(fd); free(raw); return 73; }
    int rc = run_job(&j);
    pthread_mutex_unlock(&one);
    close(fd);
    free(raw);
    return rc;
}

// The timeline tool keeps what its renderer says until the film is done, so progress would arrive too late.
// With BLOODSHOT_RENDER_LOG set, the renderer's messages also go straight into that file.
typedef struct { int from, to, log; } Tee;
static void *pass_on(void *p) {
    Tee *t = p;
    char b[4096];
    ssize_t n;
    while ((n = read(t->from, b, sizeof b)) > 0) {
        (void)!write(t->log, b, (size_t)n);
        for (ssize_t i = 0, k; i < n; i += k)
            if ((k = write(t->to, b + i, (size_t)(n - i))) <= 0) break;
    }
    return NULL;
}

static int32_t draw(char *raw, size_t len, int out, int err) {
    const char *path = getenv("BLOODSHOT_RENDER_LOG");
    Tee t = {-1, err, path && *path ? open(path, O_WRONLY | O_CREAT | O_TRUNC | O_CLOEXEC, 0600) : -1};
    int p[2] = {-1, -1};
    pthread_t reader;
    int teed = t.log >= 0 && pipe2(p, O_CLOEXEC) == 0;
    if (teed) {
        t.from = p[0];
        teed = pthread_create(&reader, NULL, pass_on, &t) == 0;
    }
    Job j = {1, raw, len, out, teed ? p[1] : err, 0, 0};
    int32_t rc = run_job(&j);
    if (p[1] >= 0) close(p[1]);  // the reader stops once everything is passed on
    if (teed) pthread_join(reader, NULL);
    if (p[0] >= 0) close(p[0]);
    if (t.log >= 0) close(t.log);
    return rc;
}

static void *serve(void *arg) {
    int s = (int)(intptr_t)arg;
    for (;;) {
        int c = accept4(s, NULL, NULL, SOCK_CLOEXEC);
        if (c < 0) continue;
        struct ucred who = {0};
        socklen_t wl = sizeof who;
        char buf[16384];
        union { struct cmsghdr h; char b[CMSG_SPACE(2 * sizeof(int))]; } cm;
        struct iovec v = {buf, sizeof buf};
        struct msghdr m = {.msg_iov = &v, .msg_iovlen = 1, .msg_control = cm.b, .msg_controllen = sizeof cm.b};
        // Only this app's own programs may ask.
        if (getsockopt(c, SOL_SOCKET, SO_PEERCRED, &who, &wl) == 0 && who.uid == getuid()) {
            ssize_t n = recvmsg(c, &m, MSG_CMSG_CLOEXEC);
            struct cmsghdr *h = n > 0 ? CMSG_FIRSTHDR(&m) : NULL;
            if (h && h->cmsg_type == SCM_RIGHTS && h->cmsg_len == CMSG_LEN(2 * sizeof(int))) {
                int fds[2];
                memcpy(fds, CMSG_DATA(h), sizeof fds);
                int32_t rc = draw(buf, (size_t)n, fds[0], fds[1]);
                close(fds[0]);
                close(fds[1]);
                (void)!send(c, &rc, sizeof rc, MSG_NOSIGNAL);
            }
        }
        close(c);
    }
    return NULL;
}

int bs_serve(const char *name) {
    struct sockaddr_un a = {.sun_family = AF_UNIX};
    size_t k = strlen(name);
    if (k == 0 || k > sizeof a.sun_path - 2) return 0;
    memcpy(a.sun_path + 1, name, k);
    int s = socket(AF_UNIX, SOCK_SEQPACKET | SOCK_CLOEXEC, 0);
    pthread_t t;
    if (s < 0) return 0;
    if (bind(s, (struct sockaddr *)&a, (socklen_t)(offsetof(struct sockaddr_un, sun_path) + 1 + k)) != 0 || listen(s, 4) != 0 ||
        pthread_create(&t, NULL, serve, (void *)(intptr_t)s) != 0) { close(s); return 0; }
    pthread_detach(t);
    return 1;
}

JNIEXPORT jboolean JNICALL Java_studio_bloodshot_engine_Native_serve(JNIEnv *env, jobject self, jstring name) {
    (void)self;
    const char *n = (*env)->GetStringUTFChars(env, name, NULL);
    if (!n) return JNI_FALSE;
    int ok = bs_serve(n);
    (*env)->ReleaseStringUTFChars(env, name, n);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL Java_studio_bloodshot_engine_Native_setenv(JNIEnv *env, jobject self, jstring name, jstring value) {
    (void)self;
    const char *n = (*env)->GetStringUTFChars(env, name, NULL), *v = n ? (*env)->GetStringUTFChars(env, value, NULL) : NULL;
    if (v) setenv(n, v, 1);
    if (v) (*env)->ReleaseStringUTFChars(env, value, v);
    if (n) (*env)->ReleaseStringUTFChars(env, name, n);
}

JNIEXPORT jint JNICALL Java_studio_bloodshot_engine_Native_run(JNIEnv *env, jobject self, jint tool, jobjectArray args, jstring out) {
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

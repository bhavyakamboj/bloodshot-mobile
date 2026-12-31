// The timeline tool starts its renderer as a program. This tiny program stands in for it: it hands
// the request and its own output to the app that started it, which draws in its own process, then
// waits and passes on the exit code. BLOODSHOT_RENDER_SOCKET names the app's socket.
#include <stddef.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <sys/un.h>
#include <unistd.h>

int main(int argc, char **argv) {
    const char *name = getenv("BLOODSHOT_RENDER_SOCKET");
    struct sockaddr_un a = {.sun_family = AF_UNIX};
    if (!name || !*name || strlen(name) > sizeof a.sun_path - 2) { fputs("render-client: no app to draw in\n", stderr); return 71; }
    memcpy(a.sun_path + 1, name, strlen(name));  // abstract: no file to clean up
    int s = socket(AF_UNIX, SOCK_SEQPACKET | SOCK_CLOEXEC, 0);
    if (s < 0 || connect(s, (struct sockaddr *)&a, (socklen_t)(offsetof(struct sockaddr_un, sun_path) + 1 + strlen(name))) != 0) {
        perror("render-client: cannot reach the app"); return 71;
    }
    char buf[16384]; size_t n = 0;
    for (int i = 1; i < argc; i++) {
        size_t k = strlen(argv[i]);
        if (n + k + 1 > sizeof buf || strchr(argv[i], '\n')) { fputs("render-client: unusable arguments\n", stderr); return 64; }
        if (i > 1) buf[n++] = '\n';
        memcpy(buf + n, argv[i], k); n += k;
    }
    union { struct cmsghdr h; char b[CMSG_SPACE(2 * sizeof(int))]; } c = {0};
    struct iovec v = {buf, n};
    struct msghdr m = {.msg_iov = &v, .msg_iovlen = 1, .msg_control = c.b, .msg_controllen = sizeof c.b};
    struct cmsghdr *h = CMSG_FIRSTHDR(&m);
    h->cmsg_level = SOL_SOCKET; h->cmsg_type = SCM_RIGHTS; h->cmsg_len = CMSG_LEN(2 * sizeof(int));
    int fds[2] = {1, 2}; memcpy(CMSG_DATA(h), fds, sizeof fds);
    if (n == 0 || sendmsg(s, &m, MSG_NOSIGNAL) != (ssize_t)n) { perror("render-client: cannot send"); return 71; }
    int32_t rc = 0;
    if (recv(s, &rc, sizeof rc, 0) != sizeof rc) { fputs("render-client: the app stopped while drawing\n", stderr); return 70; }
    return rc;
}

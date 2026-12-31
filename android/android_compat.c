/* Android/bionic API-28 compatibility shims for Bloodshot. */
#define _GNU_SOURCE
#include "android_compat.h"
#include <errno.h>
#include <stdio.h>
#include <sys/syscall.h>
#include <unistd.h>

#if __ANDROID_API__ < 30
int renameat2(int olddirfd, const char *oldpath, int newdirfd, const char *newpath,
              unsigned int flags) {
#ifdef __NR_renameat2
    return (int)syscall(__NR_renameat2, olddirfd, oldpath, newdirfd, newpath, flags);
#else
    (void)olddirfd; (void)oldpath; (void)newdirfd; (void)newpath; (void)flags;
    errno = ENOSYS;
    return -1;
#endif
}
#endif

#if __ANDROID_API__ < 34
/* bionic gained copy_file_range in API 34. Report it as unsupported instead of making the raw
   system call: an app's seccomp filter may kill the process for calls bionic doesn't expose.
   Blood's std falls back to pread/pwrite or streaming on ENOSYS. */
ssize_t copy_file_range(int fd_in, off64_t *off_in, int fd_out, off64_t *off_out, size_t len,
                        unsigned int flags) {
    (void)fd_in; (void)off_in; (void)fd_out; (void)off_out; (void)len; (void)flags;
    errno = ENOSYS;
    return -1;
}
#endif

/* Blood chooses its struct layouts by asking the system for its CPU at run time. When an Intel
   Android emulator translates this ARM program, the system answers x86_64 and every stat() is
   misread. These programs are only ever built for ARM, so always give the true answer. */
#define _GNU_SOURCE
#include <dlfcn.h>
#include <string.h>
#include <sys/auxv.h>
#include <sys/syscall.h>
#include <sys/utsname.h>
#include <unistd.h>

unsigned long getauxval(unsigned long key) {
    if (key == AT_PLATFORM) return (unsigned long)"aarch64";
    unsigned long (*real)(unsigned long) = (unsigned long (*)(unsigned long))dlsym(RTLD_NEXT, "getauxval");
    return real ? real(key) : 0;
}
int uname(struct utsname *u) {
    int r = (int)syscall(__NR_uname, u);
    if (r == 0) strcpy(u->machine, "aarch64");
    return r;
}

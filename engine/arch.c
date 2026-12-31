// Blood asks the system for its CPU at run time and picks file structures to match. An Intel
// emulator that translates this ARM build answers x86_64, and then every file lookup is misread.
// These files are only ever built for ARM, so cc-ndk routes both questions here.
#include <string.h>
#include <sys/auxv.h>
#include <sys/utsname.h>
unsigned long __real_getauxval(unsigned long key);
int __real_uname(struct utsname *u);
unsigned long __wrap_getauxval(unsigned long key);
int __wrap_uname(struct utsname *u);
unsigned long __wrap_getauxval(unsigned long key) {
    return key == AT_PLATFORM ? (unsigned long)"aarch64" : __real_getauxval(key);
}
int __wrap_uname(struct utsname *u) {
    int rc = __real_uname(u);
    if (rc == 0) strcpy(u->machine, "aarch64");
    return rc;
}

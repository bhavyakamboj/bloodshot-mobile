/* Spike draw step (throwaway). Forwards its arguments to the engine's timeline tool, in this
 * process. Example: draw still film.json --engine metal --at f48 -o out.png */
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

extern int32_t bloodshot_project_run(const uint8_t *raw_ptr, size_t raw_len);
extern int32_t blood_last_trap_code(void);
extern const char *blood_last_trap_msg(void);

int main(int argc, char **argv) {
    if (argc < 2) { fprintf(stderr, "usage: draw ARGS...\n"); return 64; }
    size_t n = 0;
    for (int i = 1; i < argc; i++) n += strlen(argv[i]) + 1;
    char *raw = malloc(n + 1), *p = raw;
    if (!raw) return 71;
    for (int i = 1; i < argc; i++) {  /* newline-separated words, as the Android bridge sends them */
        size_t k = strlen(argv[i]);
        if (i > 1) *p++ = '\n';
        memcpy(p, argv[i], k);
        p += k;
    }
    int32_t rc = bloodshot_project_run((const uint8_t *)raw, (size_t)(p - raw));
    if (blood_last_trap_code() != 0) {
        const char *m = blood_last_trap_msg();
        fprintf(stderr, "engine trap: %s\n", m ? m : "(no message)");
        rc = 70;
    }
    printf("exit %d\n", rc);
    free(raw);
    return rc;
}

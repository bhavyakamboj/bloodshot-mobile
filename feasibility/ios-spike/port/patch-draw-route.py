# Spike patch (throwaway), run after patch 0003 on the upstream clone. The metal still runs its renderer
# as a child process, `_project-render plan out`. In the embedded library that child is this same binary,
# and its command table has no `_project-render`, so the child answers not_implemented. Route the child's
# `_project-render` words to the renderer in-process, as the CLI main does. Exits 1 if an anchor is missing.
import sys
p = sys.argv[1]
s = open(p).read()
a = "        bloodshot.Host, bloodshot.TextHost, FontReset\n    } {\n        FontReset.project_fonts_reset()\n        let args = words(raw)\n        bloodshot.run_project_cli_args(args.view_of()).to_i32()"
b = ("        std.os.Libc, ui.WindowHost, bloodshot.Host, bloodshot.TextHost, FontReset\n    } {\n        FontReset.project_fonts_reset()\n        let args = words(raw)\n"
     "        if args.len() >= 1 && args[0] == \"_project-render\" {\n"
     "            let rest: Vec<str> = []\n"
     "            for i in 1..args.len() { rest.push(args[i].clone()) }\n"
     "            return bloodshot.project_render.run_project_render_args(rest.view_of()).to_i32()\n"
     "        }\n"
     "        bloodshot.run_project_cli_args(args.view_of()).to_i32()")
if s.count(a) != 1:
    print("anchor not found once; not patched", file=sys.stderr); sys.exit(1)
open(p, "w").write(s.replace(a, b))
print("patched", p)

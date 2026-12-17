"""Inspect final compiler arguments instead of inferring optimization from CMake."""
from pathlib import Path
import os, json, shlex, collections, re
db = list(Path("app/.cxx").rglob("arm64-v8a/compile_commands.json"))
assert db, "Missing ARM64 compile database"
mode = os.getenv("MODE","O2-ThinLTO")
expected = "-"+mode.split("-")[0]
thin = "ThinLTO" in mode
print("Verifying",mode)
seen=set()
groups=collections.Counter()
for entry in json.loads(max(db,key=lambda p:p.stat().st_mtime).read_text()):
    args=entry.get("arguments") or shlex.split(entry["command"])
    opt=next((x for x in reversed(args) if re.fullmatch(r"-O[0-3sgz]|-Ofast",x)), "default")
    name=Path(entry["file"]).name
    groups[opt]+=1
    if name in {"ARMJIT_Compiler.cpp","ARM.cpp","GPU.cpp","NDS.cpp","MelonInstance.cpp","GPU2D_Soft.cpp","SPU.cpp"}:
        print(name,opt, "JIT=", any(x.startswith("-DJIT_ENABLED") for x in args))
        assert opt == expected and "-ffast-math" not in args
        assert ("-flto=thin" in args) == thin and any(x.startswith("-DJIT_ENABLED") for x in args), name
        seen.add(name)
    if name in {"LocalMP.cpp","MPInterface.cpp","xxhash.c","blip_buf.c"}:
        print(name, opt)
        assert opt == expected and "-ffast-math" not in args, name
        seen.add(name)
    if opt in ("-O0","default") and name.endswith((".cpp",".c")): print("unoptimized",name)
print("ARM64 flags",groups)
assert len(seen)==11, seen

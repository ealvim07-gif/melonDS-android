"""Verify packaged ARM64 JNI exports against the secondary Kotlin declarations."""
from pathlib import Path
import re
import subprocess
import tempfile
import zipfile

apks = list(Path("app/build/outputs/apk").rglob("*.apk"))
assert len(apks) == 1, apks
source = Path("app/src/main/java/me/magnum/melonds/SecondaryMelonEmulator.kt").read_text()
names = re.findall(r"external fun (\w+)\(", source)
assert names
with zipfile.ZipFile(apks[0]) as apk, tempfile.TemporaryDirectory() as tmp:
    lib = apk.extract("lib/arm64-v8a/libmelonDS-android-frontend.so", tmp)
    symbols = subprocess.check_output(["readelf", "--dyn-syms", "--wide", lib], text=True)
    exports = {line.split()[-1] for line in symbols.splitlines() if " GLOBAL " in line and " UND " not in line}
    primary = Path("app/src/main/java/me/magnum/melonds/MelonEmulator.kt").read_text()
    functions = re.findall(r"external fun (\w+)\(", primary)
    assert functions
    for name in functions:
        assert "Java_me_magnum_melonds_MelonEmulator_" + name in exports, name
    print(f"Verified {len(functions)} primary JNI exports")
    for name in names:
        assert "Java_me_magnum_melonds_SecondaryMelonEmulator_" + name in exports, name
    print(f"Verified {len(names)} ARM64 secondary JNI exports in {apks[0]}")

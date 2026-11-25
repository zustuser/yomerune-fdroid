"""Appends classes*.dex and the Java resources of the given jars (Kuromoji dictionary files) to an APK.

usage: python3 -I pack.py base.apk dex_dir jar [jar ...]
The APK is opened in append mode so aapt2's stored resources.arsc is left untouched.
"""
import glob
import os
import sys
import zipfile

apk, dexdir, jars = sys.argv[1], sys.argv[2], sys.argv[3:]
with zipfile.ZipFile(apk, "a") as z:
    have = set(z.namelist())
    for d in sorted(glob.glob(os.path.join(dexdir, "classes*.dex"))):
        z.write(d, os.path.basename(d), zipfile.ZIP_STORED)
    for j in jars:
        with zipfile.ZipFile(j) as src:
            for n in src.namelist():
                if n.endswith("/") or n.endswith(".class") or n.startswith("META-INF/") or n in have:
                    continue
                z.writestr(n, src.read(n), zipfile.ZIP_DEFLATED)
                have.add(n)
print("packed", len(have), "entries")

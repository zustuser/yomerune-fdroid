"""Prints the metadata file for the F-Droid data repository (fdroiddata, metadata/io.github.zustuser.yomerune.yml) from the public source tree:
docs/fdroid/io.github.zustuser.yomerune.yml with the comment lines left out and `commit: v<versionName>` replaced by the full hash of that tag
(fdroiddata does not take tags or branches there).

usage: python3 -I tools/fdroid_mr_yml.py <public repository folder, e.g. /root/yomerune-fdroid>
"""
import re
import subprocess
import sys
from pathlib import Path

repo = Path(sys.argv[1]).resolve()
text = (repo / "docs/fdroid/io.github.zustuser.yomerune.yml").read_text(encoding="utf-8")


def full(m):
    tag = m.group(2)
    sha = subprocess.run(["git", "rev-parse", tag + "^{commit}"], cwd=repo, check=True, capture_output=True, text=True).stdout.strip()
    assert re.fullmatch(r"[0-9a-f]{40}", sha), sha
    return m.group(1) + sha


text = re.sub(r"(?m)^(\s*commit: )(v\S+)$", full, text)
lines = [l for l in text.split("\n") if not l.startswith("#")]
sys.stdout.write("\n".join(lines).lstrip("\n"))

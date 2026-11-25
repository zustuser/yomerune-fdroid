#!/usr/bin/env python3
"""The network audit (docs/DICT_AUTODOWNLOAD_PLAN.md, way B, rule 6): the app has the INTERNET permission only for the dictionary download, and this check fails
when anything else could talk to the network.

  1. the manifest asks for exactly the permissions below, and clear text (http) is switched off;
  2. only DictDownloader.kt uses a network API (HttpURLConnection, URL.openConnection, sockets, OkHttp, WebView, DownloadManager ...);
  3. every https address in the code and in the catalog belongs to a host the app connects to (DictCatalog.HOSTS) or to a link host (opened in the browser);
  4. no analytics, crash reporting or network library among the dependencies.

usage: python3 -I tools/net_check.py          (run from tools/logiccheck-kt.sh)
"""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "src"
problems = []

# ---- 1. the manifest
PERMS = {"android.permission.INTERNET", "android.permission.QUERY_ADVANCED_PROTECTION_MODE"}
manifest = (ROOT / "AndroidManifest.xml").read_text(encoding="utf-8")
manifest_code = re.sub(r"<!--.*?-->", "", manifest, flags=re.S)
perms = set(re.findall(r'<uses-permission[^>]*android:name="([^"]+)"', manifest_code))
if perms != PERMS:
    problems.append("permissions %s, expected %s" % (sorted(perms), sorted(PERMS)))
if 'android:usesCleartextTraffic="false"' not in manifest_code:
    problems.append("the manifest does not switch clear text traffic off")
if "networkSecurityConfig" in manifest_code:
    problems.append("a networkSecurityConfig could allow clear text: remove it or review it here")

# ---- 2. the one class that connects
ONLY = "DictDownloader.kt"
BANNED = [
    r"\bHttpURLConnection\b", r"\bHttpsURLConnection\b", r"\bURLConnection\b", r"\bjava\.net\.URL\b", r"(?<![A-Za-z.])URL\(", r"\bopenConnection\b", r"\bopenStream\b",
    r"\bSocket\(", r"\bServerSocket\b", r"\bInetAddress\b", r"\bokhttp", r"\bretrofit", r"\bHttpClient\b", r"\bWebView\b", r"\bDownloadManager\b",
    r"\bConnectivityManager\b", r"\bNetworkRequest\b", r"\bFirebase", r"\bFirebaseAnalytics\b",
]
code_files = [f for f in SRC.rglob("*") if f.suffix in (".kt", ".java")]
for f in code_files:
    if f.name == ONLY:
        continue
    for i, line in enumerate(f.read_text(encoding="utf-8").split("\n"), 1):
        s = line.strip()
        if s.startswith("*") or s.startswith("//") or s.startswith("/*"):
            continue
        for pat in BANNED:
            if re.search(pat, line):
                problems.append("%s:%d uses %s (only %s may touch the network)" % (f.relative_to(ROOT), i, pat, ONLY))

# ---- 3. the addresses
catalog_kt = (SRC / "io/github/zustuser/yomerune/DictCatalog.kt").read_text(encoding="utf-8")
m = re.search(r"val HOSTS: Set<String> = setOf\(([^)]*)\)", catalog_kt)
CONNECT = set(re.findall(r'"([^"]+)"', m.group(1))) if m else set()
if not CONNECT:
    problems.append("DictCatalog.HOSTS not found")
LINKS = {"zustuser.github.io", "www.edrdg.org"}  # shown as text or opened in the browser (the privacy policy page, the license of JMdict), never fetched by the app
URL = re.compile(r"https?://([A-Za-z0-9.-]+)")
for f in code_files:
    for i, line in enumerate(f.read_text(encoding="utf-8").split("\n"), 1):
        s = line.strip()
        if s.startswith("*") or s.startswith("//") or s.startswith("/*"):
            continue
        for host in URL.findall(line):
            if host.lower() not in CONNECT | LINKS:
                problems.append("%s:%d: address of %s is not one of the hosts of the app" % (f.relative_to(ROOT), i, host))
        if "http://" in line:
            problems.append("%s:%d: an http:// address" % (f.relative_to(ROOT), i))
cat = json.loads((ROOT / "assets/dict_catalog.json").read_text(encoding="utf-8"))
for e in cat["dictionaries"]:
    for k in ("url", "page"):
        for host in URL.findall(e.get(k, "")):
            if host.lower() not in CONNECT:
                problems.append("dict_catalog.json: %s of %s goes to %s" % (k, e["id"], host))
        if e.get(k, "").startswith("http://"):
            problems.append("dict_catalog.json: http address in %s of %s" % (k, e["id"]))

# ---- 4. the dependencies
gradle = (ROOT / "app/build.gradle.kts").read_text(encoding="utf-8")
for bad in ("okhttp", "retrofit", "firebase", "crashlytics", "play-services", "analytics", "sentry", "volley", "ktor", "glide", "coil", "picasso"):
    if bad in gradle.lower():
        problems.append("app/build.gradle.kts mentions %s" % bad)

if problems:
    print("NET CHECK FAILED")
    for p in problems:
        print(" -", p)
    sys.exit(1)
print("NET OK (permissions %s, one network class, hosts %s)" % (sorted(p.split(".")[-1] for p in perms), sorted(CONNECT)))

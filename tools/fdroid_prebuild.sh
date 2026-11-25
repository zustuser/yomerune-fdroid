#!/bin/bash
# F-Droid prebuild: the one file the Gradle build needs that is not in git, assets/jmdict_full.db.gz (the bundled English dictionary).
# It is made from JMdict (jmdict-simplified 3.6.2, EDRDG, CC BY-SA 4.0) exactly like tools/fetch.sh does, but the download is checked against a fixed SHA-256
# and nothing else (android.jar, r8, test libraries) is fetched: the Gradle build brings its own. Needs: curl, unzip, python3, sha256sum.
set -e
D="$(cd "$(dirname "$0")/.." && pwd)"
W="$(mktemp -d)"
trap 'rm -rf "$W"' EXIT
URL="https://github.com/scriptin/jmdict-simplified/releases/download/3.6.2%2B20261102210542/jmdict-eng-3.6.2%2B20261102210542.json.zip"
SHA256="851791d3cc98a29ca7e4f65532966cdee637a1bc218cf1c99b4895b780edb101"

cd "$W"
curl -fsSL -o jmdict-eng.zip "$URL"
echo "$SHA256  jmdict-eng.zip" | sha256sum -c -
unzip -q -o jmdict-eng.zip
python3 -I "$D/tools/make_jmdict_db.py" jmdict-eng-3.6.2.json jmdict_full.db --compact
mkdir -p "$D/assets"
python3 -I "$D/tools/gzip_asset.py" jmdict_full.db "$D/assets/jmdict_full.db.gz"
ls -la "$D/assets/jmdict_full.db.gz"

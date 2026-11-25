"""gzip a file (maximum compression) for use as an APK asset. usage: python3 -I gzip_asset.py <in> <out.gz>"""
import gzip
import shutil
import sys

with open(sys.argv[1], "rb") as f, gzip.open(sys.argv[2], "wb", compresslevel=9) as g:
    shutil.copyfileobj(f, g)
print("wrote", sys.argv[2])

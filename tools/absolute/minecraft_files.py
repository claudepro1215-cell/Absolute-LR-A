#!/usr/bin/env python3
"""Downloads the pinned game version from Mojang's own servers, each file checked by its SHA-1, for one test run.
Nothing is kept: the runner is thrown away, and no artifact or cache takes these files.
Usage: minecraft_files.py FOLDER (an official launcher's folder: versions, libraries, assets; and server.jar)"""
import concurrent.futures as cf, hashlib, json, sys, time, urllib.request
from pathlib import Path

ROOT = Path(sys.argv[1]); VERSION = json.load(open("research-lock.json"))["minecraft"]["version"]


def get(url, path, sha1=None):
    path = Path(path)
    if path.exists() and (sha1 is None or hashlib.sha1(path.read_bytes()).hexdigest() == sha1):
        return path
    for attempt in range(5):
        try:
            data = urllib.request.urlopen(url, timeout=60).read()
            if sha1 and hashlib.sha1(data).hexdigest() != sha1:
                raise ValueError(f"{url}: another SHA-1")
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
            return path
        except (OSError, ValueError):
            if attempt == 4:
                raise
            time.sleep(1 + attempt)


listing = json.loads(get("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json", ROOT / "manifest.json").read_text())
entry = next(v for v in listing["versions"] if v["id"] == VERSION)
version = json.loads(get(entry["url"], ROOT / f"versions/{VERSION}/{VERSION}.json", entry["sha1"]).read_text())
jobs = [(version["downloads"]["client"]["url"], ROOT / f"versions/{VERSION}/{VERSION}.jar", version["downloads"]["client"]["sha1"]),
        (version["downloads"]["server"]["url"], ROOT / "server.jar", version["downloads"]["server"]["sha1"])]
for library in version["libraries"]:
    downloads = library.get("downloads", {})
    for artifact in [downloads.get("artifact"), *downloads.get("classifiers", {}).values()]:
        if artifact:
            jobs.append((artifact["url"], ROOT / "libraries" / artifact["path"], artifact["sha1"]))
index = version["assetIndex"]
objects = json.loads(get(index["url"], ROOT / f"assets/indexes/{index['id']}.json", index["sha1"]).read_text())["objects"]
for h in {o["hash"] for o in objects.values()}:
    jobs.append((f"https://resources.download.minecraft.net/{h[:2]}/{h}", ROOT / f"assets/objects/{h[:2]}/{h}", h))
with cf.ThreadPoolExecutor(32) as pool:
    for done in [pool.submit(get, *job) for job in jobs]:
        done.result()
print(f"{len(jobs)} files of {VERSION}, checked")

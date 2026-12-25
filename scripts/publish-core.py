#!/usr/bin/env python3
"""Writes the new cores.json: the list of cores the app can download.

usage: publish-core.py OLD_JSON CORE_APK OUT_DIR   adds a core
       publish-core.py OLD_JSON --withdraw NUMBER OUT_DIR   takes one back
"""
import hashlib, json, pathlib, shutil, sys, zipfile

KEEP = 4

def main(old, what, *rest):
    path = pathlib.Path(old)
    index = json.loads(path.read_text()) if path.exists() else {}
    cores, withdrawn = index.get("cores", []), index.get("withdrawn", [])
    if what == "--withdraw":
        number, out = int(rest[0]), pathlib.Path(rest[1])
        if number not in [c["info"]["number"] for c in cores]:
            sys.exit(f"There's no core {number} in the list")
        cores = [c for c in cores if c["info"]["number"] != number]
        withdrawn = sorted({*withdrawn, number})[-20:]
        out.mkdir(parents=True, exist_ok=True)
    else:
        apk, out = pathlib.Path(what), pathlib.Path(rest[0])
        out.mkdir(parents=True, exist_ok=True)
        info = json.loads(zipfile.ZipFile(apk).read("assets/core.json"))
        newest = max([c["info"]["number"] for c in cores] + withdrawn, default=0)
        if info["number"] <= newest:
            sys.exit(f"Core {info['number']} isn't newer than {newest}")
        name = f"core-{info['number']}.apk"
        shutil.copy(apk, out / name)
        data = apk.read_bytes()
        cores.append({"info": info, "file": name, "size": len(data), "sha256": hashlib.sha256(data).hexdigest()})
        # The newest few, and always the newest one for each kind of app that's still out there.
        cores.sort(key=lambda c: -c["info"]["number"])
        kinds, kept = set(), []
        for i, c in enumerate(cores):
            kind = (c["info"]["contract"], c["info"]["engine"])
            if i < KEEP or kind not in kinds:
                kept.append(c)
            kinds.add(kind)
        cores = kept
    (out / "cores.json").write_text(json.dumps({"cores": cores, "withdrawn": withdrawn}, indent=1) + "\n")

if __name__ == "__main__":
    main(*sys.argv[1:])

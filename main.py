"""iBOUNCE MUSIX authorized catalog API. No arbitrary URL fetching."""
import json
import os
from pathlib import Path
from fastapi import FastAPI, HTTPException, Query
from fastapi.responses import FileResponse

ROOT = Path(__file__).resolve().parent
MEDIA = ROOT / "media"
CATALOG = Path(os.environ.get("IBOUNCE_CATALOG", str(ROOT / "catalog.json")))
app = FastAPI(title="iBOUNCE MUSIX Catalog", version="1.0")

def read_catalog():
    records = json.loads(CATALOG.read_text(encoding="utf-8"))
    items, files = [], set()
    for record in records:
        if record.get("rights_confirmed") is not True:
            continue
        item = {k: record[k] for k in ("id", "title", "artist", "kind", "category", "license", "duration_ms", "stream_quality")}
        def path(name):
            if not name or Path(name).name != name or not (MEDIA / name).is_file():
                return ""
            files.add(name)
            return "/media/" + name
        item["stream_path"] = path(record.get("stream_file")) if record.get("stream_allowed") is True else ""
        item["cover_path"] = path(record.get("cover_file"))
        item["formats"] = []
        if record.get("download_allowed") is True:
            for fmt in record.get("formats", []):
                name = fmt.get("file")
                if not name or fmt.get("extension") not in {"mp3", "m4a", "mp4"} or Path(name).suffix != "." + fmt["extension"]:
                    continue
                url = path(name)
                if url:
                    item["formats"].append({"label": fmt["label"], "extension": fmt["extension"], "path": url, "bytes": (MEDIA / name).stat().st_size})
        if item["stream_path"] or item["formats"]:
            items.append(item)
    return items, files

@app.get("/health")
def health():
    items, _ = read_catalog()
    return {"status": "ok", "catalog_items": len(items)}

@app.get("/v1/catalog")
def catalog(q: str = Query("", max_length=150), filter: str = Query("all", max_length=50)):
    items, _ = read_catalog()
    words = q.casefold().split()
    filt = filter.casefold()
    result = []
    for item in items:
        if filt != "all" and filt not in (item["kind"].casefold(), item["category"].casefold()):
            continue
        hay = " ".join(str(item[k]) for k in ("title", "artist", "category")).casefold()
        if all(word in hay for word in words):
            result.append(item)
    return {"items": result[:100]}

@app.get("/media/{name}")
@app.head("/media/{name}")
def media(name: str):
    _, permitted = read_catalog()
    if name not in permitted:
        raise HTTPException(404, "Media not in authorized catalog")
    suffixes = {".mp3": "audio/mpeg", ".m4a": "audio/mp4", ".mp4": "video/mp4", ".png": "image/png", ".jpg": "image/jpeg"}
    target = MEDIA / name
    if target.suffix not in suffixes or target.is_symlink():
        raise HTTPException(404, "Media unavailable")
    return FileResponse(target, media_type=suffixes[target.suffix], headers={"Cache-Control": "public, max-age=3600", "X-Content-Type-Options": "nosniff"})

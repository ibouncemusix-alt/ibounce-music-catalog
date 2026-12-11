"""iBOUNCE MUSIX authorized catalog API. No arbitrary URL fetching."""
import json
import os
import logging
import audius_provider
import commons_provider
import youtube_provider
import artist_analytics
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from fastapi import FastAPI, HTTPException, Query
from fastapi.responses import FileResponse

ROOT = Path(__file__).resolve().parent
MEDIA = ROOT / "media"
CATALOG = Path(os.environ.get("IBOUNCE_CATALOG", str(ROOT / "catalog.json")))
app = FastAPI(title="iBOUNCE MUSIX Catalog", version="1.4")
app.include_router(artist_analytics.router)

@app.middleware("http")
async def private_artist_responses(request, call_next):
    response = await call_next(request)
    if request.url.path.startswith("/v1/artist/"):
        response.headers["Cache-Control"] = "no-store"
        response.headers["Referrer-Policy"] = "no-referrer"
        response.headers["X-Content-Type-Options"] = "nosniff"
    return response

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
    providers = {"local": "ok", "audius": "disabled", "commons": "disabled"}
    candidates=[]
    if audius_provider.enabled() and filt in ("all","audio"):
        candidates.append(("audius",audius_provider))
    if commons_provider.enabled() and filt in ("all","video"):
        candidates.append(("commons",commons_provider))
    if candidates:
        with ThreadPoolExecutor(max_workers=2) as pool:
            futures=[(name,pool.submit(module.search,q.strip())) for name,module in candidates]
            for name, future in futures:
                try:
                    result += future.result()
                    providers[name]="ok"
                except Exception:
                    logging.getLogger(__name__).warning("%s source unavailable; retaining other results",name)
                    providers[name]="unavailable"
    return {"items": result[:100], "providers": providers}

@app.get("/media/{name}")
@app.head("/media/{name}")
def media(name: str):
    if name.startswith("commons-"):
        return commons_provider.media(name)
    if name.startswith("audius-"):
        return audius_provider.media(name)
    _, permitted = read_catalog()
    if name not in permitted:
        raise HTTPException(404, "Media not in authorized catalog")
    suffixes = {".mp3": "audio/mpeg", ".m4a": "audio/mp4", ".mp4": "video/mp4", ".png": "image/png", ".jpg": "image/jpeg"}
    target = MEDIA / name
    if target.suffix not in suffixes or target.is_symlink():
        raise HTTPException(404, "Media unavailable")
    return FileResponse(target, media_type=suffixes[target.suffix], headers={"Cache-Control": "public, max-age=3600", "X-Content-Type-Options": "nosniff"})

@app.get("/v1/providers")
def providers():
    states={"local":"ok"}
    for name,module in (("audius",audius_provider),("commons",commons_provider)):
        if not module.enabled():
            states[name]="disabled"
            continue
        try:
            rows=module.search("")
            states[name]="ok"
            states[name+"_results"]=len(rows)
            states[name+"_download_candidates"]=sum(bool(i["formats"]) for i in rows)
        except Exception:
            states[name]="unavailable"
    return states

@app.get("/v1/credits/{pageid}")
def credits(pageid:int):
    if not commons_provider.enabled():raise HTTPException(404,"Commons provider disabled")
    if not 0<pageid<10**12:raise HTTPException(404,"Invalid source")
    try:
        row=commons_provider.record_for(str(pageid))
        return {k:row[k] for k in ("title","artist","license_name","license_url","source")}
    except HTTPException:raise
    except Exception:raise HTTPException(503,"Source unavailable")

@app.get("/v1/youtube/status")
def youtube_status():
    return {"configured":youtube_provider.enabled(), "source":"YouTube"}

@app.get("/v1/youtube/search")
def youtube_search(q:str=Query("",max_length=150),order:str=Query("relevance",pattern="^(relevance|latest)$")):
    # Separate endpoint and schema. Never attach a downloadable/stream_path value to YouTube.
    if not youtube_provider.enabled():raise HTTPException(503,"YouTube API not configured")
    return {"source":"YouTube","items":youtube_provider.search(q,order)}

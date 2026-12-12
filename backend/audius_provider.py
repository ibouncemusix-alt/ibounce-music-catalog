"""Audius public REST adapter for V96. No scraping, gated media, or generic URL proxy."""
import json
import os
import re
import urllib.request
import urllib.parse
import urllib.error
import logging
import tempfile
import subprocess
import shutil
import threading
from functools import lru_cache
from time import monotonic
from fastapi import HTTPException
from fastapi.responses import RedirectResponse, Response, FileResponse
from starlette.background import BackgroundTask
from pathlib import PurePath

BASE = "https://api.audius.co/v1"
APP_NAME = "iBOUNCE MUSIX"
ID_RE = re.compile(r"^[A-Za-z0-9]{1,32}$")
PATH_RE = re.compile(r"^audius-([A-Za-z0-9]{1,32})-(stream\.mp3|download\.mp3|download\.m4a|art\.jpg)$")
MAX_JSON = 2 * 1024 * 1024
log = logging.getLogger(__name__)
DOWNLOAD_SLOT = threading.BoundedSemaphore(1)
MAX_MEDIA = 40 * 1024 * 1024

def enabled():
    return os.environ.get("AUDIUS_ENABLED", "false").lower() in ("1", "true", "yes")

def url(path, **params):
    return BASE + path + "?" + urllib.parse.urlencode({"app_name": APP_NAME, **params})

class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None

opener = urllib.request.build_opener(NoRedirect())

def read_url(address, limit, accept):
    request = urllib.request.Request(address, headers={"Accept": accept, "User-Agent": "iBOUNCE-MUSIX/1.1"})
    with opener.open(request, timeout=7) as response:
        data = response.read(limit + 1)
        if len(data) > limit:
            raise ValueError("Provider response too large")
        return data, response.headers.get_content_type()

def truth(v):
    return v is True or (isinstance(v, str) and v.lower() == "true")

def public(track):
    if not isinstance(track, dict) or not isinstance(track.get("id"), str) or not ID_RE.fullmatch(track["id"]):
        return False
    if any(truth(track.get(k)) for k in ("is_stream_gated", "is_unlisted", "is_delete", "is_scheduled_release", "is_premium")):
        return False
    if track.get("stream_conditions") or track.get("allowed_api_keys"):
        return False
    if str(track.get("parental_warning_type", "")).lower() in {"explicit", "explicit_content", "explicitcontent"} or truth(track.get("is_explicit")):
        return False
    if track.get("is_available") is False or track.get("api_access") is False:
        return False
    access = track.get("access") or {}
    if isinstance(access, dict) and access.get("stream") is False:
        return False
    # No positive public-stream indicator means no action.
    return truth(track.get("is_streamable")) or (isinstance(access, dict) and truth(access.get("stream")))

def can_download(track):
    if not public(track):
        return False
    if not (truth(track.get("downloadable")) or truth(track.get("is_downloadable"))):
        return False
    if truth(track.get("is_download_gated")) or track.get("download_conditions"):
        return False
    access = track.get("access") or {}
    return not (isinstance(access, dict) and access.get("download") is False)

def extension(track):
    # The official download API can return original media, so never pretend
    # an unknown original file is an MP3; validate the actual format before serving.
    if not can_download(track):
        return None
    name = track.get("orig_filename") or track.get("original_filename")
    if not name and isinstance(track.get("download"), dict):
        name = track["download"].get("filename")
    if isinstance(name, str) and name:
        suffix = PurePath(name).suffix.lower().lstrip(".")
        return suffix if suffix in ("mp3", "m4a") else ("mp3" if conversion_allowed(track) else None)
    # Many public responses expose no original filename. Offer a verified MP3
    # candidate, then validate the actual media and only convert if licensed.
    fmt = str(track.get("original_format") or track.get("download_format") or "").lower()
    return fmt if fmt in ("mp3", "m4a") else ("mp3" if not fmt or conversion_allowed(track) else None)

def conversion_allowed(track):
    # Only explicit licenses allowing adaptations. Unknown licenses never permit conversion.
    lic = str(track.get("license") or "").lower().replace(" ", "").replace("_", "-")
    return lic in {"cc-by", "cc-by-4.0", "cc-by-sa", "cc-by-sa-4.0", "cc0", "cc0-1.0",
                   "https://creativecommons.org/licenses/by/4.0/",
                   "https://creativecommons.org/licenses/by-sa/4.0/",
                   "https://creativecommons.org/publicdomain/zero/1.0/"}

def artwork_url(track):
    artwork = track.get("artwork")
    if isinstance(artwork, dict):
        artwork = artwork.get("480x480") or artwork.get("_480x480") or artwork.get("150x150") or artwork.get("_150x150")
    if not isinstance(artwork, str):
        return None
    try:
        u = urllib.parse.urlsplit(artwork)
        host = u.hostname or ""
        if u.scheme != "https" or u.username or u.password or u.port not in (None, 443):
            return None
    except ValueError:
        return None
    # Fail closed for external nodes/artwork URLs outside provider-owned domains.
    if not (host == "audius.co" or host.endswith(".audius.co") or host == "audius.org" or host.endswith(".audius.org")):
        return None
    return artwork

def item(track):
    if not public(track):
        return None
    ident = track["id"]
    artist = track.get("user") or {}
    name = str(artist.get("name") or artist.get("handle") or "Unknown artist")[:180] if isinstance(artist, dict) else "Unknown artist"
    title = str(track.get("title") or "Untitled")[:180]
    try:
        duration = max(0, int(float(track.get("duration") or 0) * 1000))
    except (ValueError, TypeError, OverflowError):
        duration = 0
    prefix = "/media/audius-" + ident + "-"
    formats = []
    ext = extension(track)
    if ext:
        formats.append({"label": ext.upper() + " • Provider file (verified at download)", "extension": ext, "path": prefix + "download." + ext, "bytes": 0})
    # V96 displays artist and title on a result; identify the source in artist text.
    lic = str(track.get("license") or "Artist permissions apply")[:180]
    return {
        "id": "audius:" + ident, "title": title, "artist": name + " • Audius",
        "kind": "audio", "category": str(track.get("genre") or "Music")[:80],
        "license": "Audius • " + lic, "duration_ms": duration,
        "stream_quality": "Provider MP3", "stream_path": prefix + "stream.mp3",
        "cover_path": prefix + "art.jpg" if artwork_url(track) else "",
        "formats": formats, "source": "Audius", "source_url": "https://audius.co" + str(track.get("permalink") or ""),
    }

@lru_cache(maxsize=128)
def _search(q, bucket):
    path = "/tracks/search" if q else "/tracks/trending"
    params = {"query": q, "limit": 50, "only_downloadable": "true"} if q else {"limit": 50}
    body, _ = read_url(url(path, **params), MAX_JSON, "application/json")
    rows = json.loads(body).get("data")
    if not isinstance(rows, list):
        raise ValueError("Unexpected search response")
    items = [x for row in rows if (x := item(row)) is not None]
    # When no downloadable matches exist, offer normal permitted streams instead.
    if q and not any(x["formats"] for x in items):
        body, _ = read_url(url(path, query=q, limit=50), MAX_JSON, "application/json")
        rows = json.loads(body).get("data", [])
        if isinstance(rows,list):
            items = [x for row in rows if (x := item(row)) is not None]
    items.sort(key=lambda x: not bool(x["formats"]))
    return items[:50]

def search(q):
    return _search(q, int(monotonic() // 90))

def track(ident):
    if not ID_RE.fullmatch(ident):
        raise HTTPException(404, "Invalid track")
    body, _ = read_url(url("/tracks/" + ident), MAX_JSON, "application/json")
    row = json.loads(body).get("data")
    if not isinstance(row, dict) or row.get("id") != ident:
        raise HTTPException(404, "Track unavailable")
    return row

def media(name):
    match = PATH_RE.fullmatch(name)
    if not match or not enabled():
        raise HTTPException(404, "External media unavailable")
    ident, action = match.groups()
    try:
        row = track(ident) # Fresh permission check on each play/download.
        if not public(row):
            raise HTTPException(403, "Artist has not enabled public streaming")
        if action == "stream.mp3":
            return RedirectResponse(url("/tracks/" + ident + "/stream"), status_code=307, headers={"Cache-Control":"no-store"})
        if action.startswith("download."):
            ext = action.rsplit(".", 1)[1]
            if extension(row) != ext:
                raise HTTPException(403, "Artist download permission or format unavailable")
            return prepare_download(row, ext)
        cover = artwork_url(row)
        if not cover:
            raise HTTPException(404, "Artwork unavailable")
        raw, kind = read_url(cover, 2*1024*1024, "image/*")
        if kind not in ("image/jpeg", "image/png", "image/webp"):
            raise HTTPException(404, "Unsupported artwork")
        return Response(raw, media_type=kind, headers={"Cache-Control":"public, max-age=120", "X-Content-Type-Options":"nosniff"})
    except HTTPException:
        raise
    except Exception:
        log.warning("Audius media resolution failed", exc_info=False)
        raise HTTPException(503, "Music provider temporarily unavailable")

def safe_provider_url(address):
    parsed = urllib.parse.urlsplit(address)
    host = parsed.hostname or ""
    return parsed.scheme == "https" and not parsed.username and not parsed.password and parsed.port in (None, 443) and (
        host == "audius.co" or host.endswith(".audius.co") or host == "audius.org" or host.endswith(".audius.org")
    )

def download_file(ident, destination):
    address = url("/tracks/" + ident + "/download")
    deadline = monotonic() + 35
    for _ in range(5):
        if not safe_provider_url(address):
            raise HTTPException(502, "Provider storage host not supported")
        try:
            response = opener.open(urllib.request.Request(address, headers={"User-Agent":"iBOUNCE-MUSIX/1.1", "Accept":"audio/*, application/octet-stream"}), timeout=8)
        except urllib.error.HTTPError as e:
            target = e.headers.get("Location")
            if e.code in (301,302,303,307,308) and target:
                address = urllib.parse.urljoin(address,target)
                e.close()
                continue
            e.close()
            raise HTTPException(502, "Provider denied or could not complete download")
        with response, open(destination,"wb") as out:
            if response.headers.get_content_type() not in ("audio/mpeg","audio/mp4","audio/x-m4a","audio/wav","audio/x-wav","audio/flac","audio/ogg","application/octet-stream","audio/aac"):
                raise HTTPException(502, "Provider did not return audio")
            size=0
            while True:
                chunk=response.read(65536)
                if not chunk: break
                size += len(chunk)
                if size > MAX_MEDIA or monotonic()>deadline:
                    raise HTTPException(413,"Provider file exceeds test server limits")
                out.write(chunk)
            if size == 0:
                raise HTTPException(502,"Empty provider file")
        return
    raise HTTPException(502,"Too many provider redirects")

def prepare_download(row, ext):
    if not DOWNLOAD_SLOT.acquire(blocking=False):
        raise HTTPException(503,"Download service busy; retry shortly")
    directory=tempfile.mkdtemp(prefix="ibounce-audio-")
    source=os.path.join(directory,"source")
    output=os.path.join(directory,"track."+ext)
    handed_off=False
    try:
        download_file(row["id"],source)
        try:
            probe=json.loads(subprocess.check_output(["ffprobe","-v","error","-protocol_whitelist","file,pipe","-show_entries","format=format_name:stream=codec_type,codec_name","-of","json",source],timeout=8))
        except (subprocess.SubprocessError, ValueError):
            raise HTTPException(502,"Provider file is not valid audio")
        codecs=[i.get("codec_name") for i in probe.get("streams",[]) if i.get("codec_type")=="audio"]
        fmt=probe.get("format",{}).get("format_name","").split(",")
        native=(ext=="mp3" and "mp3" in fmt and "mp3" in codecs) or (ext=="m4a" and ("m4a" in fmt or "mp4" in fmt) and "aac" in codecs and not any(i.get("codec_type")=="video" for i in probe.get("streams",[])))
        if native:
            os.replace(source,output) # No modification of original audio.
        else:
            if ext!="mp3" or not conversion_allowed(row):
                raise HTTPException(415,"This source format is unsupported; conversion permission not available")
            artist=row.get("user") or {}
            artist=str(artist.get("name") or "Unknown artist")[:180] if isinstance(artist,dict) else "Unknown artist"
            subprocess.run(["ffmpeg","-nostdin","-v","error","-y","-protocol_whitelist","file,pipe","-i",source,
                            "-map","0:a:0","-vn","-c:a","libmp3lame","-b:a","128k",
                            "-metadata","title="+str(row.get("title") or "Untitled")[:180],
                            "-metadata","artist="+artist,"-metadata","comment=Source: Audius; converted to MP3; license: "+str(row.get("license") or "")[:180],
                            output],timeout=30,check=True)
        if not os.path.isfile(output) or os.path.getsize(output)>MAX_MEDIA:
            raise HTTPException(502,"Output unavailable")
        response=FileResponse(output,media_type="audio/mpeg" if ext=="mp3" else "audio/mp4",
                              filename="audius-"+row["id"]+"."+ext, background=BackgroundTask(shutil.rmtree,directory,ignore_errors=True),
                              headers={"Cache-Control":"no-store","X-Content-Type-Options":"nosniff"})
        handed_off=True
        return response
    except subprocess.SubprocessError:
        raise HTTPException(502,"Conversion failed")
    finally:
        DOWNLOAD_SLOT.release()
        if not handed_off: shutil.rmtree(directory,ignore_errors=True)

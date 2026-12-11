"""Rights-filtered music-video discovery and media extraction from Wikimedia Commons."""
import json, os, re, urllib.request, urllib.parse, tempfile, subprocess, shutil, threading
from functools import lru_cache
from time import monotonic
from html.parser import HTMLParser
from pathlib import Path
from fastapi import HTTPException
from fastapi.responses import FileResponse, RedirectResponse, Response
from starlette.background import BackgroundTask
from audius_provider import NoRedirect, DOWNLOAD_SLOT

API="https://commons.wikimedia.org/w/api.php"
MAX_MEDIA=25*1024*1024
MAX_DURATION=240
UA="iBOUNCE-MUSIX/1.2 (https://ibouncemusix.com; music catalog)"
OPENER=urllib.request.build_opener(NoRedirect())
PATH_RE=re.compile(r"commons-([1-9][0-9]{0,11})-(stream\.mp4|video\.mp4|audio\.mp3|art\.jpg)")
LICENSES={
    "CC BY 4.0": "https://creativecommons.org/licenses/by/4.0/",
    "CC BY 3.0": "https://creativecommons.org/licenses/by/3.0/",
    "CC BY 2.0": "https://creativecommons.org/licenses/by/2.0/",
    "CC0": "https://creativecommons.org/publicdomain/zero/1.0/",
    "CC0 1.0": "https://creativecommons.org/publicdomain/zero/1.0/",
    "Public domain": "https://creativecommons.org/publicdomain/mark/1.0/",
}
EXCLUDED=re.compile(r"\b(nude|nudity|sexual|porn|explicit|gore|violence|erotic)\b",re.I)

class Plain(HTMLParser):
    def __init__(self):super().__init__(convert_charrefs=True);self.parts=[]
    def handle_data(self,s):self.parts.append(s)
def plain(s):
    p=Plain()
    try:p.feed(str(s or ""));return " ".join(" ".join(p.parts).split())
    except Exception:return ""

def enabled():return os.getenv("COMMONS_ENABLED","false").lower() in ("1","true","yes")

def fixed_upload(address):
    try:
        u=urllib.parse.urlsplit(address)
        return u.scheme=="https" and u.hostname=="upload.wikimedia.org" and u.port in (None,443) and not u.username and not u.password and u.path.startswith("/wikipedia/commons/") and not u.fragment
    except (ValueError,TypeError):return False

def read(address, limit, accept):
    req=urllib.request.Request(address,headers={"User-Agent":UA,"Accept":accept})
    with OPENER.open(req,timeout=7) as r:
        raw=r.read(limit+1)
        if len(raw)>limit:raise ValueError("Response too large")
        return raw,r.headers.get_content_type()

def api(**params):
    query=urllib.parse.urlencode({"action":"query","format":"json","formatversion":"2",**params})
    raw,_=read(API+"?"+query,3*1024*1024,"application/json")
    data=json.loads(raw)
    if "error" in data:raise ValueError("Commons API error")
    pages=data.get("query",{}).get("pages",[])
    if not isinstance(pages,list):raise ValueError("Unexpected API response")
    return pages

def value(meta,key):return plain((meta.get(key) or {}).get("value",""))

def normalize(page):
    if not isinstance(page,dict) or not isinstance(page.get("pageid"),int):return None
    pid=page["pageid"]
    if pid<=0 or pid>=10**12:return None
    info=(page.get("imageinfo") or [{}])[0]
    if not isinstance(info,dict):return None
    meta=info.get("extmetadata") or {}
    license_name=value(meta,"LicenseShortName")
    if license_name not in LICENSES:return None
    license_url=LICENSES[license_name]
    supplied=value(meta,"LicenseUrl").rstrip("/")
    # Public-domain statements may use different public-domain references. Explicit CC licenses must match.
    if license_name!="Public domain" and supplied.lower().replace("http://","https://")!=license_url.rstrip("/").lower():return None
    if value(meta,"Restrictions"):return None
    url=info.get("url")
    if not fixed_upload(url) or info.get("mime") not in ("video/webm","video/ogg","video/mp4"):return None
    if not isinstance(info.get("size"),int) or not 0<info["size"]<=MAX_MEDIA:return None
    title=re.sub(r"\.(webm|ogv|ogg|mp4)$","",str(page.get("title","")).removeprefix("File:"),flags=re.I).replace("_"," ").strip()
    artist=value(meta,"Artist")
    description=value(meta,"ImageDescription")
    if not title or not artist or EXCLUDED.search(title+" "+description+" "+artist):return None
    # Limit catalog to music-related material, not arbitrary Commons videos.
    if not re.search(r"\b(music|musical|song|singing|singer|guitar|piano|concert|performance|instrument|choir|band|orchestra|drum|dance|jazz|afrobeats|amapiano|bongo|flava|folk|violin)\b",title+" "+description,re.I):return None
    try:duration=max(0,float(info.get("duration") or 0))
    except (ValueError,TypeError):duration=0
    if duration>MAX_DURATION:return None
    source="https://commons.wikimedia.org/wiki/Special:Redirect/page/"+str(pid)
    cover=info.get("thumburl")
    return {"pageid":pid,"title":title[:240],"artist":artist[:350],"license_name":license_name,"license_url":license_url,
            "source":source,"original":url,"mime":info["mime"],"duration":duration,
            "cover":cover if fixed_upload(cover) else None}

def catalog_item(record):
    pid=str(record["pageid"]);prefix="/media/commons-"+pid+"-"
    credit=record["artist"]+" • Wikimedia Commons • "+record["license_name"]
    return {"id":"commons:"+pid,"title":record["title"],"artist":credit,"kind":"video","category":"Open music videos",
        "license":record["license_name"]+" • "+record["license_url"],
        "duration_ms":int(record["duration"]*1000),"stream_quality":"Original source video",
        "stream_path":prefix+"stream.mp4","cover_path":prefix+"art.jpg" if record["cover"] else "",
        "formats":[{"label":"MP4 • compatible video (up to 480p)","extension":"mp4","path":prefix+"video.mp4","bytes":0},
                   {"label":"MP3 • extract audio if present","extension":"mp3","path":prefix+"audio.mp3","bytes":0}],
        "source":"Wikimedia Commons","source_url":record["source"]}

PROPS={"prop":"imageinfo","iiprop":"url|mime|size|extmetadata","iiurlwidth":480,"iiextmetadatafilter":"LicenseShortName|LicenseUrl|Artist|ImageDescription|Restrictions"}

@lru_cache(maxsize=128)
def _search(query,bucket):
    words=" ".join(re.findall(r"[\w'-]+",query,flags=re.UNICODE))[:120]
    if EXCLUDED.search(words):return []
    term=(words+" music" if words else "music performance")+" filetype:video"
    pages=api(generator="search",gsrsearch=term,gsrnamespace=6,gsrlimit=24,**PROPS)
    result=[]
    for page in sorted(pages,key=lambda p:p.get("index",999)):
        record=normalize(page)
        if record:result.append(catalog_item(record))
    return result
def search(query):return _search(query,int(monotonic()//120))

def record_for(pid):
    pages=api(pageids=pid,**PROPS)
    if not pages:raise HTTPException(404,"Source not found")
    record=normalize(pages[0])
    if not record or str(record["pageid"])!=str(pid):raise HTTPException(403,"Source rights or availability changed")
    return record

def fetch_video(record,destination):
    address=record["original"]
    if not fixed_upload(address):raise HTTPException(403,"Unsupported source")
    req=urllib.request.Request(address,headers={"User-Agent":UA,"Accept":"video/*, application/octet-stream"})
    deadline=monotonic()+40
    with OPENER.open(req,timeout=8) as response,open(destination,"wb") as f:
        if response.headers.get_content_type() not in ("video/webm","video/ogg","video/mp4","application/ogg","application/octet-stream"):
            raise HTTPException(502,"Provider response is not video")
        size=0
        while True:
            block=response.read(65536)
            if not block:break
            size+=len(block)
            if size>MAX_MEDIA or monotonic()>deadline:raise HTTPException(413,"Source exceeds testing limits")
            f.write(block)
        if not size:raise HTTPException(502,"Empty source")

def convert(record,ext):
    if not DOWNLOAD_SLOT.acquire(blocking=False):raise HTTPException(503,"Media preparation busy; retry shortly")
    folder=tempfile.mkdtemp(prefix="ibounce-commons-")
    source=os.path.join(folder,"source")
    dest=os.path.join(folder,"media."+ext)
    handed=False
    try:
        fetch_video(record,source)
        probe=json.loads(subprocess.check_output(["ffprobe","-v","error","-protocol_whitelist","file,pipe","-show_entries","format=duration:stream=codec_type,codec_name,width,height","-of","json",source],timeout=10))
        duration=float(probe.get("format",{}).get("duration") or 0)
        if duration<=0 or duration>MAX_DURATION:raise HTTPException(413,"Source duration exceeds testing limit")
        streams=probe.get("streams",[])
        video=next((s for s in streams if s.get("codec_type")=="video"),None)
        audio=next((s for s in streams if s.get("codec_type")=="audio"),None)
        if not video:raise HTTPException(415,"Source contains no video")
        if ext=="mp3" and not audio:raise HTTPException(415,"This video has no audio track")
        attribution=f"Creator: {record['artist']}; Source: {record['source']}; License: {record['license_name']} {record['license_url']}; Modified: {'audio extracted to MP3' if ext=='mp3' else 'converted to MP4'}"
        cmd=["ffmpeg","-nostdin","-v","error","-y","-threads","1","-protocol_whitelist","file,pipe","-i",source]
        if ext=="mp3":
            cmd+=["-map","0:a:0","-vn","-c:a","libmp3lame","-b:a","128k"]
        else:
            cmd+=["-map","0:v:0","-map","0:a:0?","-vf","scale=-2:trunc(min(ih\\,480)/2)*2","-c:v","libx264","-threads","1","-preset","ultrafast","-crf","25","-pix_fmt","yuv420p","-c:a","aac","-b:a","128k","-movflags","+faststart"]
        cmd+=["-metadata","title="+record["title"],"-metadata","artist="+record["artist"],"-metadata","comment="+attribution,"-metadata","copyright="+record["license_name"]+" "+record["license_url"],dest]
        subprocess.run(cmd,timeout=60,check=True)
        if not os.path.isfile(dest) or not 0<os.path.getsize(dest)<=40*1024*1024:raise HTTPException(413,"Converted file exceeds testing limit")
        response=FileResponse(dest,media_type="audio/mpeg" if ext=="mp3" else "video/mp4",
            filename="commons-"+str(record["pageid"])+"."+ext,background=BackgroundTask(shutil.rmtree,folder,ignore_errors=True),
            headers={"Cache-Control":"no-store","X-Content-Type-Options":"nosniff"})
        handed=True
        return response
    except (subprocess.SubprocessError,ValueError,TypeError):
        raise HTTPException(502,"Media preparation failed")
    finally:
        DOWNLOAD_SLOT.release()
        if not handed:shutil.rmtree(folder,ignore_errors=True)

def media(name):
    match=PATH_RE.fullmatch(name)
    if not match or not enabled():raise HTTPException(404,"Commons provider unavailable")
    pid,action=match.groups()
    try:
        record=record_for(pid)
        if action=="stream.mp4":
            # VideoView receives the real source; WebM support varies by device.
            return RedirectResponse(record["original"],status_code=307,headers={"Cache-Control":"no-store"})
        if action=="art.jpg":
            if not record["cover"]:raise HTTPException(404,"Artwork unavailable")
            raw,mime=read(record["cover"],2*1024*1024,"image/*")
            if mime not in ("image/jpeg","image/png","image/webp"):raise HTTPException(415,"Artwork unsupported")
            return Response(raw,media_type=mime,headers={"Cache-Control":"public, max-age=120","X-Content-Type-Options":"nosniff"})
        return convert(record,"mp3" if action=="audio.mp3" else "mp4")
    except HTTPException:raise
    except Exception:raise HTTPException(503,"Commons provider unavailable")

"""YouTube discovery metadata only; no media retrieval or file downloads."""
import os, re, json, html, urllib.parse, urllib.request, urllib.error, threading
from functools import lru_cache
from time import monotonic
from fastapi import HTTPException
from audius_provider import NoRedirect
API="https://www.googleapis.com/youtube/v3"
ID=re.compile(r"^[A-Za-z0-9_-]{11}$")
OPENER=urllib.request.build_opener(NoRedirect())
SLOTS=threading.BoundedSemaphore(3)
def enabled():
    return bool(os.getenv("YOUTUBE_API_KEY","").strip())
def request(resource,**params):
    key=os.getenv("YOUTUBE_API_KEY","").strip()
    if not key:raise HTTPException(503,"YouTube search not configured")
    if not SLOTS.acquire(blocking=False):raise HTTPException(503,"Search busy")
    try:
        query=urllib.parse.urlencode({**params,"key":key})
        req=urllib.request.Request(API+"/"+resource+"?"+query,headers={"Accept":"application/json","User-Agent":"iBOUNCE-MUSIX/1.3"})
        with OPENER.open(req,timeout=8) as response:
            body=response.read(2*1024*1024+1)
            if len(body)>2*1024*1024:raise HTTPException(502,"Invalid provider response")
        data=json.loads(body)
        if not isinstance(data,dict) or "error" in data:raise HTTPException(502,"YouTube search unavailable")
        return data
    except urllib.error.HTTPError as err:
        # Never expose exception URLs, which contain the server API key.
        code=err.code;err.close()
        raise HTTPException(503 if code in (403,429,500,502,503) else 502,
                            "YouTube API unavailable or quota exhausted")
    except HTTPException:raise
    except Exception:raise HTTPException(503,"YouTube service unavailable")
    finally:SLOTS.release()

def thumbnail(snippet):
    thumbs=snippet.get("thumbnails") or {}
    choice=thumbs.get("medium") or thumbs.get("default") or thumbs.get("high") or {}
    u=choice.get("url","")
    try:
        x=urllib.parse.urlsplit(u)
        if x.scheme=="https" and x.hostname in ("i.ytimg.com","img.youtube.com") and x.port in (None,443) and not x.username and not x.password:return u
    except (ValueError,TypeError):pass
    return ""

@lru_cache(maxsize=128)
def _search(q,order,region,bucket):
    params={"part":"snippet","type":"video","videoCategoryId":"10","videoEmbeddable":"true",
        "videoSyndicated":"true","safeSearch":"strict","maxResults":20,"q":q or "African music official music video",
        "order":"date" if order=="latest" else "relevance","regionCode":region}
    found=request("search",**params)
    items=[]
    for row in found.get("items",[]):
        ident=(row.get("id") or {}).get("videoId")
        if not isinstance(ident,str) or not ID.fullmatch(ident):continue
        snippet=row.get("snippet") or {}
        title=html.unescape(str(snippet.get("title","")))
        channel=html.unescape(str(snippet.get("channelTitle","")))
        if not title or not channel:continue
        items.append({"video_id":ident,"title":title,"channel":channel,"thumbnail":thumbnail(snippet),
            "published_at":str(snippet.get("publishedAt","")),"watch_url":"https://www.youtube.com/watch?v="+ident,
            "source":"YouTube","playback":"official_embed"})
    return items

def search(q,order):
    region=os.getenv("YOUTUBE_REGION","TZ").upper()
    if not re.fullmatch(r"[A-Z]{2}",region):region="TZ"
    return _search(q.strip(),order,region,int(monotonic()//120))

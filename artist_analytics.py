"""Read-only artist analytics. No OAuth credentials or analytics persist to disk."""
import base64
import hashlib
import json
import os
import re
import secrets
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from datetime import date, timedelta

from fastapi import APIRouter, Header, HTTPException, Query
from fastapi.responses import HTMLResponse
from audius_provider import NoRedirect

router = APIRouter(prefix="/v1/artist", tags=["Artist Studio"])
SCOPES = ("https://www.googleapis.com/auth/youtube.readonly", "https://www.googleapis.com/auth/yt-analytics.readonly")
AUTH = "https://accounts.google.com/o/oauth2/v2/auth"
TOKEN = "https://oauth2.googleapis.com/token"
REVOKE = "https://oauth2.googleapis.com/revoke"
DATA = "https://www.googleapis.com/youtube/v3/"
ANALYTICS = "https://youtubeanalytics.googleapis.com/v2/reports"
CALLBACK = "/v1/artist/oauth/callback"
OPENER = urllib.request.build_opener(NoRedirect())
LOCK = threading.RLock()
SESSIONS = {}
STATES = {}
MAX_SESSIONS = 256
PENDING_TTL = 8 * 60
SESSION_TTL = 45 * 60
REPORT_TTL = 30
CHANNEL = re.compile(r"^UC[A-Za-z0-9_-]{22}$")
VIDEO = re.compile(r"^[A-Za-z0-9_-]{11}$")
COUNTRY = re.compile(r"^[A-Z]{2}$")
TOTAL_METRICS = ("views", "estimatedMinutesWatched", "averageViewDuration", "averageViewPercentage",
                 "likes", "comments", "shares", "subscribersGained", "subscribersLost")
SLOTS = threading.BoundedSemaphore(6)

def settings():
    cid = os.getenv("YOUTUBE_ANALYTICS_CLIENT_ID", "").strip()
    secret = os.getenv("YOUTUBE_ANALYTICS_CLIENT_SECRET", "").strip()
    redirect = os.getenv("YOUTUBE_ANALYTICS_REDIRECT_URI", "").strip()
    try:
        u = urllib.parse.urlsplit(redirect)
        if cid.endswith(".apps.googleusercontent.com") and secret and u.scheme == "https" and u.hostname and not u.username and not u.password and u.path == CALLBACK and not u.query and not u.fragment:
            return cid, secret, redirect
    except ValueError:
        pass
    return None

def digest(s):
    return hashlib.sha256(s.encode()).hexdigest()

def purge(now):
    # Invoked under LOCK. No token disk persistence; expires even if user closes the app.
    for key, session in list(SESSIONS.items()):
        if session["expires"] <= now:
            STATES.pop(session.get("state"), None)
            SESSIONS.pop(key, None)

def session_key(authorization):
    if not authorization or not re.fullmatch(r"Bearer [A-Za-z0-9_-]{43}", authorization):
        raise HTTPException(401, "Artist Studio session required")
    return digest(authorization[7:])

def lookup(key):
    purge(time.monotonic())
    s = SESSIONS.get(key)
    if s is None:
        raise HTTPException(401, "Session expired. Reconnect your channel.")
    return s

def request_json(url, *, params=None, form=None, access=None):
    if not SLOTS.acquire(blocking=False):
        raise HTTPException(503, "Artist Studio is busy")
    try:
        if params: url += "?" + urllib.parse.urlencode(params)
        headers = {"Accept": "application/json", "User-Agent": "iBOUNCE-MUSIX/1.4"}
        if access: headers["Authorization"] = "Bearer " + access
        body = None
        if form is not None:
            headers["Content-Type"] = "application/x-www-form-urlencoded"
            body = urllib.parse.urlencode(form).encode()
        req = urllib.request.Request(url, data=body, headers=headers)
        with OPENER.open(req, timeout=8) as response:
            raw = response.read(1024 * 1024 + 1)
            if len(raw) > 1024 * 1024: raise HTTPException(502, "Invalid upstream response")
        result = json.loads(raw or b"{}")
        if not isinstance(result, dict) or "error" in result: raise HTTPException(502, "Provider request failed")
        return result
    except urllib.error.HTTPError as e:
        code = e.code
        e.close()
        # Never surface upstream response bodies or URLs containing codes/tokens.
        raise HTTPException(401 if code == 401 else 403 if code == 403 else 503 if code in (429,500,502,503,504) else 502, "Google service request failed")
    except HTTPException:
        raise
    except Exception:
        raise HTTPException(503, "Google service unavailable")
    finally:
        SLOTS.release()

@router.get("/status")
def status():
    return {"configured": settings() is not None, "source": "YouTube Analytics", "session_minutes": 45}

@router.post("/session")
def start():
    config = settings()
    if config is None: raise HTTPException(503, "Artist Studio is not configured")
    cid, _, redirect = config
    token = secrets.token_urlsafe(32)
    key = digest(token)
    state = secrets.token_urlsafe(32)
    verifier = secrets.token_urlsafe(48)
    challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).rstrip(b"=").decode()
    with LOCK:
        now = time.monotonic()
        purge(now)
        if len(SESSIONS) >= MAX_SESSIONS: raise HTTPException(503, "Too many active sessions; try again later")
        SESSIONS[key] = {"state": state, "verifier": verifier, "expires": now + PENDING_TTL, "status": "pending"}
        STATES[state] = key
    params = {"client_id": cid, "redirect_uri": redirect, "response_type": "code",
              "scope": " ".join(SCOPES), "state": state, "access_type": "online",
              "prompt": "select_account", "code_challenge": challenge, "code_challenge_method": "S256"}
    return {"session_token": token, "authorization_url": AUTH + "?" + urllib.parse.urlencode(params), "expires_in": PENDING_TTL}

def page(ok):
    headline = "Channel connected" if ok else "Connection not completed"
    message = "Return to Artist Studio in iBOUNCE MUSIX." if ok else "Return to Artist Studio and try again."
    return HTMLResponse(f"""<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Artist Studio</title><body style="background:#100b12;color:#fff;font-family:system-ui;padding:32px"><h1>{headline}</h1><p>{message}</p><p>Close this browser tab when you are ready.</p></body></html>""",
                        status_code=200 if ok else 400, headers={"Cache-Control":"no-store", "Referrer-Policy":"no-referrer", "Content-Security-Policy":"default-src 'none'; style-src 'unsafe-inline'; frame-ancestors 'none'"})

@router.get("/oauth/callback", include_in_schema=False)
def callback(state: str = Query("", max_length=200), code: str = Query("", max_length=2500), error: str = Query("", max_length=100)):
    config = settings()
    if not config: return page(False)
    with LOCK:
        purge(time.monotonic())
        key = STATES.pop(state, None)
        s = SESSIONS.get(key) if key else None
        if not s or s["status"] != "pending": return page(False)
        s["status"] = "connecting"
        verifier = s.pop("verifier")
    if error or not code:
        with LOCK:
            if SESSIONS.get(key) is s: s["status"] = "denied"
        return page(False)
    access = None
    try:
        cid, secret, redirect = config
        exchange = request_json(TOKEN, form={"code":code,"client_id":cid,"client_secret":secret,"redirect_uri":redirect,
                                             "grant_type":"authorization_code","code_verifier":verifier})
        if exchange.get("token_type", "").lower() != "bearer": raise ValueError()
        access = exchange.get("access_token")
        if not isinstance(access, str) or not access: raise ValueError()
        scopes = set(str(exchange.get("scope", "")).split())
        if not set(SCOPES).issubset(scopes): raise ValueError()
        lifetime = min(SESSION_TTL, int(exchange.get("expires_in", 0)) - 30)
        if lifetime <= 0: raise ValueError()
        response = request_json(DATA+"channels", params={"part":"snippet","mine":"true","maxResults":1}, access=access)
        found = response.get("items", [])
        if not found: raise ValueError()
        channel = found[0].get("id", "")
        if not CHANNEL.fullmatch(channel): raise ValueError()
        title = str(found[0].get("snippet", {}).get("title", "Your channel"))[:200]
        with LOCK:
            if SESSIONS.get(key) is not s or s["expires"] <= time.monotonic(): return page(False)
            s.update(status="connected", access=access, channel_id=channel, channel_title=title,
                     expires=time.monotonic()+lifetime, cache={}, busy=False)
        return page(True)
    except Exception:
        with LOCK:
            if SESSIONS.get(key) is s: s["status"] = "denied"
        return page(False)

@router.get("/session")
def check(authorization: str | None = Header(default=None)):
    key = session_key(authorization)
    with LOCK:
        s = lookup(key)
        result = {"status":s["status"]}
        if s["status"] == "connected":
            result["channel"] = {"id":s["channel_id"],"title":s["channel_title"]}
            result["expires_in"] = max(0, int(s["expires"]-time.monotonic()))
        return result

def rows(data):
    columns = [str(c.get("name", "")) for c in data.get("columnHeaders", []) if isinstance(c, dict)]
    return [dict(zip(columns, row)) for row in data.get("rows", []) if isinstance(row, list) and len(row) == len(columns)]

def report(access, channel, start_date, end_date, metrics, **extra):
    params = {"ids":"channel=="+channel, "startDate":start_date, "endDate":end_date, "metrics":",".join(metrics), **extra}
    return rows(request_json(ANALYTICS, params=params, access=access))

def optional_report(access, channel, start_date, end_date, metrics, **extra):
    try: return report(access, channel, start_date, end_date, metrics, **extra)
    except HTTPException: return None

@router.get("/dashboard")
def dashboard(days: int = Query(30), authorization: str | None = Header(default=None)):
    if days not in (7,30,90): raise HTTPException(400, "Choose 7, 30 or 90 days")
    key = session_key(authorization)
    with LOCK:
        s = lookup(key)
        if s["status"] != "connected": raise HTTPException(409, "Channel not connected")
        now = time.monotonic()
        cached = s["cache"].get(days)
        if cached and now-cached[0] < REPORT_TTL: return cached[1]
        if s["busy"]: raise HTTPException(429, "Report already loading")
        s["busy"] = True
        access, channel, title = s["access"], s["channel_id"], s["channel_title"]
    try:
        end = date.today()-timedelta(days=1)
        start_date, end_date = (end-timedelta(days=days-1)).isoformat(), end.isoformat()
        total = report(access, channel, start_date, end_date, TOTAL_METRICS)
        with ThreadPoolExecutor(max_workers=3) as pool:
            daily = pool.submit(optional_report,access,channel,start_date,end_date,("views",),dimensions="day",sort="day")
            countries = pool.submit(optional_report,access,channel,start_date,end_date,("views",),dimensions="country",sort="-views",maxResults=5)
            videos = pool.submit(optional_report,access,channel,start_date,end_date,("views","estimatedMinutesWatched"),dimensions="video",sort="-views",maxResults=5)
            daily, countries, videos = daily.result(), countries.result(), videos.result()
        if countries is not None:
            countries = [row for row in countries if COUNTRY.fullmatch(str(row.get("country","")))]
        if videos is not None:
            videos = [row for row in videos if VIDEO.fullmatch(str(row.get("video","")))]
            if videos:
                try:
                    labels = request_json(DATA+"videos",params={"part":"snippet","id":",".join(v["video"] for v in videos)},access=access)
                    names = {r["id"]:str(r.get("snippet",{}).get("title",r["id"]))[:200] for r in labels.get("items",[]) if "id" in r}
                    for v in videos: v["title"] = names.get(v["video"],v["video"])
                except HTTPException: pass
        result = {"source":"YouTube Analytics", "channel":{"id":channel,"title":title},"start_date":start_date,"end_date":end_date,
                  "totals":total[0] if total else None,"daily":daily,"countries":countries,"top_videos":videos}
        with LOCK:
            if SESSIONS.get(key) is not s or s["expires"]<=time.monotonic(): raise HTTPException(401, "Session expired")
            s["cache"][days] = (time.monotonic(),result)
        return result
    finally:
        with LOCK:
            if SESSIONS.get(key) is s: s["busy"] = False

@router.post("/disconnect")
def disconnect(authorization: str | None = Header(default=None)):
    key = session_key(authorization)
    with LOCK:
        s = SESSIONS.pop(key, None)
        if s: STATES.pop(s.get("state"), None)
    revoked = None
    if s and s.get("access"):
        try: request_json(REVOKE,form={"token":s["access"]}); revoked = True
        except HTTPException: revoked = False
    return {"disconnected":True, "google_revoked":revoked}

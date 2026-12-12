import os
import time
import unittest
from unittest.mock import patch
from urllib.parse import urlsplit, parse_qs

from fastapi.testclient import TestClient
from main import app
import artist_analytics as a

class ArtistTests(unittest.TestCase):
    def setUp(self):
        self.client=TestClient(app)
        self.config=patch.dict(os.environ,{"YOUTUBE_ANALYTICS_CLIENT_ID":"test.apps.googleusercontent.com","YOUTUBE_ANALYTICS_CLIENT_SECRET":"local-test","YOUTUBE_ANALYTICS_REDIRECT_URI":"https://example.com/v1/artist/oauth/callback"})
        self.config.start()
        self.addCleanup(self.config.stop)
        with a.LOCK: a.SESSIONS.clear(); a.STATES.clear()
    def begin(self):
        resp=self.client.post("/v1/artist/session")
        self.assertEqual(resp.status_code,200)
        self.assertEqual(resp.headers["cache-control"],"no-store")
        j=resp.json()
        query=parse_qs(urlsplit(j["authorization_url"]).query)
        self.assertNotIn(j["session_token"],j["authorization_url"])
        self.assertEqual(set(query["scope"][0].split()),set(a.SCOPES))
        self.assertEqual(query["code_challenge_method"],["S256"])
        return {"Authorization":"Bearer "+j["session_token"]},query["state"][0]
    def google(self,url,params=None,form=None,access=None):
        if url==a.TOKEN:
            self.assertTrue(form["code_verifier"])
            return {"access_token":form["code"],"token_type":"Bearer","scope":" ".join(a.SCOPES),"expires_in":3600}
        channel="UC"+"A"*22 if access=="first" else "UC"+"B"*22
        if url==a.DATA+"channels":return {"items":[{"id":channel,"snippet":{"title":access}}]}
        if url==a.ANALYTICS:
            self.assertEqual(params["ids"],"channel=="+channel)
            cols=params.get("dimensions","").split(",") if params.get("dimensions") else []
            cols+=params["metrics"].split(",")
            values={"day":"2026-12-01","video":"abcdefghijk","country":"TZ","views":123}
            return {"columnHeaders":[{"name":x} for x in cols],"rows":[[values.get(x,12) for x in cols]]}
        if url==a.DATA+"videos":return {"items":[{"id":"abcdefghijk","snippet":{"title":"Example song"}}]}
        if url==a.REVOKE:return {}
        raise AssertionError(url)
    def test_isolated_sessions_and_reports(self):
        with patch.object(a,"request_json",side_effect=self.google):
            first,s1=self.begin(); second,s2=self.begin()
            for auth,state,code in [(first,s1,"first"),(second,s2,"second")]:
                resp=self.client.get("/v1/artist/oauth/callback",params={"state":state,"code":code})
                self.assertEqual(resp.status_code,200)
                self.assertEqual(self.client.get("/v1/artist/session",headers=auth).json()["channel"]["title"],code)
                report=self.client.get("/v1/artist/dashboard?days=7",headers=auth)
                self.assertEqual(report.status_code,200)
                self.assertEqual(report.json()["totals"]["views"],123)
                self.assertEqual(report.json()["top_videos"][0]["title"],"Example song")
                self.assertNotIn("access_token",report.text)
            self.assertEqual(self.client.get("/v1/artist/oauth/callback",params={"state":s1,"code":"first"}).status_code,400)
            self.assertTrue(self.client.post("/v1/artist/disconnect",headers=first).json()["google_revoked"])
            self.assertEqual(self.client.get("/v1/artist/dashboard",headers=first).status_code,401)
            self.assertEqual(self.client.get("/v1/artist/dashboard",headers=second).status_code,200)
    def test_denied_and_expired(self):
        auth,state=self.begin()
        self.assertEqual(self.client.get("/v1/artist/oauth/callback",params={"state":"invalid","code":"a"}).status_code,400)
        self.assertEqual(self.client.get("/v1/artist/dashboard",headers=auth).status_code,409)
        self.assertEqual(self.client.get("/v1/artist/oauth/callback",params={"state":state,"error":"access_denied"}).status_code,400)
        self.assertEqual(self.client.get("/v1/artist/session",headers=auth).json()["status"],"denied")
        with a.LOCK:
            for s in a.SESSIONS.values():s["expires"]=time.monotonic()-1
        self.assertEqual(self.client.get("/v1/artist/session",headers=auth).status_code,401)
    def test_unconfigured_and_invalid(self):
        self.assertEqual(self.client.get("/v1/artist/dashboard").status_code,401)
        self.assertEqual(self.client.get("/v1/artist/dashboard?days=1").status_code,400)
        with patch.dict(os.environ,{"YOUTUBE_ANALYTICS_CLIENT_SECRET":""}):
            self.assertFalse(self.client.get("/v1/artist/status").json()["configured"])
            self.assertEqual(self.client.post("/v1/artist/session").status_code,503)
    def test_rows_no_data(self):
        self.assertEqual(a.rows({"columnHeaders":[{"name":"views"}]}),[])

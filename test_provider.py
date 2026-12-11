"""Run with python -m unittest -v after copying into existing backend."""
import unittest
from unittest.mock import patch
import os, json, shutil
from pathlib import Path
from fastapi.testclient import TestClient
import audius_provider as p
from main import app

ROW={"id":"Ab12","title":"Test release","user":{"name":"Test artist"},"duration":120,"genre":"Afrobeats","is_streamable":True,"downloadable":True,"orig_filename":"recording.mp3","license":"cc-by","is_stream_gated":False,"is_download_gated":False}
class ProviderTests(unittest.TestCase):
    def setUp(self):
        self.client=TestClient(app,follow_redirects=False)
        self.env=patch.dict(os.environ,{"AUDIUS_ENABLED":"true"});self.env.start()
        p._search.cache_clear()
    def tearDown(self):self.env.stop();p._search.cache_clear()
    def test_catalog(self):
        with patch.object(p,"read_url",return_value=(json.dumps({"data":[ROW,{**ROW,"id":"blocked","is_stream_gated":True}]}).encode(),"application/json")):
            r=self.client.get("/v1/catalog?q=Test").json()
            self.assertEqual(r["providers"]["audius"],"ok")
            self.assertEqual(len(r["items"]),1);self.assertEqual(r["items"][0]["formats"][0]["extension"],"mp3")
    def test_missing_download_permission(self):
        self.assertEqual(p.item({**ROW,"downloadable":False})["formats"],[])
        self.assertEqual(p.item({**ROW,"is_download_gated":True})["formats"],[])
        self.assertEqual(p.item({**ROW,"access":{"stream":True,"download":False}})["formats"],[])
    def test_stream_redirect(self):
        with patch.object(p,"track",return_value=ROW):
            r=self.client.get("/media/audius-Ab12-stream.mp3")
            self.assertEqual(r.status_code,307)
            self.assertTrue(r.headers["location"].startswith(p.BASE+"/tracks/Ab12/stream?"))
    def test_download_recheck(self):
        with patch.object(p,"track",return_value={**ROW,"downloadable":False}):
            self.assertEqual(self.client.get("/media/audius-Ab12-download.mp3").status_code,403)
    def test_native_file(self):
        fixture=Path(__file__).parent/"media"/"maroon-pulse-128.mp3"
        with patch.object(p,"track",return_value=ROW), patch.object(p,"download_file",side_effect=lambda i,d:shutil.copyfile(fixture,d)):
            r=self.client.get("/media/audius-Ab12-download.mp3")
            self.assertEqual(r.status_code,200);self.assertEqual(r.content,fixture.read_bytes())
    def test_conversion_if_licensed(self):
        fixture=Path(__file__).parent/"media"/"maroon-pulse.m4a"
        with patch.object(p,"track",return_value={**ROW,"orig_filename":"recording.flac"}),patch.object(p,"download_file",side_effect=lambda i,d:shutil.copyfile(fixture,d)):
            r=self.client.get("/media/audius-Ab12-download.mp3")
            self.assertEqual(r.status_code,200);self.assertIn("audio/mpeg",r.headers["content-type"])
    def test_unlicensed_conversion_denied(self):
        fixture=Path(__file__).parent/"media"/"maroon-pulse.m4a"
        with patch.object(p,"track",return_value={**ROW,"license":None,"orig_filename":None}),patch.object(p,"download_file",side_effect=lambda i,d:shutil.copyfile(fixture,d)):
            self.assertEqual(self.client.get("/media/audius-Ab12-download.mp3").status_code,415)
    def test_provider_failure_local_preserved(self):
        with patch.object(p,"search",side_effect=TimeoutError):
            r=self.client.get("/v1/catalog").json()
            self.assertEqual(r["providers"]["audius"],"unavailable");self.assertEqual(len(r["items"]),2)
    def test_no_external_fetch_for_wrong_host(self):
        self.assertFalse(p.safe_provider_url("https://audius.co.attacker.test/x"))
        self.assertFalse(p.safe_provider_url("http://api.audius.co/x"))
        self.assertFalse(p.safe_provider_url("https://127.0.0.1/x"))
    def test_disabled(self):
        with patch.dict(os.environ,{"AUDIUS_ENABLED":"false"}):
            self.assertEqual(self.client.get("/media/audius-Ab12-stream.mp3").status_code,404)

if __name__=="__main__":unittest.main()

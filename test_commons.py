import os, json, shutil, tempfile, unittest, subprocess
from pathlib import Path
from unittest.mock import patch
from fastapi.testclient import TestClient
import commons_provider as c
from main import app
PAGE={"pageid":123,"title":"File:Original music performance.webm","imageinfo":[{"url":"https://upload.wikimedia.org/wikipedia/commons/a/aa/music.webm","mime":"video/webm","size":123456,"duration":16,"thumburl":"https://upload.wikimedia.org/wikipedia/commons/thumb/a/aa/music.webm/480px-music.webm.jpg","extmetadata":{"LicenseShortName":{"value":"CC BY 4.0"},"LicenseUrl":{"value":"https://creativecommons.org/licenses/by/4.0/"},"Artist":{"value":"<b>Test artist</b>"},"ImageDescription":{"value":"Original music performance"},"Restrictions":{"value":""}}}]}
class CommonsTests(unittest.TestCase):
    def setUp(self):
        self.client=TestClient(app,follow_redirects=False)
        self.env=patch.dict(os.environ,{"COMMONS_ENABLED":"true","AUDIUS_ENABLED":"false"});self.env.start()
        c._search.cache_clear()
    def tearDown(self):self.env.stop();c._search.cache_clear()
    def test_catalog(self):
        with patch.object(c,"api",return_value=[PAGE]):
            r=self.client.get("/v1/catalog?q=music&filter=video").json()
            self.assertEqual(r["providers"]["commons"],"ok")
            self.assertEqual(len(r["items"]),1)
            self.assertEqual([x["extension"] for x in r["items"][0]["formats"]],["mp4","mp3"])
    def test_license_and_host_fail_closed(self):
        for field,value in [("LicenseShortName","CC BY-NC"),("LicenseUrl","https://attacker.test"),("Restrictions","personality rights")]:
            row=json.loads(json.dumps(PAGE));row["imageinfo"][0]["extmetadata"][field]={"value":value}
            self.assertIsNone(c.normalize(row))
        row=json.loads(json.dumps(PAGE));row["imageinfo"][0]["url"]="https://upload.wikimedia.org.evil.test/wikipedia/commons/foo"
        self.assertIsNone(c.normalize(row))
    def test_no_arbitrary_url(self):
        self.assertFalse(c.fixed_upload("http://upload.wikimedia.org/wikipedia/commons/a"))
        self.assertFalse(c.fixed_upload("https://localhost/wikipedia/commons/a"))
        self.assertFalse(c.fixed_upload("https://upload.wikimedia.org.evil.test/wikipedia/commons/a"))
    def test_stream_and_credits(self):
        with patch.object(c,"api",return_value=[PAGE]):
            r=self.client.get("/media/commons-123-stream.mp4");self.assertEqual(r.status_code,307)
            self.assertEqual(r.headers["location"],PAGE["imageinfo"][0]["url"])
            self.assertEqual(self.client.get("/v1/credits/123").json()["artist"],"Test artist")
    def test_recheck_revoked(self):
        with patch.object(c,"api",return_value=[]):
            r=self.client.get("/media/commons-123-audio.mp3");self.assertEqual(r.status_code,404)
    def test_actual_audio_extraction_and_attribution(self):
        fixture=Path(__file__).parent/"media"/"maroon-pulse-360.mp4"
        with patch.object(c,"api",return_value=[PAGE]),patch.object(c,"fetch_video",side_effect=lambda r,d:shutil.copyfile(fixture,d)):
            response=self.client.get("/media/commons-123-audio.mp3")
        self.assertEqual(response.status_code,200)
        with tempfile.NamedTemporaryFile(suffix=".mp3") as f:
            f.write(response.content);f.flush()
            data=json.loads(subprocess.check_output(["ffprobe","-v","error","-show_entries","format_tags=artist,comment:stream=codec_name","-of","json",f.name]))
            self.assertEqual(data["streams"][0]["codec_name"],"mp3")
            self.assertIn("Test artist",data["format"]["tags"]["artist"])
            self.assertIn("audio extracted",data["format"]["tags"]["comment"])
    def test_actual_video_conversion(self):
        fixture=Path(__file__).parent/"media"/"maroon-pulse-720.mp4"
        with patch.object(c,"api",return_value=[PAGE]),patch.object(c,"fetch_video",side_effect=lambda r,d:shutil.copyfile(fixture,d)):
            response=self.client.get("/media/commons-123-video.mp4")
        self.assertEqual(response.status_code,200)
        with tempfile.NamedTemporaryFile(suffix=".mp4") as f:
            f.write(response.content);f.flush()
            data=json.loads(subprocess.check_output(["ffprobe","-v","error","-show_entries","stream=codec_name,height","-of","json",f.name]))
            self.assertEqual(data["streams"][0]["codec_name"],"h264")
            self.assertLessEqual(data["streams"][0]["height"],480)
    def test_failure_preserves_local(self):
        with patch.object(c,"search",side_effect=TimeoutError):
            r=self.client.get("/v1/catalog").json()
            self.assertEqual(r["providers"]["commons"],"unavailable")
            self.assertEqual(len(r["items"]),2)
    def test_disabled(self):
        with patch.dict(os.environ,{"COMMONS_ENABLED":"false"}):
            self.assertEqual(self.client.get("/media/commons-123-video.mp4").status_code,404)
if __name__=="__main__":unittest.main()

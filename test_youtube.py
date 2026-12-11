import os,unittest
from unittest.mock import patch
from fastapi.testclient import TestClient
from main import app
import youtube_provider as y
ROW={"id":{"videoId":"aBcDeFgHiJ1"},"snippet":{"title":"Song &amp; Artist","channelTitle":"Official channel","thumbnails":{"medium":{"url":"https://i.ytimg.com/vi/aBcDeFgHiJ1/mqdefault.jpg"}},"publishedAt":"2026-12-11T10:00:00Z"}}
class YouTubeTests(unittest.TestCase):
    def setUp(self):
        self.c=TestClient(app);self.env=patch.dict(os.environ,{"YOUTUBE_API_KEY":"test-key","YOUTUBE_REGION":"TZ"});self.env.start();y._search.cache_clear()
    def tearDown(self):self.env.stop();y._search.cache_clear()
    def test_search_metadata_only(self):
        with patch.object(y,"request",return_value={"items":[ROW,{"id":{"videoId":"bad"}}]}) as req:
            response=self.c.get("/v1/youtube/search?q=diamond&order=latest")
            self.assertEqual(response.status_code,200);item=response.json()["items"][0]
            self.assertEqual(item["title"],"Song & Artist");self.assertEqual(item["source"],"YouTube")
            self.assertNotIn("formats",item);self.assertNotIn("stream_path",item)
            args=req.call_args.kwargs
            self.assertEqual(args["order"],"date");self.assertEqual(args["safeSearch"],"strict")
            self.assertEqual(args["videoEmbeddable"],"true");self.assertEqual(args["regionCode"],"TZ")
    def test_not_configured(self):
        with patch.dict(os.environ,{"YOUTUBE_API_KEY":""}):
            self.assertFalse(self.c.get("/v1/youtube/status").json()["configured"])
            self.assertEqual(self.c.get("/v1/youtube/search").status_code,503)
    def test_bad_order(self):self.assertEqual(self.c.get("/v1/youtube/search?order=bad").status_code,422)
    def test_unsafe_thumbnail(self):
        self.assertEqual(y.thumbnail({"thumbnails":{"medium":{"url":"https://i.ytimg.com.evil.test/a"}}}),"")
    def test_no_youtube_download_route(self):
        self.assertEqual(self.c.get("/media/youtube-aBcDeFgHiJ1.mp3").status_code,404)
if __name__=="__main__":unittest.main()

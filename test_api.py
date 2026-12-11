import unittest
from fastapi.testclient import TestClient
from main import app
class CatalogTests(unittest.TestCase):
    def setUp(self): self.client=TestClient(app)
    def test_health(self): self.assertEqual(self.client.get('/health').json()['catalog_items'],2)
    def test_search_filter(self):
        result=self.client.get('/v1/catalog',params={'q':'maroon pulse','filter':'audio'}).json()['items']
        self.assertEqual(len(result),1); self.assertEqual(result[0]['kind'],'audio')
        self.assertEqual(len(self.client.get('/v1/catalog',params={'filter':'video'}).json()['items']),1)
        self.assertEqual(self.client.get('/v1/catalog',params={'q':'not found'}).json()['items'],[])
    def test_stream_range(self):
        item=self.client.get('/v1/catalog').json()['items'][0]
        res=self.client.get(item['stream_path'],headers={'Range':'bytes=0-1023'})
        self.assertEqual(res.status_code,206);self.assertEqual(len(res.content),1024)
        self.assertEqual(res.headers['content-range'].split()[0],'bytes')
    def test_formats_and_rights(self):
        for item in self.client.get('/v1/catalog').json()['items']:
            for fmt in item['formats']:
                res=self.client.get(fmt['path'])
                self.assertEqual(res.status_code,200)
                self.assertEqual(len(res.content),fmt['bytes'])
        self.assertEqual(self.client.get('/media/unknown.mp3').status_code,404)
        self.assertEqual(self.client.get('/media/../catalog.json').status_code,404)
if __name__=='__main__':unittest.main()

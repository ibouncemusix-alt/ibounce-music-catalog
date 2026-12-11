"""Import rights-cleared local audio/video and prepare real format variants offline.
Run with Python 3 and FFmpeg/ffprobe installed (no external URLs are retrieved).
"""
import argparse, json, re, subprocess, sys
from pathlib import Path
ROOT=Path(__file__).resolve().parent
MEDIA=ROOT/"media"; CATALOG=ROOT/"catalog.json"
p=argparse.ArgumentParser(description=__doc__)
p.add_argument("source",type=Path);p.add_argument("--id",required=True);p.add_argument("--title",required=True)
p.add_argument("--artist",required=True);p.add_argument("--category",default="New releases");p.add_argument("--license",required=True)
p.add_argument("--cover",type=Path);p.add_argument("--confirm-rights",action="store_true",help="Confirm permission for streaming, downloading and conversion of this source")
a=p.parse_args()
if not a.confirm_rights:p.error("Confirm you have these rights before importing a release.")
if not re.fullmatch(r"[a-z0-9][a-z0-9-]{0,60}",a.id):p.error("ID must be lowercase letters, numbers and hyphens")
if not a.source.is_file():p.error("Provide a local media file")
records=json.loads(CATALOG.read_text()) if CATALOG.exists() else []
if any(x["id"]==a.id for x in records):p.error("This release ID already exists")
probe=json.loads(subprocess.check_output(["ffprobe","-v","error","-show_streams","-show_format","-of","json",str(a.source)]))
audio=next((s for s in probe["streams"] if s["codec_type"]=="audio"),None)
video=next((s for s in probe["streams"] if s["codec_type"]=="video" and s.get("disposition",{}).get("attached_pic",0)==0),None)
if not audio and not video:p.error("No audio or video stream found")
created=[];formats=[]
def convert(name,opts,label=None,ext=None):
    path=MEDIA/name
    if path.exists():raise ValueError("File already exists: "+name)
    created.append(path)
    subprocess.run(["ffmpeg","-v","error","-n","-i",str(a.source),*opts,"-metadata","title="+a.title,"-metadata","artist="+a.artist,str(path)],check=True)
    if label:formats.append({"label":label,"extension":ext,"file":name})
    return name
MEDIA.mkdir(exist_ok=True)
try:
    stream=None;quality=""
    if audio:
        # Quality labels describe the encoding, not an increase in original source fidelity.
        stream=convert(a.id+".m4a",["-vn","-c:a","aac","-b:a","192k"],"M4A • AAC 192 kbps encoding","m4a")
        quality="AAC 192 kbps encoding"
        convert(a.id+"-128.mp3",["-vn","-c:a","libmp3lame","-b:a","128k"],"MP3 • 128 kbps encoding","mp3")
        convert(a.id+"-320.mp3",["-vn","-c:a","libmp3lame","-b:a","320k"],"MP3 • 320 kbps encoding","mp3")
    if video:
        h=int(video["height"]); heights=[n for n in (360,480,720,1080) if n<=h]
        if not heights:heights=[h-h%2]
        for height in heights:
            stream=convert(f"{a.id}-{height}.mp4",["-map","0:v:0","-map","0:a?","-vf",f"scale=-2:{height}","-c:v","libx264","-pix_fmt","yuv420p","-c:a","aac","-b:a","128k","-movflags","+faststart"],f"MP4 • {height}p","mp4")
            quality=f"{height}p"
    cover=""
    if a.cover:
        if not a.cover.is_file():raise ValueError("Cover file not found")
        cover=a.id+".png";path=MEDIA/cover
        if path.exists():raise ValueError("Cover already exists")
        created.append(path)
        subprocess.run(["ffmpeg","-v","error","-n","-i",str(a.cover),"-frames:v","1","-vf","scale=720:720:force_original_aspect_ratio=decrease",str(path)],check=True)
    record={"id":a.id,"title":a.title,"artist":a.artist,"category":a.category,"kind":"video" if video else "audio","license":a.license,"duration_ms":round(float(probe["format"]["duration"])*1000),"stream_file":stream,"stream_quality":quality,"cover_file":cover,"rights_confirmed":True,"stream_allowed":True,"download_allowed":True,"formats":formats}
    records.insert(0,record)
    tmp=CATALOG.with_suffix(".tmp");tmp.write_text(json.dumps(records,ensure_ascii=False,indent=2)+"\n",encoding="utf-8");tmp.replace(CATALOG)
    print("Imported:",a.title,"—",len(formats),"download formats")
except Exception as e:
    for path in created:path.unlink(missing_ok=True)
    print("Import failed:",e,file=sys.stderr);sys.exit(1)

"""Create original, clearly labeled, royalty-free-for-this-project demo media."""
import math, random, wave, struct, subprocess, json
from pathlib import Path
ROOT=Path(__file__).resolve().parent
M=ROOT/"media"; M.mkdir(exist_ok=True)
rng=random.Random(96); rate=44100; duration=16
notes=[220,261.63,329.63,392,246.94,293.66,349.23,440]
temp=M/"demo-source.wav"
with wave.open(str(temp),"wb") as w:
    w.setnchannels(1);w.setsampwidth(2);w.setframerate(rate)
    data=bytearray()
    for i in range(rate*duration):
        t=i/rate
        note=notes[int(t/.5)%len(notes)]
        beat=t%.5
        env=min(1,beat/.025)*math.exp(-beat*5)
        synth=(math.sin(2*math.pi*note*t)+.22*math.sin(2*math.pi*note*2*t))*env
        kick=math.sin(2*math.pi*(66*beat-17*beat*beat))*math.exp(-beat*25)*.7
        hat=rng.uniform(-1,1)*math.exp(-(t%.25)*65)*.12
        bass=math.sin(2*math.pi*notes[int(t/2)%len(notes)]/2*t)*.25
        value=int(max(-1,min(1,.42*synth+.48*kick+hat+bass))*24000)
        data.extend(struct.pack("<h",value))
    w.writeframes(data)
def run(*args):
    subprocess.run(["ffmpeg","-hide_banner","-loglevel","error","-y",*map(str,args)],check=True)
for br in (128,320):
    run("-i",temp,"-metadata","title=Maroon Pulse (Original Demo)","-metadata","artist=iBOUNCE MUSIX","-c:a","libmp3lame","-b:a",f"{br}k",M/f"maroon-pulse-{br}.mp3")
run("-i",temp,"-metadata","title=Maroon Pulse (Original Demo)","-metadata","artist=iBOUNCE MUSIX","-c:a","aac","-b:a","192k",M/"maroon-pulse.m4a")
for h in (360,720):
    run("-f","lavfi","-i",f"color=c=0x190b20:size={h*16//9 if h==360 else 1280}x{h}:rate=24","-i",temp,
        "-filter_complex",f"[1:a]showwaves=s={640 if h==360 else 1280}x{h}:mode=cline:colors=0xef397a:rate=24[wave];[0:v][wave]overlay=0:0:shortest=1[v]",
        "-map","[v]","-map","1:a","-t",duration,"-c:v","libx264","-pix_fmt","yuv420p","-c:a","aac","-b:a","128k","-movflags","+faststart",M/f"maroon-pulse-{h}.mp4")
temp.unlink()

from pathlib import Path
import struct, subprocess
root=Path(__file__).resolve().parents[1]
out=root/'app/src/androidTest/assets'
out.mkdir(parents=True,exist_ok=True)
for name in ['core.dts','ma.dts','truehd.thd','eac3']:
    src=root.parent/'SpaceIsoProbe/build'/name
    if name=='eac3':
        src=root/'app/build/sine.eac3'
        src.parent.mkdir(exist_ok=True,parents=True)
        subprocess.run(['ffmpeg','-v','error','-y','-f','lavfi','-i','sine=frequency=440:sample_rate=48000','-ac','6','-t','1','-c:a','eac3',str(src)],check=True)
    packets=subprocess.check_output(['ffprobe','-v','error','-show_entries','packet=size,pos','-of','csv=p=0',str(src)]).splitlines()
    with (out/(name+'.packets')).open('wb') as f,src.open('rb') as orig:
        for row in packets[:24]:
            size,pos=map(int,row.split(b','))
            orig.seek(pos)
            f.write(struct.pack('>I',size)+orig.read(size))

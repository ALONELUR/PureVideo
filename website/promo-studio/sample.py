import subprocess as sp,cv2 as c,numpy as np
from PIL import Image
def sample(f,times,out):
 a=[]
 for t in times:
  raw=sp.check_output(f'ffmpeg -loglevel error -ss {t} -i {f} -vf scale=in_color_matrix=bt709 -frames:v 1 -pix_fmt rgb24 -f rawvideo -'.split())
  v=np.frombuffer(raw,np.uint8).reshape(1080,1920,3)
  if t==15.44:Image.fromarray(v).save("poster.webp",quality=94)
  if t==3.1 and f=='fixed.mp4':Image.fromarray(v).save("photon.webp",quality=94)
  a.append(c.resize(v,(560,315),interpolation=c.INTER_AREA))
 for j in range(0,len(a),12):
  g=np.vstack([np.hstack(a[i:i+3]) for i in range(j,min(j+12,len(a)),3)])
  Image.fromarray(g).save(out+str(j)+'.jpg',quality=95)
sample('master.mp4',[0,.65,2.8,5,6.2,7.2,9.5,10.95,12.07,13.2,15.44,19.7,21.36,22.52,24.81,26.7,28.3,29.8,32.83,35.85,37.22,39.25,41.92,43.5],'qa')
sample('fixed.mp4',[.3,3.1,6.75],'ph')

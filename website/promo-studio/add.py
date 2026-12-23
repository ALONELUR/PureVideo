import os,film as f,cv2 as c,numpy as np,subprocess as sp
turbo_path='inputs/turbo.mp4' if os.path.exists('inputs/turbo.mp4') else 'turbo.mp4'
v=c.VideoCapture(turbo_path)
src=np.float32([[201,128],[1406,139],[1457,659],[143,646]])
dst=np.float32([[319,272],[1601,272],[1601,808],[319,808]])
M=c.getPerspectiveTransform(src,dst)
y,x=np.mgrid[0:700,0:1600]
mask=np.float32(np.clip(np.minimum.reduce([y,699-y,x,1599-x])/53,0,1));mask=mask*mask*(3-2*mask)
mask=c.cvtColor(mask,c.COLOR_GRAY2BGR)
p=sp.Popen('ffmpeg -v error -y -f rawvideo -s 1920x1080 -pix_fmt bgr24 -r 60 -i - -vf scale=out_color_matrix=bt709 -pix_fmt yuv420p -colorspace bt709 -color_trc bt709 -color_primaries bt709 -c:v libx264 -threads 5 -preset veryfast -crf 10 -g 120 cars.mp4'.split(),stdin=sp.PIPE)
last=-1;imgs=[]
for i in range(232):
 b=i/29;cut=int(b)
 start=[.79,1.99,3.06,6.43,8.48,10.86,13.75,14.55][cut]
 k=round((start+b%1*.48)*30)
 if k-last>10:v.set(1,k);last=k-1
 while k>last:
  ok,raw=v.read();last+=1
 a=c.multiply(raw[716:1416,240:1840],mask,dtype=c.CV_8U)
 a=c.warpPerspective(a,M,(1920,1080),flags=c.INTER_CUBIC)
 f.frame=np.zeros_like(a)
 w=[2270,2090,2410,2210,2110,2260,2330,2090][cut]+(b%1)*94
 f.place(a,960,540,w,ry=2*f.sin(b*1.4))
 if i<5:f.whip(.65*(1-i/5))
 if i>224:f.rush(((i-224)/8)**2)
 p.stdin.write(f.frame.tobytes())
 if i%29==12:imgs.append(c.resize(f.frame,(460,259)))
p.stdin.close();assert p.wait()==0
c.imwrite('add.jpg',np.vstack([np.hstack(imgs[j:j+2]) for j in range(0,8,2)]),[1,95])

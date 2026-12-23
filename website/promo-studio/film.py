import os,sys,glob,subprocess as sp,cv2 as c,numpy as np
from PIL import Image,ImageDraw,ImageFont
from math import *
from functools import lru_cache
c.setNumThreads(1)
root=os.environ['ROOT']+'/'
names=open('names').read().splitlines()
W,H=1920,1080
fps=60; B=60/124; N=round(84*fps*B)
cl=lambda x:max(0,min(1,x))
def ease(x):
 x=cl(x);return x*x*(3-2*x)
def out(x):return 1-(1-cl(x))**4
def spring(x):return 1-exp(-5*x)*cos(x*6)
def mul(a,k):return c.convertScaleAbs(a,alpha=max(0,k))
def blur(a,l):return c.GaussianBlur(a,(0,0),l) if l>.2 else a
def rect(a,r=20,line=0,feather=0):
 h,w=a.shape[:2];y,x=np.ogrid[:h,:w]
 d=np.hypot(np.maximum(abs(x-w/2+.5)-w/2+r,0),np.maximum(abs(y-h/2+.5)-h/2+r,0))
 m=np.clip((r-d)/max(1,feather),0,1)
 if line:a=c.add(a,np.uint8(line*np.clip(1-abs(d-r+1.3),0,1))[:,:,None].repeat(3,2))
 return np.dstack([a,np.uint8(255*m)])
@lru_cache(None)
def src(i):return c.imread(root+names[i],c.IMREAD_UNCHANGED)[:,:,:3].copy()
def crop(i,x,y,X,Y):return src(i)[y:Y,x:X].copy()
def unwarp(i,pts,w,h):
 return c.warpPerspective(src(i),c.getPerspectiveTransform(np.float32(pts),np.float32([(0,0),(w,0),(w,h),(0,h)])),(w,h))
def grade(a,k=1.12,black=8):
 return c.LUT(a,np.uint8(np.clip((np.arange(256)-black)*k,0,255)))
def glass(a):return grade(a,1.12,32)
def backdrop(a):
 a=c.resize(a,(120,68));return c.resize(blur(a,16),(420,240))
def place(a,x=960,y=540,w=1000,ry=0,rx=0,rz=0,op=1,defocus=0):
 global frame
 if op<.002 or w<.5:return
 h0,w0=a.shape[:2];h=w*h0/w0
 X=np.array([-.5,.5,.5,-.5])*w;Y=np.array([-.5,-.5,.5,.5])*h
 u,v,z=map(radians,(ry,rx,rz))
 Z=Y*sin(v)*cos(u)-X*sin(u)
 X,Y=X*cos(u)+Y*sin(v)*sin(u),Y*cos(v)
 sc=2300/(2300-Z)
 pts=np.float32([x+(X*cos(z)-Y*sin(z))*sc,y+(X*sin(z)+Y*cos(z))*sc]).T
 l,t=np.maximum(np.floor(pts.min(0)).astype(int)-2,0);r,d=np.minimum(np.ceil(pts.max(0)).astype(int)+2,[W,H])
 if l>=r or t>=d:return
 M=c.getPerspectiveTransform(np.float32([[0,0],[w0,0],[w0,h0],[0,h0]]),np.float32(pts-[l,t]))
 tmp=c.warpPerspective(a,M,(r-l,d-t))
 roi=frame[t:d,l:r]
 if defocus>.2:tmp=blur(tmp,defocus)
 if tmp.shape[2]==4:
  m=tmp[:,:,3]; rgb=c.cvtColor(tmp,c.COLOR_BGRA2BGR)
  if op<1:m=mul(m,op)
  m=c.cvtColor(m,c.COLOR_GRAY2BGR)
  c.add(c.multiply(rgb,m,scale=1/255),c.multiply(roi,c.bitwise_not(m),scale=1/255),dst=roi)
 else:c.addWeighted(roi,1-min(op,1),tmp,min(op,1),0,dst=roi)
pf=glob.glob('/System/Library/AssetsV2/*/*/AssetData/PingFang.ttc')[0]
@lru_cache(None)
def typeimg(s,size,weight,track):
 cn=not s.isascii() and any(ord(ch)>255 for ch in s)
 f=ImageFont.truetype(pf if cn else '/System/Library/Fonts/HelveticaNeue.ttc',size*2,index=([3,7,11] if cn else [0,10,1])[weight])
 img=Image.new('L',(int(f.getlength(s)+len(s)*(max(0,track)*2+10)+300),size*4))
 draw=ImageDraw.Draw(img);x=20
 for i,ch in enumerate(s):
  draw.text((x,size*2.4),ch,255,font=f,anchor='ls')
  x+=f.getlength(s[i:i+2])-f.getlength(s[i+1:i+2])+track*2
 m=np.array(img.crop(img.getbbox()));h,w=m.shape
 a=np.zeros((h,w,4),np.uint8);a[:,:,:3]=np.interp(np.arange(h)/h,[0,.38,.88,1],[253,255,191,213])[:,None,None];a[:,:,3]=m
 return c.resize(a,(round(w*.65),round(h*.65)),interpolation=c.INTER_AREA)
def txt(s,y,size,x=960,op=1,z=1,b=1,tr=0,ry=0):
 if op<=0:return
 a=typeimg(s,size,b,tr);place(a,x,y,a.shape[1]*z/1.3,ry=ry,op=op)
def streak(x,y,p=1,angle=0):
 if p<=0:return
 global frame
 a=c.getRotationMatrix2D((800,100),angle,1)
 a[:,2]+=[x-800,y-100]
 c.add(frame,mul(c.warpAffine(beam,a,(W,H)),p),dst=frame)
def env(bg,strength,t):
 global frame
 sc=1.15+.04*sin(t)
 frame=mul(c.warpAffine(bg,np.float32([[W*sc/420,0,-115+75*sin(t)],[0,H*sc/240,-85+45*cos(t)]]),(W,H),borderMode=c.BORDER_REFLECT),strength)
def whip(amount):
 global frame
 if amount<.01:return
 frame=c.blur(frame,(int(1+amount*135),3))
def rush(v):
 global frame
 if v<.01:return
 acc=frame.copy()
 for j in range(1,6):
  tx=c.warpAffine(frame,c.getRotationMatrix2D((960,540),0,1+j*.044*v),(W,H))
  c.addWeighted(acc,j/(j+1),tx,1/(j+1),0,dst=acc)
 frame=acc
Y,X=np.mgrid[-100:100,-800:800].astype(np.float32)
I=180*np.exp(-abs(Y)/1.7-(X/520)**2)+90*np.exp(-abs(Y)/12-(X/240)**2)+150*np.exp(-((X/37)**2+(Y/29)**2))
beam=np.uint8(np.minimum(255,I[:,:,None]*[1.12,1.03,.94]))
Y,X=np.mgrid[-1:1:240j,-1:1:420j].astype(np.float32)
R=np.hypot(X*1.78,Y)
studio=np.uint8(np.exp(-((Y+.42)**2*2.7+(X-.05)**2*2))[:,:,None]*[39,32,27])
icons=[c.imread(root+names[i],-1) for i in (7,8,9)]
iy,ix=np.mgrid[0:1024,0:1024].astype(np.float32)/1024
def logo(y,w,u,angle,separate,light):
 for i,a in enumerate(icons):
  q=a.copy()
  k=ix+.31*iy-light*1.8+.25+i*.065
  gloss=np.exp(-np.square(k*10))*(52+22*i)+np.exp(-np.square(k*2.9))*22
  if i==0:gloss+=np.exp(-np.square((np.hypot(ix-.5,iy-.5)-.491)*240))*109*np.exp(-k*k*3)
  q[:,:,:3]=c.add(mul(a[:,:,:3],u),np.uint8(gloss[:,:,None]*[1.08,1,.96]))
  place(q,960+(i-1)*w*separate,y+(1-i)*w*separate*.26,w*(1+.025*i),angle+i*separate*21,angle*.19,-angle*.095)
home=grade(crop(40,465,297,1427,835))
homebg=backdrop(home)
posters=[rect(grade(crop(i,x,y,x+131,y+198)),10,40) for i,x0,y in [(10,495,581),(24,495,570)] for x in [round(x0+151.35*j) for j in range(6)]]
navboxes=[(674,753),(767,1127),(1141,1173),(1186,1217)]
def navparts(i):
 return [rect(glass(crop(i,x,241,X,273)),16,43) for x,X in navboxes]
nav=navparts(40)
detailnav=navparts(33)
def navbar(items,x,y,w,u):
 for j,a in enumerate(items):
  q=out((u-.06*j)/.85)
  place(a,x+((sum(navboxes[j])/2)-946)*w/962,y-w*.321-46*(1-q),w*a.shape[1]/962,op=q)

# Keep the entire source UI, including the original title and rating rows.
home=rect(home,24,32)
detail=rect(grade(crop(33,465,297,1427,835)),24,32)
cast=rect(grade(crop(24,465,297,1427,835),1.12,13),24,32)
# Keep the selected edition consistent across the vertical pan.
cast[17:65,26:308,:3]=detail[466:514,26:308,:3]
scrollstrip=np.vstack([detail[:515,:,:3],cast[63:,:,:3]])
versions=[rect(glass(crop(11,x,767,x+132,809)),10,75) for x in (494,636)]
purple=backdrop(detail[:,:,:3])
ocean=grade(crop(5,344,317,1549,816),1.2,9)
blue=backdrop(ocean)
drawer=rect(glass(unwarp(5,[(1575,346),(1919,321),(1919,818),(1575,788)],345,466)),20,34)
mvcbar=rect(glass(crop(5,677,841,1217,958)),27,34)
watch=grade(crop(1,344,229,1549,904),1.18,19)
gold=backdrop(watch)
left=rect(glass(unwarp(1,[(0,316),(315,346),(315,790),(0,826)],315,473)),22,34)
right=glass(unwarp(1,[(1576,346),(1919,322),(1919,817),(1576,789)],343,466))
series=rect(glass(unwarp(4,[(0,316),(315,346),(315,790),(0,826)],315,473)),22,34)
anime=rect(grade(crop(4,344,229,1548,903)),20,30)
bar=rect(glass(crop(4,677,931,1216,1051)),25,36)
# Frame the storage summary and downloaded titles without the scenario hint.
offline=rect(glass(np.vstack([crop(37,469,300,1423,357),crop(37,469,375,1423,519)])),24,40)
rng=np.random.default_rng(122);dots=rng.uniform(0,1,(135,4))
if __name__=='__main__' and 'init' in sys.argv:
 c.imwrite('right.jpg',right);c.imwrite('bar.jpg',bar);c.imwrite('mvcbar.jpg',mvcbar)
 a=c.VideoCapture('fixed.mp4');a.set(1,94);Image.fromarray(c.cvtColor(a.read()[1],c.COLOR_BGR2RGB)).save(root+'website/public/assets/videos/photon-glow-poster.webp',quality=94)
 sys.exit()
for y,h in [(89,33),(141,102),(268,36),(368,34)]:
 right[y:y+h,9:]=(36,35,34)
for y in [105,285,385]:
 c.circle(right,(27,y),10,(86,84,82),-1,c.LINE_AA)
 c.line(right,(48,y),(110,y),(100,96,95),4,c.LINE_AA)
right[145:147,49:229]=75;right[161:163,49:301]=70;right[177:179,49:186]=69
right=rect(right,22,33)
s=series[:,:,:3].copy();s[:39,:135]=s[30,151];s[69:111,:225]=s[101,151]
s=c.copyMakeBorder(s,0,0,13,0,c.BORDER_REPLICATE)
s[:,0:13]=s[:,13:14]
for yy,ss in [(9,'选集   共 22 集'),(80,'播完自动连播下一集')]:
 im=Image.fromarray(s); ImageDraw.Draw(im).text((14,yy),ss,font=ImageFont.truetype(pf,14,7),fill=(231,232,234));s=np.array(im)
series=rect(s,21,34)
@lru_cache(None)
def dolby_mark():
 import resvg_py,re
 from pathlib import Path
 icons=Path(root+'website/src/components/icons.ts').read_text()
 svg=re.search(r'SVG_DOLBY_DOUBLE_D = `(.*?)`',icons,re.S).group(1)
 svg=svg.replace('<svg ', '<svg xmlns="http://www.w3.org/2000/svg" ').replace('currentColor','#fff')
 png=resvg_py.svg_to_bytes(svg_string=svg,width=440,height=280,skip_system_fonts=True)
 mark=c.imdecode(np.frombuffer(png,np.uint8),-1)
 x,y,w,h=c.boundingRect(mark[:,:,3])
 return c.resize(mark[y:y+h,x:x+w],(52,30),interpolation=c.INTER_AREA)
def badge(s,x,y,op):
 if op<.001:return
 mark=s in ('VISION','ATMOS')
 a=typeimg(s,38,2,.68)
 w=round(a.shape[1]*26/a.shape[0])
 if mark:
  place(dolby_mark(),x-(w+12)/2,y,52,op=op)
 place(a,x+(32 if mark else 0),y,w,op=op)
atlantis_path='inputs/atlantis.mp4' if os.path.exists('inputs/atlantis.mp4') else 'atlantis.mp4'
av=c.VideoCapture(atlantis_path)
avframe=-1
def atlantis(u):
 global avframe,araw
 k=round((.03+(u-2)*.778 if u<4 else (3.68+(u-4)*.84 if u<6 else 5.73+(u-6)*1.17))*30)
 if k<avframe or k-avframe>9:av.set(1,k);avframe=k-1
 while avframe<k:
  ok,araw=av.read();avframe+=1
 M=c.getPerspectiveTransform(np.float32([[201,128],[1406,139],[1457,659],[143,646]]),np.float32([[0,0],[1280,0],[1280,534],[0,534]]))
 return grade(c.warpPerspective(araw[716:1416,240:1840],M,(1280,534)),1.27,3)
def oceanplane(x,y,w,rot,u,op=1):
 if u>=2:
  a=atlantis(u)
  place(rect(a,34,0,13),x,y,w,rot,op=op)
  return
 a=ocean.copy()
 for px,py,depth,s in dots:
  xx=int(((px+u*.005*(1+depth))%1)*1200);yy=int(((py-u*.016*(1+depth))%1)*495)
  v=sin(py*pi)**2*(.5+.45*sin(s*64+u*2))
  if v>.12:c.circle(a,(xx,yy),round(depth**5*2),tuple(float(k) for k in (a[yy,xx]*(1-v)+np.array([255,241,208])*v)), -1,c.LINE_AA)
 place(rect(a,32,0,15),x,y,w,rot,op=op)
def rad(x):
 return c.resize(np.float32(np.clip((R-x)*3.8,0,1)),(W,H))
def fadebg(m):
 global frame
 frame=c.multiply(frame,c.cvtColor(m,c.COLOR_GRAY2BGR),dtype=c.CV_8U)
def glowframe(t):
 global dec,last,video
 k=min(251,round(t*30))
 if k<last or last<0 or k-last>10:
  dec.set(1,k);last=k-1
 while last<k:
  ok,video=dec.read();last+=1
 return c.transform(video,np.float32([[1.043,-.028,-.015],[-.118,1.172,-.054],[-.014,-.072,1.086]]))
dec=c.VideoCapture('fixed.mp4');last=-1
def render(n):
 global frame
 t=n/fps;b=t/B
 frame=np.zeros((H,W,3),np.uint8)
 if b<8:
  env(studio,.58+.23*sin(b),b*.45)
  a=out(b/4.5);lift=ease((b-2.3)/2.1);push=cl((b-7.14)/.86)**4
  logo(540-193*lift+193*push,870-279*a-241*lift+7500*push, .45+.55*out(b/2),-68+82*a-17*lift, .37*(1-a)+.038*sin(1.4*b),.2+.68*cl(b/4))
  streak(230+390*b,625-b*68,.96*(1-ease(b/3)),10)
  txt('PureVideo',612+60*(1-lift),164,op=ease((b-3.85)/.77)*(1-ease((b-6.8)/.65)),z=.89+.11*lift+.018*(b-5),b=2,tr=-6)
  txt('为 PICO Space Pro 而生',768,45,op=.91*ease((b-4)/1.15)*(1-ease((b-6.7)/.65)),tr=3)
  rush(push)
 elif b<12.5:
  u=b-8;l=spring(u/1.52);p=cl((u-3.87)/.63)**3
  env(homebg,.35,u*.58);w=1010+406*l+39*u+615*p;y=635-l*56-277*p
  place(home,960,y,w,ry=7*(1-l),rx=-21*(1-l))
  navbar(nav,960,y,w,u+.05)
  if u<.35:frame=c.addWeighted(frame,1,np.full_like(frame,165),(1-cl(u/.35))**3,0)
  rush(p*.48)
 elif b<14:
  u=(b-12.5)/1.5;env(purple,.37,u)
  for j,a in enumerate(posters):
   x=(j-2.6)*488-1430*(u*.55+.45*ease(u));d=x/1020
   if abs(d)<1.47:place(a,960+x,535+61*d*d,488/(1+.19*d*d),-26*d,3,rz=-d*2,defocus=max(0,abs(d)-.53)*4)
  whip(cl((u-.78)/.22)**2)
 elif b<18.5:
  u=b-14;q=out(u/.79);v=ease((u-2.58)/.8)
  env(purple,.36,u)
  x=960+645*(1-q);w=1390+49*u;y=581
  cut=round(v*(len(scrollstrip)-538))
  panel=detail if not v else cast if v==1 else rect(scrollstrip[cut:cut+538],24,32)
  place(panel,x,y,w,14*(1-q)+1.25*sin(1.6*u),-4*(1-q))
  navbar(detailnav,x,y,w,1)
  if 0<v<1:frame=c.blur(frame,(1,1+2*round(7*sin(pi*v))))
  whip(1-q)
 elif b<18.5:
  u=b-17;env(purple,.32,u);place(cast,1010-70*u,540+315*(1-out(u/.55)),1570+96*u,-8+7*u,5)
 elif b<20:
  u=b-18.5;env(purple,.35,u)
  place(detail,960,535,1680-175*u,ry=-9,op=.48,defocus=11)
  for j,a in enumerate(versions):
   q=out((u-.18*j)/.6);place(a,609+j*702,540+310*(1-q),636+45*u,8*(1-j*2),op=q)
 elif b<24:
  u=b-20;env(studio,.8,u)
  for j in range(12):
   d=(j%6-2.5);h=1 if j<6 else -1
   place(posters[j],960+d*348+h*(u-2)*58,540+h*(554+u*19),302,-d*8,-h*16,op=.52,defocus=2)
  v=ease((u-3.38)/.62)
  if u<1.5:
   txt('片库，一处看全',534,154,b=2,z=.88+.14*out(u)+u*.03,tr=1)
  else:
   for j,(label,x) in enumerate(zip(['Emby','Jellyfin','SMB','WebDAV','B 站','离线缓存'],[228,536,821,1123,1412,1689])):
    k=out((u-1.5+.21-j*.1)/.61)
    txt(label,540+(1-k)*87,65 if j!=5 else 58,x,k,z=.95+.032*(u-1.5),b=2,tr=-1)
  if v:fadebg(rad(v*3.7-.32));txt('纯黑幕布',540,157,op=ease((v-.45)/.55),z=.75+.23*v,b=2,tr=6)
 elif b<26:
  u=b-24;env(studio,.46*(1-u/2),u)
  txt('纯黑幕布',540,157,z=.98+.10*u,b=2,tr=6,op=1-ease((u-1.63)/.51))
  streak(290+900*u,700,.43*(1-ease(u/1.9)))
 elif b<44:
  u=b-26;a=out(u/2.2)
  v=glowframe(.04+u*.46)
  if u<2.3:
   env(backdrop(v),1.14,u)
   fadebg(rad(u*1.26-.22))
  q=cl((u-17.25)/.75)**3
  w=1330+649*a+196*sin((u-2)*.34)+216*ease((u-12)/4)
  
  place(v,960,540-49*ease(u/2.3),w+830*q,ry=1.5*sin(.52*u)-68*q,rx=cos(.47*u),op=ease((u-.55)/1.6))
  if u<2.3:
   place(rect(v[280:800,319:1601],19),960,540-49*ease(u/2.3),w*1282/W,ry=1.5*sin(.52*u),rx=cos(.47*u))
  for j,(s,x) in enumerate(zip(['4K','VISION','ATMOS','HDR10'],[570,788,1090,1352])):
   k=out((u-2-.52*j)/1.04)*(1-ease((u-9.2-.22*j)/1.1))
   badge(s,x,958+(1-k)*37,k*.95)
  if u>11:
   k=ease((u-11)/1.45)*(1-ease((u-16.25)/.95))
   txt('动态柔光',951,47,op=k,tr=8,z=.94+.012*(u-11))
  whip(q)
 elif b<46:
  u=b-44;env(blue,.2,u)
  txt('HDR，明暗有层次',540,144,z=.88+.14*out(u)+.04*u,b=2,tr=0)
  streak(650+490*u,691,.38*(1-u/2))
 elif b<48:
  u=b-46;env(blue,.45,u)
  oceanplane(960,540,2820-1080*out(u/2),-27*(1-out(u/1.3)),u)
  txt('3D MVC',540,194,z=1.21-.24*out(u/2),tr=-6,b=2)
 elif b<52:
  u=b-48;env(blue,.39,u*.6);q=out(u/2.6)
  for j in [-1,1]:
   oceanplane(960+j*(332-123*q),483+j*(75-41*q),1060+226*q,32-21*q,u+2,1 if j==1 else .61)
  txt('真双眼 3D',902,68,z=.93+.028*u,tr=2)
 elif b<56:
  u=b-52;env(blue,.32,u*.55);q=out(u/1.42);v=cl((u-3.25)/.75)**3
  oceanplane(960-254*q-1150*v,466,1660-439*q+28*u,12*q,u+6)
  place(drawer,2200-577*q-1060*v,482,430+13*u,-22+2*u,op=q)
  place(mvcbar,705-1180*v,828+185*(1-out(u/1.9)),620+24*u,8,op=q)
  txt('3D MVC  ·  24.0 fps  原盘直出',982,39,op=ease((u-1.03)/.53)*(1-v),tr=2)
  whip(v)
 elif b<64:
  u=b-56;env(gold,.26,u*.53)
  q=ease((u-1.23)/2.18);s=sin((u-3)*.8);v=cl((u-7.4)/.6)**3
  w=(2840-229*u)*(1-q)+q*(986+18*(u-3));x=960+(112-82*q)*s-1150*v
  place(rect(watch,18,29),x,540-23*q,w,ry=-11*s,rx=4*(1-q))
  for j,a in enumerate([left,right]):
   k=out((u-2-.33*j)/1.66);h=2*j-1
   panel=a.copy()
   if j==0:
    off=round(cl((u-3)/5)*66)
    panel[55:448,5:288,:3]=c.warpAffine(panel[55:448,5:288,:3],np.float32([[1,0,0],[0,1,-off]]),(283,393),borderMode=c.BORDER_REPLICATE)
   place(panel,x+h*(w/2+218+(1-k)*393)-45*s,511,372+15*s*h, -h*28-6*s,op=k)
  txt('B 站双翼',955,55,op=ease((u-2.4)/1.35)*(1-v),tr=6)
  whip(max(v,cl(1-u/.54)**2))
 elif b<68:
  u=b-64;env(gold,.21,u);q=out(u/1.56);v=cl((u-3)/1)**3
  place(anime,1245-96*q,432-356*v,1198+42*u+763*v,-9+u*2)
  place(series,261-504*(1-q)-500*v,453,407+12*u,21-u*3,op=q)
  place(bar,1080-90*q,920-243*v+130*(1-q),706+45*u+531*v,rx=9,op=q)
 elif b<70:
  u=b-68;env(studio,1,u)
  place(bar,960,578-100*out(u),1350+110*u,9-9*u,9)
  txt('眼手操控',817,62,op=out(u/.55),tr=6)
 elif b<74:
  u=b-70;env(studio,.98,u*.58)
  q=out(u/1.37);v=cl((u-3.32)/.68)**3
  place(offline,960+550*(1-q),607-43*q,1360+93*u+500*v,18*(1-q)-2*u,9-3*u,op=.99)
  txt('离线也能看',213,79,op=q*(1-v),tr=3)
  whip(1-q);rush(v)
 elif b<76:
  u=b-74;env(studio,.58,u)
  p=cl((u-1.15)/.85)**3
  txt('纯净零干扰',540,160,z=(1.27-.25*out(u/.98)-u*.024)*(1-.9*p),b=2,tr=5,op=1-p)
  streak(960,540,p)
 else:
  u=b-76;env(studio,.5,u*.35)
  a=out(u/1.88);q=ease((u-7.18)/.82);endfade=1-ease((u-6.75)/.60)
  logo(540-236*a+236*q,98+227*a+545*q,.98-.53*q,51*(1-a)+6*sin(u*.85)-70*q,.29*(1-a)+.02*sin(u*1.7)+.35*q,.08+.87*cl(u/6)-.75*q)
  txt('PureVideo',578+62*(1-a),146,op=out((u-.78)/1.28)*endfade,z=.96+.007*u,b=2,tr=-5)
  txt('纯粹观影，忠于每一帧光影',743,51,op=ease((u-1.13)/1.15)*endfade,tr=5)
  txt('for PICO Space Pro',860,36,op=.82*ease((u-1.77)/1.2)*endfade,tr=2)
  streak(960,540,(1-a)*.8)
  streak(230,625,q*.96,10)
 return frame
if __name__=='__main__':
 if sys.argv[1]=='sheet':
  ns=[float(i) for i in sys.argv[2:]]
  imgs=[c.resize(render(round(i*B*60)),(480,270),interpolation=c.INTER_AREA) for i in ns]
  c.imwrite('review.jpg',np.vstack([np.hstack(imgs[i:i+3]) for i in range(0,len(imgs),3)]),[1,94])
 else:
  start,end=map(int,sys.argv[1:3])
  cmd=f'ffmpeg -v error -y -f rawvideo -s 1920x1080 -pix_fmt bgr24 -r 60 -i - -vf scale=out_color_matrix=bt709 -pix_fmt yuv420p -colorspace bt709 -color_trc bt709 -color_primaries bt709 -c:v libx264 -threads 3 -preset veryfast -crf 11 -g 120 seg{start:04}.mp4'
  enc=sp.Popen(cmd.split(),stdin=sp.PIPE)
  for i in range(start,end):enc.stdin.write(render(i).tobytes())
  enc.stdin.close();assert enc.wait()==0

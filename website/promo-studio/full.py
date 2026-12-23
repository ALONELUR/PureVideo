import numpy as np,soundfile as sf
from scipy import signal as sg
from math import pi
R=48000;B=60/124;T=round(92*B*60)/60
S=int(R*T);song=np.zeros((S,2));space=song.copy();rh=song.copy()
rng=np.random.default_rng(37)
tau=2*pi; sn=lambda x:np.sin(tau*x);ex=np.exp
def time(d):return np.arange(int(R*d))/R
def pitch(m):return 440*2**((m-69)/12)
def filt(a,f,mode='low',o=2):return sg.sosfilt(sg.butter(o,f,btype=mode,fs=R,output='sos'),a,axis=0)
def noise(t,f):
 a=filt(rng.normal(size=len(t)),f,'band');return a/np.std(a)
def env(t,att=.005,rel=.05):
 return np.minimum(1,t/att)*np.minimum(1,(t[-1]-t)/rel)
cars=False
def put(b,a,g,p=0,rev=0,bus=song):
 start=round((b+(8 if b>=44 and not cars else 0))*B*R)
 if start<0:a=a[-start:];start=0
 if start>=S:return
 a=a[:S-start]
 if a.ndim==1:a=a[:,None]
 a=a*np.sqrt(np.array([1-p,1+p]))*g
 bus[start:start+len(a)]+=a
 if rev:space[start:start+len(a)]+=a*rev
def kick(b,g):
 t=time(.53);ph=48.99*t+3.28*(1-ex(-36*t))+.42*(1-ex(-234*t))
 a=np.tanh(1.58*sn(ph))*ex(-7.3*t)+.19*noise(t,[1300,6300])*ex(-310*t)
 put(b,a*env(t,.0004,.09),g,bus=rh)
def hat(b,g,p,d=.067):
 t=time(d*1.6);a=noise(t,[7200,15700])+.24*noise(t,[4600,6900])
 put(b,a*ex(-4.5*t/d)*env(t,.001,.019),g,p,.09,rh)
def clap(b,g):
 t=time(.33);a=noise(t,[1050,9200]);x=sn(182*t+.79*(1-ex(-60*t)))*ex(-24*t)
 for j in range(3):
  dt=t-j*.009
  x+=a*.64*ex(-np.maximum(0,dt)*(75 if j<2 else 14))*(dt>=0)
 put(b,x*g*env(t,.00065,.045),1,0,.41,rh)
def bass(b,m,d,g):
 t=time(d*B);p=pitch(m)*t+.04*(1-ex(-130*t))
 a=sn(p+.07*sn(p*2)*ex(-25*t))+.5*sn(2*p)+.21*sn(3*p)+.12*sn(4*p)
 a=.75*np.tanh(1.7*a)+.37*sn(p)+.13*sg.sawtooth(tau*(p*2+.33*sn(p)*ex(-16*t)),.28)
 put(b,a*env(t,.006,.047)*ex(-1.8*t),g)
def chord(b,m,ints,g,d=4.1):
 t=time(d*B);a=np.zeros((len(t),2))
 for j,n in enumerate(ints):
  for l in range(2):
   for delta in [-.006,.002,.006]:
    p=pitch(m+n)*(1+delta+.002*l)*t+rng.random()
    a[:,l]+=sg.sawtooth(tau*p,.09)+sn(p)*.48
 a=filt(a,2200)
 put(b,a*(env(t,.24,.46)*(.85+.15*sn(t/B-.12)))[:,None],g,rev=.42)
def pluck(b,m,g,p,d=.42):
 t=time(d);f=pitch(m);ph=t*f
 a=(sn(ph+.23*sn(ph*2)*ex(-15*t))+.34*sn(ph*2.002)+.15*sn(ph*3.99)+.14*sn(ph*.5))*ex(-3.8*t/d)
 a+=noise(t,[2700,5900])*.09*ex(-108*t)
 put(b,a*env(t,.003,.061),g,p,.66)
def boom(b,g):
 t=time(1.79);a=sn(34*t+8*(1-ex(-5*t)))*ex(-2.9*t)
 put(b,a*env(t,.007,.32),g)
 put(b,(noise(t,[90,410])*.4+noise(t,[2300,12800])*.22)*ex(-4*t)*env(t,.001,.2),g,rev=.7)
def sweep(b,d,g,pan=1):
 t=time(d);u=t/d
 a=noise(t,[120,720])*.64+noise(t,[860,3700])*.43*u+noise(t,[6300,13700])*.26*u*u
 a+=.5*sn(68*t+210*d*u**3)
 a*=np.sin(pi*u**2)*env(t,.014,.04)
 put(b-d*.73/B,a[:,None]*np.sqrt(np.stack([1+pan*(.85-1.7*u),1-pan*(.85-1.7*u)],1)),g,rev=.34)
def rise(b,d,g):
 t=time(d*B);u=t/t[-1]
 a=noise(t,[340,2300])*.44+noise(t,[4600,14900])*.32*u
 ph=98*d*B*(4**u-1)/np.log(4)
 a+=.28*sn(ph)+.18*sn(2*ph)+.15*sn(3.01*ph)
 put(b-d,a*u**2*env(t,.1,.036),g,rev=.34)
def click(b,g,p):
 t=time(.16);a=sn(1380*t+2.3*ex(-220*t))+.43*sn(2260*t)+noise(t,[4200,9800])
 put(b,a*env(t,.0008,.02)*ex(-95*t),g,p,.28,rh)
# G minor, Eb add9, Bb, Fsus2
harm=[(31,[12,19,27,34,38]),(27,[12,19,28,34,38]),(34,[7,12,19,26,28]),(29,[12,19,26,33,36])]
for k in range(20):
 b=k*4;r,h=harm[((k-2)%4 if k>=2 else 0)]
 if k in [6,11,19]:r,h=harm[0]
 if k==6:continue
 chord(b,r,h,.022 if k<2 else (.037 if k in (7,8,9,10,14,15,16,17,18) else .029),6.5 if k==19 else 4.3)
 if k<2:continue
 if k==19:break
 for j in range(4):
  bt=b+j
  if bt in [23,43,45,47,75]:continue
  kick(bt,.85 if bt%4 else 1)
  if j%2==1:clap(bt,.275)
  if k!=11:
   hat(bt+.5,.132,(-1)**j*.32,.18 if j%2 else .112)
   hat(bt+.256,.063,-.55)
   if k>=4:hat(bt+.764,.079,.59)
   if k>=14:hat(bt,.058,-.24)
 for pos,n,d in [(0,0,.68),(.76,12,.21),(1.25,0,.43),(1.75,7,.22),(2,0,.44),(2.5,0,.43),(3.23,12,.24),(3.5,7,.38)]:
  if b+pos>=23 and k==5 or (k in (10,18) and pos>=3) or k==11:continue
  bass(b+pos,r+n,d,.43 if n==0 else .24)
 for j in range(8):
  if k in [11,5] and j>4:break
  if k<7 and j%2==1:continue
  n=r+h[[1,2,3,2,4,2,3,2][j]]+12
  pluck(b+.5*j,n,.106 if j%2 else .14,.47*(-1)**j,.32 if j%2 else .51)
for b in (0,4,24,44,76):
 boom(b,.61 if b!=24 else .87)
for b in (8,14,20,26,28,36,46,48,52,56,64,70,74):
 boom(b,.54 if b in [8,28,48,56,64] else .32)
for j in range(8):
 bass(j,31 if j%2==0 else 43,.49,.35 if j%2==0 else .21)
 if j>=4:kick(j,.56)
for b in [0,24,44,76]:
 pluck(b,79,.24,-.25,1.43);pluck(b+.5,74,.16,.32,.98);pluck(b+1.5,82,.13,.17,1.47)
for b in [28,36]:
 for pos,n in [(0,67),(1.5,74),(2.5,77),(4,75),(5.5,70),(6.5,72)]:
  pluck(b+pos,n,.19,.13,1.07)
for b in [56,64]:
 for pos,n in [(0,67),(.75,70),(1.5,74),(2.25,77),(3,79),(4.5,75),(5.25,74),(6,70),(7,72)]:
  pluck(b+pos,n,.166,.29*(-1)**n,.74)
  t=time(.38);p=pitch(n-12)*t
  a=(sg.sawtooth(tau*p,.23)+sg.sawtooth(tau*p*1.007,.21)+sn(p))*ex(-7*t)
  put(b+pos,filt(a,1750)*env(t,.018,.08),.105,-.22,.48)
for j in range(32):
 if j%8 in [0,3,5,7]:
  hat(56+j/2+.125,.078,(-1)**j*.68,.053)
  click(56+j/2,.083,(-1)**j*.53)
for b in [8,24,28,44,48,56,64,76]:
 rise(b,4 if b!=56 else 6,.19)
 for j in range(8):
  if b in [8,28,48,56,76]:clap(b-2+j*.25,.038+.012*j)
for j,b in enumerate([1,4,8,12,14,17,18.5,20,21.5,24,26,28,36,44,46,48,52,56,58,60,64,68,70,74,76,83.96]):
 big=b in [8,24,26,44,56,64,76]
 sweep(b,.87 if big else .43,.244 if big else .151,(-1)**j)
 if b in [12,14,17,18.5,20,21.5,52,58,60,68,70,74]:click(b,.26,(-1)**j*.34)
for start,step,count in [(8,.12,6),(21.5,.105,6),(28,.52,4),(64,.28,3)]:
 for j in range(count):click(start+j*step,.104,j/count-.5)
for pos,n in [(76,31),(77,43),(78,50)]:bass(pos,n,2.4,.4 if pos==76 else .19)
cars=True
for j in range(8):
 b=44+j
 kick(b,.95);hat(b+.5,.135,.5*(-1)**j,.146);hat(b+.26,.07,-.51)
 if j%2:clap(b,.26)
 bass(b,31 if j<4 else 29,.67,.44);bass(b+.74,43 if j<4 else 41,.24,.24)
 sweep(b,.34,.149,(-1)**j);click(b,.132,.29*(-1)**j)
 if j%2==0:boom(b,.42)
 pluck(b+.5,[74,77,79,82,81,77,72,69][j],.17,-.29,.45)
for j in range(2):
 chord(44+j*4,[31,29][j],harm[j*3][1],.029)
 t=time(4*B);x=t/(4*B);ph=76*t+71*t*x-24*np.maximum(0,x-.54)*4*B
 a=.32*sn(ph)+.34*sn(ph*2.003)+.31*sn(ph*3.01)+.19*sn(ph*6.01)+noise(t,[90,680])*.48
 put(44+4*j,a*env(t,.29,.34),.155,.22*(-1)**j,.38)
rise(52,2,.165);sweep(52,.66,.21,-1)
# ping-pong and diffuse stereo tail
for j in range(1,5):
 offset=round(R*B*.75*j);song[offset:]+=space[:-offset,::(-1)**j]*(.43**j)
for l in [0,1]:
 t=time(1.9);ir=filt(rng.normal(size=len(t)),6200)*ex(-3.7*t)*env(t,.03,.12);ir/=np.linalg.norm(ir)
 song[:,l]+=sg.fftconvolve(space[:,l],ir)[:S]*.42
bt=np.arange(S)/R/B
duck=np.where((bt>=4)&(bt<84)&((bt<24)|(bt>=28)),1-.64*ex(-(bt%1)*8),1.)
song=song*duck[:,None]+rh
song=filt(song,29,'high')
gain=np.interp(np.where(bt<44,bt,np.where(bt<52,38,bt-8)),[0,3,7,8,22,24,25,27.92,28,42,44,47.9,48,55,56,73,75,76,79,84],[.68,.61,.82,.92,.9,.7,.51,.88,1,.98,.62,.74,.94,.87,1,.98,.77,1,.76,.45])
song=np.tanh(song*1.13)*.72*gain[:,None]
song*=np.minimum(1,(T-np.arange(S)/R)/.47)[:,None]
sf.write('music.wav',song,R,subtype='PCM_24')

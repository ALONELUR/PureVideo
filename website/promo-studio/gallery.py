"""Export front-on frames of the film's UI compositions for the product gallery."""
import film as f
from PIL import Image
from pathlib import Path
out=Path('screens')
out.mkdir(exist_ok=True)
def save(name):
 Image.fromarray(f.c.cvtColor(f.frame,f.c.COLOR_BGR2RGB)).save(out/(name+'.webp'),quality=95,method=6)

for name,panel,menu,bg in [('library-home',f.home,f.nav,f.homebg),
                           ('library-detail',f.detail,f.detailnav,f.purple),
                           ('library-cast',f.cast,f.detailnav,f.purple)]:
 f.env(bg,.27,1.2)
 f.place(panel,960,584,1604)
 f.navbar(menu,960,584,1604,1.5)
 save(name)
f.env(f.gold,.16,1.2)
f.place(f.anime,1196,454,1370)
f.place(f.series,264,458,428)
f.place(f.bar,1196,948,741)
save('library-series')
f.env(f.studio,1.12,1.1)
f.place(f.offline,960,524,1740)
save('offline-cache')

# Export the same perspective-corrected layers as the film, with the private
# comment fields masked, and leave the original captures outside public/.
f.env(f.blue,.29,1.1)
f.oceanplane(712,446,1310,4,4.75)
f.place(f.drawer,1642,490,465,-15)
f.place(f.mvcbar,712,855,730,4)
save('mvc-3d-drawer')

f.env(f.gold,.19,1.1)
f.place(f.rect(f.watch,18,29),960,535,1090)
f.place(f.left,223,535,362,25)
# Keep the privacy mask inside the glass surface and match its edge shading.
comments=f.right.copy()
for start,end in [(89,141),(141,243),(268,304),(368,402)]:
 background=f.np.linspace(comments[start-1,4,:3],comments[end,4,:3],end-start)[:,None,:]
 region=comments[start:end,:,:3]
 blank=f.np.all(region==[36,35,34],axis=2)
 if start==89:
  blank[32:,34:]=True
 region[blank]=f.np.broadcast_to(background,region.shape)[blank]
f.c.line(comments,(49,129),(303,129),(74,74,74,255),1,f.c.LINE_AA)
panel=comments[:,:326,:3].copy()
panel[402:458,40:]=comments[402:458,5:6,:3]
panel[402:458,40:316]=f.c.resize(comments[402:458,40:338,:3],(276,56),interpolation=f.c.INTER_AREA)
f.place(f.rect(panel,21,33),1697,535,350,-25)
save('bili-dual-wings')

f.env(f.studio,1,1.1)
f.place(f.home,960,537,1710,op=.25,defocus=12)
f.place(f.rect(f.crop(0,540,223,904,607),21,30),960,461,784)
save('all-sources')

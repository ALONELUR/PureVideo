import numpy as np,cv2 as c,subprocess as sp,json
from concurrent.futures import ThreadPoolExecutor
def verify(f):
 raw=open(f,'rb').read()
 assert raw.index(b'moov')<raw.index(b'mdat')
 data=json.loads(sp.check_output(['ffprobe','-v','error','-show_entries','stream=start_time,duration,nb_frames,avg_frame_rate','-of','json',f]))['streams']
 assert data[0]['duration']==data[1]['duration'] and data[0]['start_time']==data[1]['start_time']=='0.000000'
 pts=json.loads(sp.check_output(['ffprobe','-v','error','-select_streams','v','-show_entries','packet=pts_time','-of','json',f]))['packets']
 assert np.max(np.abs(np.sort([float(x['pts_time']) for x in pts])-np.arange(2671)/60))<.00001
 raw=sp.check_output(['ffmpeg','-loglevel','error','-i',f,'-vf','scale=256:144','-pix_fmt','gray','-f','rawvideo','-'])
 frames=np.frombuffer(raw,np.uint8).reshape(-1,144,256)
 assert len(frames)==2671
 print(f,len(frames),'black',sum(frames.max((1,2))<20),'duplicates',sum(np.all(frames[1:]==frames[:-1],axis=(1,2))))
with ThreadPoolExecutor(2) as ex:list(ex.map(verify,['master.mp4','web.mp4']))

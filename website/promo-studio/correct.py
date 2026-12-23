import os, cv2 as cv, numpy as np,subprocess as sp
cv.setNumThreads(4)
src_video='inputs/original.mp4' if os.path.exists('inputs/original.mp4') else 'original.mp4'
dec=sp.Popen(['ffmpeg','-loglevel','error','-i',src_video,'-vf','scale=in_color_matrix=bt709','-pix_fmt','bgr24','-f','rawvideo','-'],stdout=sp.PIPE)
enc=sp.Popen('ffmpeg -y -loglevel error -f rawvideo -s 1920x1080 -pix_fmt bgr24 -r 30 -i - -vf scale=out_color_matrix=bt709 -pix_fmt yuv420p -colorspace bt709 -color_trc bt709 -color_primaries bt709 -c:v libx264 -preset fast -crf 15 -movflags +faststart fixed.mp4'.split(),stdin=sp.PIPE)
dst=np.float32([[319,280],[1601,280],[1601,800],[319,800]])
corners=np.array([[338,295,1597,286,1621,806,322,801],[330,295,1594,281,1613,805,315,797],[327,294,1589,277,1614,803,317,798],[332,293,1594,277,1618,798,318,801],[337,293,1598,276,1621,798,318,799]])
for i in range(252):
 a=np.frombuffer(dec.stdout.read(1920*1080*3),np.uint8).reshape(1080,1920,3)
 src=np.float32([np.interp(i,[10,50,100,167,234],k) for k in corners.T]).reshape(4,2)
 b=cv.warpPerspective(a,cv.getPerspectiveTransform(src,dst),(1920,1080),flags=cv.INTER_CUBIC)
 b[:48]=0;b[-48:]=0;b[:,:64]=0;b[:,-64:]=0
 enc.stdin.write(b.tobytes())
enc.stdin.close();assert enc.wait()==dec.wait()==0

from concurrent.futures import ThreadPoolExecutor
import subprocess,time
knots=[round(i*3600/124) for i in [0,8,14,20,26,36,44,48,56,64,70,76,84]]
def go(pair):
 a,b=pair;t=time.time()
 subprocess.run(['python','film.py',str(a),str(b)],check=True)
 print(a,b,round(time.time()-t,2),flush=True)
with ThreadPoolExecutor(3) as ex:list(ex.map(go,zip(knots,knots[1:])))

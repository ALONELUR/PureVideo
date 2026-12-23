set -e
ffmpeg -v error -y -f concat -safe 0 -i segments -an -c copy raw.mp4
ffmpeg -v error -y -i raw.mp4 -i music.wav -map 0:v -map 1:a -c:v copy -c:a aac -b:a 288k -movflags +faststart master.mp4
opts="-an -c:v libx264 -profile:v high -level:v 4.2 -preset medium -pix_fmt yuv420p -b:v 1380k -maxrate 4400k -bufsize 6700k -g 120 -colorspace bt709 -color_primaries bt709 -color_trc bt709"
ffmpeg -v error -y -i raw.mp4 $opts -pass 1 -f null /dev/null
ffmpeg -v error -y -i raw.mp4 -i music.wav -map 0:v -map 1:a ${opts#-an } -pass 2 -c:a aac -b:a 176k -movflags +faststart web.mp4
ls -lh master.mp4 web.mp4

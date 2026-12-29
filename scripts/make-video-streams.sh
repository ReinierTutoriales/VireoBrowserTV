#!/bin/sh
# H.264 test streams: a quality ladder (master.m3u8) and one steady 720p stream (steady.m3u8).
set -e
FF=$(python3 -c 'import imageio_ffmpeg as f; print(f.get_ffmpeg_exe())')
mkdir -p streams; cd streams
make() { "$FF" -v error -y -f lavfi -i "testsrc2=size=$2:rate=$3" -t "$4" -c:v libx264 -preset ultrafast -pix_fmt yuv420p -b:v "$5" -maxrate "$5" -bufsize "$5" -g $(($3 * 2)) -sc_threshold 0 -hls_time 2 -hls_playlist_type vod -hls_segment_type fmp4 -hls_fmp4_init_filename "$1-init.mp4" -hls_segment_filename "$1-%d.m4s" "$1.m3u8"; }
make a 640x360 30 20 600k; make b 1280x720 30 20 2000k; make c 1920x1080 30 20 4000k; make d 1920x1080 60 20 6000k; make e 3840x2160 30 20 12000k
make steady 1280x720 30 60 2500k; make film 1280x720 24 60 2000k
make long 640x360 24 640 200k; make clip 640x360 60 120 300k
{ echo '#EXTM3U'
  echo '#EXT-X-STREAM-INF:BANDWIDTH=700000,RESOLUTION=640x360,FRAME-RATE=30.000,CODECS="avc1.42c01e"'; echo a.m3u8
  echo '#EXT-X-STREAM-INF:BANDWIDTH=2200000,RESOLUTION=1280x720,FRAME-RATE=30.000,CODECS="avc1.42c01f"'; echo b.m3u8
  echo '#EXT-X-STREAM-INF:BANDWIDTH=4400000,RESOLUTION=1920x1080,FRAME-RATE=30.000,CODECS="avc1.42c028"'; echo c.m3u8
  echo '#EXT-X-STREAM-INF:BANDWIDTH=6600000,RESOLUTION=1920x1080,FRAME-RATE=60.000,CODECS="avc1.42c02a"'; echo d.m3u8
  echo '#EXT-X-STREAM-INF:BANDWIDTH=13000000,RESOLUTION=3840x2160,FRAME-RATE=30.000,CODECS="avc1.42c033"'; echo e.m3u8
} > master.m3u8
# 480p and 720p at a constant rate, in 4 s and 10 s segments, for the slow server.
for seconds in 4 10; do
  mkdir -p t$seconds
  for q in "480 854x480 1100k" "720 1280x720 2400k"; do set -- $q
    "$FF" -v error -y -f lavfi -i "testsrc2=size=$2:rate=30,noise=alls=12:allf=t" -t 200 -c:v libx264 -preset ultrafast -pix_fmt yuv420p -b:v $3 -minrate $3 -maxrate $3 -bufsize $3 -x264-params nal-hrd=cbr -g 60 -sc_threshold 0 -hls_time $seconds -hls_playlist_type vod -hls_segment_type fmp4 -hls_fmp4_init_filename "$1-i.mp4" -hls_segment_filename "t$seconds/$1-%d.m4s" "t$seconds/$1.m3u8"
    [ -f "t$seconds/$1-i.mp4" ] || mv "$1-i.mp4" "t$seconds/"
  done
  printf '#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1300000,RESOLUTION=854x480,CODECS="avc1.42c01f"\n480.m3u8\n#EXT-X-STREAM-INF:BANDWIDTH=2700000,RESOLUTION=1280x720,CODECS="avc1.42c01f"\n720.m3u8\n' > t$seconds/master.m3u8
done

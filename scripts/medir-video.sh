#!/system/bin/sh
# Mide un vídeo mientras se ve en VireoBrowserTV. Se ejecuta en la TV con adb y no necesita root.
# No guarda direcciones, títulos, cuentas ni el nombre de la red.
# Uso: adb shell sh /data/local/tmp/medir-video.sh [segundos]
P=com.reiniertutoriales.vireobrowsertv
DUR=${1:-600}
DIR=${0%/*}
OUT=$DIR/medicion-video.txt
LAST=$DIR/medicion-capas.tmp
say() { echo "$@" | tee -a "$OUT"; }
: > "$OUT"; : > "$LAST"
say "medidor 1"
say "tv $(getprop ro.product.manufacturer) $(getprop ro.product.model) / $(getprop ro.board.platform) / $(getprop ro.product.cpu.abi)"
say "android $(getprop ro.build.version.release) api $(getprop ro.build.version.sdk)"
say "app $(dumpsys package $P | grep -m1 versionName | tr -d ' ')"
say "webview $(dumpsys webviewupdate | grep -m1 'Current WebView package')"
say "ram $(grep MemTotal /proc/meminfo)"
say "wifi $(cmd wifi status 2>/dev/null | grep -oE 'RSSI: -?[0-9]+|Link speed: [0-9]+ ?Mbps|Frequency: [0-9]+ ?MHz' | head -n 3 | tr '\n' ' ')"
[ -n "$(pidof $P)" ] || say "aviso: la app no esta abierta"
say "s;kbps;fps;pausa_ms;fps_interfaz;ram_libre_mb;capa"
up() { read -r a _ < /proc/uptime; echo "$a"; }
rx() { awk -F: 'NR > 2 && $1 !~ /^ *(lo|dummy|tun|p2p)/ { split($2, f, " "); s += f[1] } END { printf "%.0f", s }' /proc/net/dev 2>/dev/null; }
ui() { dumpsys gfxinfo $P | awk '/Total frames rendered/ { s += $NF } END { print s + 0 }'; }
layers() { dumpsys SurfaceFlinger --list | grep -iE "$FILTRO" | grep -viE 'input|dim|bounds|background for|WindowToken|ActivityRecord|Task[=#{]|DisplayArea|Leaf:' | sed 's/^RequestedLayerState{//; s/ parentId=.*//; s/}$//' | sort -u | tail -n 20; }
APP="$P|webview|chromium|surfaceview"; FILTRO=$APP
T0=$(up); PT=$T0; PR=$(rx); PU=$(ui)
while :; do
    sleep 1
    best="0 0 ninguna"
    layers > "$LAST.lista"
    : > "$LAST.nuevo"
    while IFS= read -r layer; do
        seen=$(awk -v l="$layer" 'index($0, l "\t") == 1 { sub(/.*\t/, ""); print; exit }' "$LAST")
        # Frames shown since the last sample, and the longest wait between two of them.
        r=$(dumpsys SurfaceFlinger --latency "$layer" < /dev/null | awk -v p="${seen:-0}" 'NF == 3 && $2 > 0 && $2 < 9e18 { if ($2 > p) { n++; if (p > 0 && $2 - p > g) g = $2 - p; p = $2 } } END { printf "%d %d %.0f", n, g / 1e6, p }')
        n=${r%% *}; rest=${r#* }
        printf '%s\t%s\n' "$layer" "${rest#* }" >> "$LAST.nuevo"
        [ -n "$seen" ] && [ "$n" -gt "${best%% *}" ] && best="$n ${rest%% *} $layer"
    done < "$LAST.lista"
    mv "$LAST.nuevo" "$LAST"
    R=$(rx); U=$(ui); T=$(up)
    mem=$(awk '/MemAvailable/ { print int($2 / 1024) }' /proc/meminfo)
    n=${best%% *}; rest=${best#* }
    say "$(awk -v t="$T" -v t0="$T0" -v pt="$PT" -v r="${R:-0}" -v pr="${PR:-0}" -v u="$U" -v pu="$PU" -v n="$n" -v g="${rest%% *}" -v m="$mem" 'BEGIN { d = t - pt; if (d <= 0) d = 1; if (u < pu) pu = 0; printf "%.1f;%d;%.1f;%d;%.1f;%d", t - t0, (r - pr) * 8 / 1000 / d, n / d, g, (u - pu) / d, m }');$(echo "${rest#* }" | sed 's/[#@(].*//; s/.*\///' | cut -c1-40)"
    # Few frames: the video may be in a layer with another name, so look at all of them next time.
    [ "$n" -lt 5 ] && FILTRO=. || FILTRO=$APP
    PT=$T; PR=$R; PU=$U
    [ "$(awk -v t="$T" -v t0="$T0" -v d="$DUR" 'BEGIN { print (t - t0 >= d) }')" = 1 ] && break
done
say "decodificador"
dumpsys media.metrics 2>/dev/null | grep 'mediacodec' | grep -oE 'mediacodec\.(codec|mime|width|height|latency\.max)=[^,):]*' | tail -n 40 | tr '\n' ' ' | tee -a "$OUT"
say ""
say "fin"
rm -f "$LAST" "$LAST.lista"

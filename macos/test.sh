#!/bin/bash
# Starts the packaged app on a Mac and uses it, with pictures of what it shows in build/test
cd "$(dirname "$0")"
app=$PWD/app/build/compose/binaries/main/app/AniZero.app
tools=$PWD/app/tools/macos-arm64
out=$PWD/build/test
export ANIZERO_HOME=$PWD/build/home
rm -rf "$out" "$ANIZERO_HOME"
mkdir -p "$out" "$ANIZERO_HOME/preferences"
library=$ANIZERO_HOME/library
mkdir -p "$library/localanime/Test Show" "$library/local/Test Manga/Chapter 1"

for i in 1 2; do
    "$tools/ffmpeg" -loglevel error -y -f lavfi -i "testsrc2=s=1920x1080:r=24:d=60" -f lavfi -i "sine=f=$((i * 220)):d=60" \
        -c:v h264_videotoolbox -b:v 4M -pix_fmt yuv420p -c:a aac "$library/localanime/Test Show/Test Show - 0$i.mp4" ||
    "$tools/ffmpeg" -loglevel error -y -f lavfi -i "testsrc2=s=1920x1080:r=24:d=60" -c:v mpeg4 \
        "$library/localanime/Test Show/Test Show - 0$i.mp4"
done
for i in 1 2 3; do
    "$tools/ffmpeg" -loglevel error -y -f lavfi -i "testsrc=s=1000x1450:d=1:r=1" -frames:v 1 "$library/local/Test Manga/Chapter 1/00$i.jpg"
done

shot() { sleep "${2:-1}"; screencapture -x "$out/$1.png"; }
click() { cliclick "c:$(($1 + X)),$(($2 + Y))"; }

JAVA_TOOL_OPTIONS="$TEST_OPTIONS" "$app/Contents/MacOS/AniZero" > "$out/log.txt" 2>&1 &
pid=$!
sleep 12
osascript -e "tell application \"System Events\" to tell (first process whose unix id is $pid)
    set frontmost to true
    set position of window 1 to {20, 60}
    set size of window 1 to {1270, 800}
    get {position, size} of window 1
end tell" > "$out/window.txt" 2>&1
X=20 Y=60
shot 01-start 2
for i in 1 2 3; do click 635 768; sleep 1.5; done
shot 02-library
"$PWD/test-steps.sh" "$out" "$X" "$Y" "$pid"

ps -o pid,rss,%cpu,time,command -p "$pid" | cut -c1-120 > "$out/process.txt"
kill "$pid"
sleep 2
ps -p "$pid" > /dev/null && { echo "It didn't stop" >> "$out/process.txt"; kill -9 "$pid"; }
grep -v "^Picked up" "$out/log.txt" | head -50
true

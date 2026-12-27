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

# Without the questions of the first start
cat > "$ANIZERO_HOME/preferences/app.anizero_preferences.json" <<END
{"__APP_STATE_storage_dir":{"s":"file://$library"},"__APP_STATE_onboarding_complete":{"b":true},
"source_languages":{"a":["all","en"]},"reader_navigation_overlay_new_user":{"b":false},
"__APP_STATE_trusted_extensions":{"a":["eu.kanade.tachiyomi.animeextension.all.nyaatorrent:9:cbec121aa82ebb02aaa73806992e0368a97d47b5451ed6524816d03084c45905"]}}
END

start() {
    JAVA_TOOL_OPTIONS="$1" "$app/Contents/MacOS/AniZero" >> "$out/log.txt" 2>&1 &
    pid=$!
    for i in $(seq 60); do
        osascript -e "tell application \"System Events\" to get size of window 1 of (first process whose unix id is $pid)" \
            > /dev/null 2>&1 && break
        sleep 0.25
    done
    osascript -e "tell application \"System Events\" to get size of window 1 of (first process whose unix id is $pid)" >> "$out/window.txt"
    echo "Window after $((i / 4)) s" >> "$out/window.txt"
    sleep 6
    osascript -e "tell application \"System Events\" to tell (first process whose unix id is $pid)
        set frontmost to true
        set position of window 1 to {20, 60}
        set size of window 1 to {1263, 796}
        get {position, size} of window 1
    end tell" >> "$out/window.txt" 2>&1
    sleep 1
}

stop() {
    ps -o pid,rss,%cpu,time,command -p "$pid" | cut -c1-120 >> "$out/process.txt"
    osascript -e "tell application \"System Events\" to tell (first process whose unix id is $pid) to keystroke \"q\" using command down"
    sleep 4
    ps -p "$pid" > /dev/null && { echo "It didn't stop" >> "$out/process.txt"; kill -9 "$pid"; }
}

start "$TEST_OPTIONS"
"$PWD/test-steps.sh" "$out" 20 88 "$pid"
stop

# Again, with extensions of real sites
mkdir -p "$ANIZERO_HOME/files/exts"
curl -fsSL -o "$ANIZERO_HOME/files/exts/eu.kanade.tachiyomi.extension.all.mangadex.ext" \
    https://github.com/keiyoushi/extensions/releases/download/9b6656f-0/tachiyomi-all.mangadex-v1.6.8.apk
curl -fsSL -o "$ANIZERO_HOME/files/exts/eu.kanade.tachiyomi.animeextension.all.nyaatorrent.ext" \
    https://raw.githubusercontent.com/yuzono/anime-repo/repo/apk/aniyomi-all.nyaatorrent-v16.9.apk
start
"$PWD/test-steps.sh" "$out" 20 88 "$pid" extensions
stop

# A second one is the phone, and this one watches what it shares
phone=$PWD/build/phone
rm -rf "$phone"
mkdir -p "$phone/preferences" "$phone/library"
mv "$library/localanime" "$phone/library/localanime"
mkdir -p "$library/localanime"
address=$(ipconfig getifaddr en0 || echo 127.0.0.1)
cat > "$phone/preferences/app.anizero_preferences.json" <<END
{"__APP_STATE_storage_dir":{"s":"file://$phone/library"},"__APP_STATE_onboarding_complete":{"b":true},
"__APP_STATE_stream_device_id":{"s":"phone"},"__APP_STATE_stream_tokens":{"a":["0123456789abcdef"]}}
END
cat > "$ANIZERO_HOME/preferences/app.anizero_preferences.json" <<END
{"__APP_STATE_storage_dir":{"s":"file://$library"},"__APP_STATE_onboarding_complete":{"b":true},
"__APP_STATE_stream_devices":{"s":"[{\\"id\\":\\"phone\\",\\"name\\":\\"Phone\\",\\"host\\":\\"$address\\",\\"port\\":8765,\\"token\\":\\"0123456789abcdef\\"}]"}}
END
ANIZERO_HOME=$phone start
phonepid=$pid
"$PWD/test-steps.sh" "$out" 20 88 "$pid" phone
curl -s -m 5 "http://$address:8765/api/info" > "$out/phone.txt" 2>&1
start
"$PWD/test-steps.sh" "$out" 20 88 "$pid" streaming
stop
kill "$phonepid"

ls -laR "$ANIZERO_HOME" | head -200 > "$out/files.txt"
cp "$ANIZERO_HOME"/last-crash.txt "$out" 2>/dev/null
grep -v "^Picked up" "$out/log.txt" | head -80
true

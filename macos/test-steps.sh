#!/bin/bash
# What test.sh does with the app, whose content starts at X, Y
out=$1 X=$2 Y=$3 pid=$4 part=$5
shot() { sleep "${2:-1}"; screencapture -x "$out/$1.png"; }
click() { cliclick "c:$(($1 + X)),$(($2 + Y))"; }
key() { cliclick "kp:$1"; }
command() {
    osascript -e "tell application \"System Events\" to keystroke \"$1\" using command down"
    sleep "${2:-1.5}"
}
usage() { ps -o rss,%cpu,time -p "$pid" | tail -1 >> "$out/$1.txt"; }

if [ "$part" = extensions ]; then
    command 4
    shot 20-anime-sources 3
    click 247 287; shot 21-nyaa 8
    command "[" 2
    click 297 88; shot 22-manga-sources 2
    click 247 287; shot 23-mangadex 12
    click 75 250; shot 24-mangadex-manga 8
    command "[" 2; command "[" 2
    exit
fi

if [ "$part" = phone ]; then
    command 3; click 1220 295; shot 30-phone 4
    command w
    exit
fi

if [ "$part" = streaming ]; then
    command 3; shot 31-devices 3
    click 197 147; shot 32-phone-anime 5
    click 75 240; shot 33-phone-episodes 4
    click 1194 721; shot 34-streamed 6
    usage streaming; sleep 10; usage streaming
    key arrow-right; shot 35-streamed-later 2
    exit
fi

shot 01-start
command 2; shot 02-manga
command 4; shot 03-browse
click 247 188; shot 04-anime-source 4
click 75 250; shot 05-anime 5
click 1194 721; shot 06-player 6
usage playing; sleep 10; usage playing
key arrow-right; shot 07-player-later 1
click 627 300; shot 08-player-controls 0.5
osascript -e 'tell application "System Events" to keystroke "f" using {command down, control down}'
shot 09-fullscreen 4
usage fullscreen; sleep 10; usage fullscreen
osascript -e 'tell application "System Events" to keystroke "f" using {command down, control down}'
sleep 3
key esc; shot 10-closed 2
command "[" 2; command "[" 2
click 297 88; sleep 1; click 247 188; sleep 3; click 75 250; sleep 3; click 1194 721
shot 11-reader 4
key arrow-left; shot 12-reader-next 1
key esc; sleep 1; command "[" 2; command "[" 2
command 5; shot 13-more
command 1; shot 14-library
sleep 15; usage idle; sleep 20; usage idle
# While it shares something it goes on without a window
command 3; click 1220 295; shot 15-streaming 4
command w 2; shot 16-closed-window
sleep 5; usage hidden; sleep 20; usage hidden
open -a "$(dirname "$0")/app/build/compose/binaries/main/app/AniZero.app"; shot 17-opened-again 4
pgrep -fl MacOS/AniZero > "$out/processes.txt"

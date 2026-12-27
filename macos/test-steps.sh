#!/bin/bash
# What test.sh does with the app
out=$1 X=$2 Y=$3 pid=$4
shot() { sleep "${2:-1}"; screencapture -x "$out/$1.png"; }
click() { cliclick "c:$(($1 + X)),$(($2 + Y))"; }
key() { cliclick "kp:$1"; }

click 43 442; shot 03-browse 2
click 230 192; shot 04-anime-source 3
click 166 240; shot 05-anime 4
click 1200 755; shot 06-player 6
ps -o rss,%cpu,time -p "$pid" > "$out/playing.txt"; sleep 10; ps -o rss,%cpu,time -p "$pid" >> "$out/playing.txt"
key arrow-right; shot 07-player-later 1
click 635 400; shot 08-player-controls 0.5
key esc; shot 09-closed 2
key esc; sleep 1; key esc; sleep 1
click 43 570; shot 10-more 2
sleep 20; ps -o rss,%cpu,time -p "$pid" > "$out/idle.txt"; sleep 20; ps -o rss,%cpu,time -p "$pid" >> "$out/idle.txt"

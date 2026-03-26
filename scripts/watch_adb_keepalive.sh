#!/bin/bash
# Watch Aibo - ADB 자동 재연결 스크립트
# TicWatch Pro 5 Enduro (192.168.0.94:5555)
WATCH_IP="192.168.0.94"
PORT="5555"

echo "[keepalive] ADB 자동 재연결 시작: $WATCH_IP:$PORT"
while true; do
  state=$(adb -s "$WATCH_IP:$PORT" get-state 2>/dev/null)
  if [ "$state" != "device" ]; then
    echo "[keepalive] $(date '+%H:%M:%S') 연결 끊김 감지 - 재연결 시도..."
    adb connect "$WATCH_IP:$PORT" >/dev/null 2>&1
  fi
  sleep 5
done

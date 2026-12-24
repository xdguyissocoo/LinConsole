#!/usr/bin/env bash
# LinConsole launcher for Linux desktop (full-screen game console)
cd "$(dirname "$0")"
if ! command -v java >/dev/null 2>&1; then
  echo "Java 8+ is required to run LinConsole."
  echo "Install it with: sudo apt install openjdk-17-jre   (or download from https://adoptium.net)"
  exit 1
fi
exec java -Djava.awt.headless=false -jar LinConsole-Desktop.jar "$@"

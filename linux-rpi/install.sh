#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

echo "==> Installing system audio/SDL2 packages for Raspberry Pi..."
if command -v apt-get >/dev/null 2>&1; then
  sudo apt-get update
  sudo apt-get install -y \
    python3 python3-venv python3-pip \
    libsdl2-2.0-0 libsdl2-image-2.0-0 libsdl2-mixer-2.0-0 libsdl2-ttf-2.0-0 \
    libportmidi0 fonts-dejavu-core playerctl
fi

echo "==> Creating Python virtual environment..."
python3 -m venv .venv
./.venv/bin/pip install --upgrade pip
./.venv/bin/pip install -r requirements.txt

if [ ! -f .env ]; then
  cp .env.example .env
  echo "==> Created .env from .env.example — edit .env to add your SPOTIFY_CLIENT_ID."
fi

# Install optional XDG desktop launcher entry for Raspberry Pi Desktop
DESKTOP_DIR="${HOME}/.local/share/applications"
mkdir -p "$DESKTOP_DIR"
cat > "${DESKTOP_DIR}/clickpod.desktop" <<EOF
[Desktop Entry]
Type=Application
Name=ClickPod
Comment=3.2-inch Classic Click-Wheel Music Player
Exec=${SCRIPT_DIR}/.venv/bin/python ${SCRIPT_DIR}/main.py --fullscreen
Path=${SCRIPT_DIR}
Terminal=false
Categories=AudioVideo;Audio;Player;
EOF

echo ""
echo "ClickPod Linux/RPi installation complete!"
echo "Run windowed (320x480):  ${SCRIPT_DIR}/.venv/bin/python ${SCRIPT_DIR}/main.py"
echo "Run fullscreen kiosk:    ${SCRIPT_DIR}/.venv/bin/python ${SCRIPT_DIR}/main.py --fullscreen"
echo "Run with GPIO wheel:     ${SCRIPT_DIR}/.venv/bin/python ${SCRIPT_DIR}/main.py --fullscreen --gpio"

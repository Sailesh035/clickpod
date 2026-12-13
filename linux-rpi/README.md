# ClickPod for Linux & Raspberry Pi (3.2-inch Edition)

Full native Linux / Raspberry Pi port of **ClickPod** built with Python 3 and Pygame (SDL2). Designed specifically for **3.2-inch (320×480)** Raspberry Pi TFT/DSI/HDMI screens—runs smoothly on both **Raspberry Pi OS Desktop** and **Raspberry Pi OS Lite (KMSDRM / framebuffer kiosk)** with optional **GPIO rotary encoder** support!

## Features
- **3.2-inch Classic iPod UI**: Recessed LCD viewport + interactive circular Click Wheel (touch/mouse rotary drag, keyboard arrows, or hardware GPIO rotary encoder) + **Full 3.2" LCD** layout mode.
- **10 Hardware & LCD Themes**: Brushed Silver, Space Graphite, Classic White, Noir Crimson, Retro Mono 2001, Studio Crimson, Cobalt Nano, Sunset Amber, Studio Emerald, and Cyber Violet.
- **Spotify OAuth 2.0 PKCE + Offline Cache**: Browse Liked Songs, Playlists, Saved Albums, Recently Played, and Search; control `raspotify`/`librespot` on your Pi; sync your Spotify catalog and lyrics offline.
- **Local Audio & Downloads**: Scans `~/Music` and `~/Downloads` (MP3, FLAC, OGG, WAV, M4A via `mutagen`), plays natively with `pygame.mixer`, and supports downloading direct `https://` audio links offline with progress.
- **Real-Time Synced Lyrics**: Fetches timestamped LRC lyrics from LRCLIB and saves them offline in `~/.cache/clickpod/lyrics/`.
- **Linux Home Launcher**: Launches installed `.desktop` apps directly from the ClickPod **Apps** menu and can auto-boot as a dedicated Pi kiosk.

## Quick Start on Raspberry Pi

```bash
cd linux-rpi
chmod +x install.sh
./install.sh
```

### Configure Spotify (Optional)
1. In the [Spotify Developer Dashboard](https://developer.spotify.com/dashboard), add Redirect URI:
   `http://127.0.0.1:8888/callback`
2. Copy `.env.example` to `.env` and set `SPOTIFY_CLIENT_ID`:
   ```bash
   cp .env.example .env
   nano .env
   ```
3. *(Recommended for Pi audio)* Install `raspotify` so your Raspberry Pi shows up as an active Spotify Connect speaker:
   ```bash
   curl -sL https://dtcooper.github.io/raspotify/install.sh | sh
   ```

### Run ClickPod
```bash
# Windowed 3.2-inch 320x480 preview
./.venv/bin/python main.py --width 320 --height 480

# Fullscreen kiosk on a 3.2" Pi TFT/DSI screen
./.venv/bin/python main.py --fullscreen

# Enable hardware GPIO rotary encoder & buttons
./.venv/bin/python main.py --fullscreen --gpio
```

## Controls
- **Touch / Mouse**: Spin circularly around the Click Wheel to scroll; tap `MENU`, `|<<`, `>>|`, `>||`, or the Center button; or tap any LCD list row directly.
- **Keyboard**: `Up` / `Down` (wheel scroll), `Enter` (center select), `Esc` / `Backspace` (MENU back), `Space` (play/pause), `Left` / `Right` (prev/next), `L` (lyrics), `T` (cycle theme).
- **Hardware GPIO (BCM defaults, configurable in `.env`)**:
  - Rotary Encoder CLK: `GPIO 17`, DT: `GPIO 27`
  - Center Select: `GPIO 22`, MENU: `GPIO 23`, Play/Pause: `GPIO 24`, Next: `GPIO 25`, Prev: `GPIO 5`

#!/usr/bin/env python3
"""Entry point for ClickPod on Linux and Raspberry Pi (3.2-inch displays)."""

import argparse
import os
from pathlib import Path

from dotenv import load_dotenv

from clickpod.app import ClickPodLinuxApp


def main() -> None:
    env_path = Path(__file__).resolve().parent / ".env"
    load_dotenv(dotenv_path=env_path, override=False)

    default_w = int(os.environ.get("CLICKPOD_WIDTH", "320"))
    default_h = int(os.environ.get("CLICKPOD_HEIGHT", "480"))
    default_fs = os.environ.get("CLICKPOD_FULLSCREEN", "false").lower() == "true"

    parser = argparse.ArgumentParser(description="ClickPod 3.2-inch Music Player for Linux & Raspberry Pi")
    parser.add_argument("--width", type=int, default=default_w, help="Window width in pixels (default: 320)")
    parser.add_argument("--height", type=int, default=default_h, help="Window height in pixels (default: 480)")
    parser.add_argument("--fullscreen", action="store_true", default=default_fs, help="Run fullscreen kiosk mode")
    parser.add_argument("--gpio", action="store_true", help="Enable Raspberry Pi GPIO rotary encoder & buttons")
    args = parser.parse_args()

    app = ClickPodLinuxApp(
        width=args.width,
        height=args.height,
        fullscreen=args.fullscreen,
        use_gpio=args.gpio,
    )
    app.run()


if __name__ == "__main__":
    main()

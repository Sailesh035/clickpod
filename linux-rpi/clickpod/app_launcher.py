import configparser
import os
from pathlib import Path
import shlex
import subprocess
from typing import Callable, List, Optional

from .models import DesktopAppItem


XDG_FIELD_CODES = {"%f", "%F", "%u", "%U", "%d", "%D", "%n", "%N", "%i", "%c", "%k", "%v", "%m"}


class LinuxAppLauncher:
    """Discovers XDG .desktop applications and launches them safely with shell=False."""

    SEARCH_DIRS = [
        Path("/usr/share/applications"),
        Path("/usr/local/share/applications"),
        Path.home() / ".local" / "share" / "applications",
    ]

    def load_apps(self) -> List[DesktopAppItem]:
        apps: List[DesktopAppItem] = []
        seen_names = set()
        for folder in self.SEARCH_DIRS:
            if not folder.exists() or not folder.is_dir():
                continue
            for desktop_file in folder.glob("*.desktop"):
                item = self._parse_desktop_file(desktop_file)
                if not item or item.name.lower() in seen_names:
                    continue
                if "clickpod" in item.name.lower():
                    continue
                seen_names.add(item.name.lower())
                apps.append(item)
        apps.sort(key=lambda a: (not a.is_spotify, a.name.lower()))
        return apps

    def launch(self, app: DesktopAppItem) -> bool:
        if not app.exec_args:
            return False
        try:
            subprocess.Popen(
                app.exec_args,
                shell=False,
                stdout=subprocess.DEVNULL,
                stderr=subprocess.DEVNULL,
                start_new_session=True,
            )
            return True
        except Exception:
            return False

    def _parse_desktop_file(self, path: Path) -> Optional[DesktopAppItem]:
        parser = configparser.ConfigParser(interpolation=None)
        try:
            parser.read(path, encoding="utf-8")
        except Exception:
            return None
        if not parser.has_section("Desktop Entry"):
            return None
        entry = parser["Desktop Entry"]
        if entry.get("Type", "") != "Application":
            return None
        if entry.get("NoDisplay", "").lower() == "true" or entry.get("Hidden", "").lower() == "true":
            return None
        name = entry.get("Name", "").strip()
        raw_exec = entry.get("Exec", "").strip()
        if not name or not raw_exec:
            return None
        try:
            tokens = [tok for tok in shlex.split(raw_exec) if tok not in XDG_FIELD_CODES]
        except ValueError:
            return None
        if not tokens:
            return None
        is_spotify = "spotify" in name.lower() or "spotify" in tokens[0].lower()
        return DesktopAppItem(name=name, exec_args=tokens, is_spotify=is_spotify)


class RaspberryPiGpioWheel:
    """Optional hardware GPIO rotary encoder + 5-button controller using gpiozero on Raspberry Pi."""

    def __init__(
        self,
        on_scroll: Callable[[int], None],
        on_select: Callable[[], None],
        on_menu: Callable[[], None],
        on_play_pause: Callable[[], None],
        on_next: Callable[[], None],
        on_prev: Callable[[], None],
    ) -> None:
        self._devices = []
        self.active = False
        try:
            from gpiozero import Button, RotaryEncoder  # type: ignore

            clk = int(os.environ.get("CLICKPOD_GPIO_CLK", "17"))
            dt = int(os.environ.get("CLICKPOD_GPIO_DT", "27"))
            sel = int(os.environ.get("CLICKPOD_GPIO_SELECT", "22"))
            menu = int(os.environ.get("CLICKPOD_GPIO_MENU", "23"))
            play = int(os.environ.get("CLICKPOD_GPIO_PLAY", "24"))
            nxt = int(os.environ.get("CLICKPOD_GPIO_NEXT", "25"))
            prv = int(os.environ.get("CLICKPOD_GPIO_PREV", "5"))

            encoder = RotaryEncoder(clk, dt, wrap=False)
            encoder.when_rotated_clockwise = lambda: on_scroll(1)
            encoder.when_rotated_counter_clockwise = lambda: on_scroll(-1)

            btn_sel = Button(sel, bounce_time=0.08)
            btn_sel.when_pressed = on_select
            btn_menu = Button(menu, bounce_time=0.08)
            btn_menu.when_pressed = on_menu
            btn_play = Button(play, bounce_time=0.08)
            btn_play.when_pressed = on_play_pause
            btn_next = Button(nxt, bounce_time=0.08)
            btn_next.when_pressed = on_next
            btn_prev = Button(prv, bounce_time=0.08)
            btn_prev.when_pressed = on_prev

            self._devices = [encoder, btn_sel, btn_menu, btn_play, btn_next, btn_prev]
            self.active = True
        except Exception:
            self.active = False

    def close(self) -> None:
        for dev in self._devices:
            try:
                dev.close()
            except Exception:
                pass
        self._devices.clear()

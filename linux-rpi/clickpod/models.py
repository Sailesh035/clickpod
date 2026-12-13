from dataclasses import dataclass, field, asdict
import json
from pathlib import Path
from typing import List, Optional


CONFIG_DIR = Path.home() / ".config" / "clickpod"
DATA_DIR = Path.home() / ".local" / "share" / "clickpod"
CACHE_DIR = Path.home() / ".cache" / "clickpod"
SETTINGS_FILE = CONFIG_DIR / "settings.json"


@dataclass
class TrackItem:
    id: str
    title: str
    artist: str
    album: str
    duration_ms: int
    source: str  # "SPOTIFY" or "LOCAL"
    spotify_uri: Optional[str] = None
    local_path: Optional[str] = None
    artwork_url: Optional[str] = None
    artwork_bytes: Optional[bytes] = field(default=None, repr=False)


@dataclass
class PlaylistItem:
    id: str
    name: str
    owner_name: str
    track_count: int
    uri: str
    artwork_url: Optional[str] = None


@dataclass
class AlbumItem:
    id: str
    name: str
    artist: str
    track_count: int
    uri: str
    artwork_url: Optional[str] = None


@dataclass
class LyricLine:
    time_ms: int
    text: str


@dataclass
class LyricsResult:
    status: str = "IDLE"  # IDLE, LOADING, SYNCED, PLAIN, NOT_FOUND
    synced_lines: List[LyricLine] = field(default_factory=list)
    plain_lines: List[str] = field(default_factory=list)
    message: str = ""
    track_key: str = ""


@dataclass
class PlaybackState:
    current_track: Optional[TrackItem] = None
    is_playing: bool = False
    progress_ms: int = 0
    duration_ms: int = 0
    shuffle_enabled: bool = False
    repeat_mode: str = "OFF"  # OFF, ALL, ONE
    volume_percent: int = 75
    active_device_name: str = ""
    source: Optional[str] = None


@dataclass
class DesktopAppItem:
    name: str
    exec_args: List[str]
    is_spotify: bool = False


@dataclass
class ClickPodSettings:
    theme_key: str = "SILVER"
    display_mode: str = "CLASSIC_WHEEL"  # CLASSIC_WHEEL or FULL_LCD
    click_sound_enabled: bool = True
    music_folders: List[str] = field(
        default_factory=lambda: [
            str(Path.home() / "Music"),
            str(Path.home() / "Downloads"),
        ]
    )

    @classmethod
    def load(cls) -> "ClickPodSettings":
        CONFIG_DIR.mkdir(parents=True, exist_ok=True)
        if not SETTINGS_FILE.exists():
            return cls()
        try:
            raw = json.loads(SETTINGS_FILE.read_text(encoding="utf-8"))
            return cls(
                theme_key=str(raw.get("theme_key", "SILVER")),
                display_mode=str(raw.get("display_mode", "CLASSIC_WHEEL")),
                click_sound_enabled=bool(raw.get("click_sound_enabled", True)),
                music_folders=list(raw.get("music_folders", cls().music_folders)),
            )
        except Exception:
            return cls()

    def save(self) -> None:
        CONFIG_DIR.mkdir(parents=True, exist_ok=True)
        SETTINGS_FILE.write_text(json.dumps(asdict(self), indent=2), encoding="utf-8")


def format_duration(ms: int) -> str:
    total_sec = max(0, int(ms // 1000))
    minutes = total_sec // 60
    seconds = total_sec % 60
    return f"{minutes}:{seconds:02d}"

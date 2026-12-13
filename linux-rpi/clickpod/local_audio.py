import ipaddress
import os
from pathlib import Path
import random
import re
import socket
import time
from typing import Callable, List, Optional, Tuple
from urllib.parse import urljoin, urlparse
import uuid

from mutagen import File as MutagenFile
import pygame
import requests

from .models import DATA_DIR, PlaybackState, TrackItem


AUDIO_EXTENSIONS = {".mp3", ".ogg", ".wav", ".flac", ".m4a", ".opus"}
ALLOWED_DOWNLOAD_EXTS = {"mp3", "ogg", "wav", "flac", "m4a", "opus", "aac"}
MAX_DOWNLOAD_BYTES = 100 * 1024 * 1024  # 100 MB
MAX_REDIRECTS = 3


class LocalAudioEngine:
    """Scans local Linux folders, downloads public HTTPS audio safely, and plays via pygame.mixer."""

    def __init__(self) -> None:
        self.downloads_dir: Path = DATA_DIR / "downloads"
        self.downloads_dir.mkdir(parents=True, exist_ok=True)
        self.playback = PlaybackState(source="LOCAL")
        self._queue: List[TrackItem] = []
        self._index: int = -1
        self._play_offset_ms: int = 0
        self._play_started_at: float = 0.0
        self._mixer_ready = False
        try:
            if not pygame.mixer.get_init():
                pygame.mixer.init(frequency=44100, size=-16, channels=2, buffer=1024)
            pygame.mixer.music.set_volume(self.playback.volume_percent / 100.0)
            self._mixer_ready = True
        except Exception:
            self._mixer_ready = False

    def scan_folders(self, folders: List[str]) -> List[TrackItem]:
        tracks: List[TrackItem] = []
        seen = set()
        for raw_dir in folders:
            base = Path(raw_dir).expanduser()
            if not base.exists() or not base.is_dir():
                continue
            for root, _, files in os.walk(base):
                for name in files:
                    ext = Path(name).suffix.lower()
                    if ext not in AUDIO_EXTENSIONS:
                        continue
                    full = Path(root) / name
                    key = str(full.resolve())
                    if key in seen:
                        continue
                    seen.add(key)
                    tracks.append(self.extract_metadata(full))
                    if len(tracks) >= 500:
                        break
        tracks.sort(key=lambda t: t.title.lower())
        return tracks

    def list_managed_downloads(self) -> List[TrackItem]:
        base_real = os.path.realpath(self.downloads_dir) + os.sep
        items: List[TrackItem] = []
        for path in sorted(self.downloads_dir.iterdir(), key=lambda p: p.stat().st_mtime, reverse=True):
            if path.is_file() and os.path.realpath(path).startswith(base_real) and path.suffix.lower() in AUDIO_EXTENSIONS:
                items.append(self.extract_metadata(path))
        return items

    def total_downloads_bytes(self) -> int:
        return sum(p.stat().st_size for p in self.downloads_dir.iterdir() if p.is_file())

    def delete_managed_download(self, track: TrackItem) -> bool:
        if not track.local_path:
            return False
        target = Path(track.local_path)
        base_real = os.path.realpath(self.downloads_dir) + os.sep
        if not os.path.realpath(target).startswith(base_real):
            return False
        if target.exists() and target.is_file():
            if self.playback.current_track and self.playback.current_track.id == track.id:
                self.pause()
            target.unlink(missing_ok=True)
            return True
        return False

    def download_audio_url(
        self,
        raw_url: str,
        on_progress: Optional[Callable[[int, str], None]] = None,
    ) -> Tuple[Optional[TrackItem], str]:
        url = raw_url.strip()
        if not url:
            return None, "Enter a valid https:// audio URL."

        temp_path: Optional[Path] = None
        try:
            current_url = url
            resp: Optional[requests.Response] = None
            for _ in range(MAX_REDIRECTS + 1):
                self._validate_public_https_url(current_url)
                r = requests.get(
                    current_url,
                    headers={"User-Agent": "ClickPod-Linux/1.0"},
                    stream=True,
                    allow_redirects=False,
                    timeout=20,
                )
                if r.is_redirect or r.status_code in (301, 302, 303, 307, 308):
                    loc = r.headers.get("Location")
                    r.close()
                    if not loc:
                        return None, "Invalid redirect response."
                    current_url = urljoin(current_url, loc)
                    continue
                resp = r
                break

            if resp is None:
                return None, "Too many redirects."

            with resp:
                if not resp.ok:
                    return None, f"Download failed (HTTP {resp.status_code})."

                content_type = resp.headers.get("Content-Type", "").lower()
                path_part = urlparse(current_url).path
                raw_name = Path(path_part).name
                ext_from_url = Path(raw_name).suffix.lstrip(".").lower()
                ext = self._resolve_ext(content_type, ext_from_url)
                if not ext:
                    return None, "URL is not a supported audio format (MP3/FLAC/OGG/WAV/M4A)."

                total = int(resp.headers.get("Content-Length") or 0)
                if total > MAX_DOWNLOAD_BYTES:
                    return None, "Audio file exceeds 100 MB limit."

                safe_base = re.sub(r"[^A-Za-z0-9._-]", "_", Path(raw_name).stem).strip("_")[:40] or "track"
                final_name = f"{safe_base}_{uuid.uuid4().hex[:8]}.{ext}"
                base_real = os.path.realpath(self.downloads_dir) + os.sep
                final_path = self.downloads_dir / final_name
                temp_path = self.downloads_dir / f"{final_name}.part"
                if not os.path.realpath(final_path).startswith(base_real) or not os.path.realpath(temp_path).startswith(base_real):
                    return None, "Invalid destination file path."

                downloaded = 0
                with temp_path.open("wb") as out:
                    for chunk in resp.iter_content(chunk_size=16384):
                        if not chunk:
                            continue
                        downloaded += len(chunk)
                        if downloaded > MAX_DOWNLOAD_BYTES:
                            raise ValueError("Download exceeded 100 MB limit.")
                        out.write(chunk)
                        if on_progress:
                            pct = int((downloaded * 100) / total) if total > 0 else 50
                            on_progress(min(100, pct), f"{safe_base}.{ext}")

                temp_path.replace(final_path)
                temp_path = None
                track = self.extract_metadata(final_path)
                return track, f'Downloaded "{track.title}" offline'
        except Exception as exc:
            if temp_path and temp_path.exists():
                temp_path.unlink(missing_ok=True)
            return None, str(exc)

    def play_track(self, track: TrackItem, queue: List[TrackItem]) -> bool:
        if not self._mixer_ready or not track.local_path:
            return False
        self._queue = queue if queue else [track]
        self._index = next((i for i, t in enumerate(self._queue) if t.id == track.id), 0)
        try:
            pygame.mixer.music.load(track.local_path)
            pygame.mixer.music.play()
            self._play_offset_ms = 0
            self._play_started_at = time.monotonic()
            self.playback = PlaybackState(
                current_track=track,
                is_playing=True,
                progress_ms=0,
                duration_ms=max(track.duration_ms, 1000),
                shuffle_enabled=self.playback.shuffle_enabled,
                repeat_mode=self.playback.repeat_mode,
                volume_percent=self.playback.volume_percent,
                active_device_name="Raspberry Pi Audio",
                source="LOCAL",
            )
            return True
        except Exception:
            return False

    def toggle_play_pause(self) -> None:
        if not self._mixer_ready or not self.playback.current_track:
            return
        if self.playback.is_playing:
            self.pause()
        else:
            pygame.mixer.music.unpause()
            self._play_started_at = time.monotonic()
            self.playback.is_playing = True

    def pause(self) -> None:
        if not self._mixer_ready:
            return
        if self.playback.is_playing:
            self._play_offset_ms = self.current_position_ms()
            pygame.mixer.music.pause()
            self.playback.is_playing = False

    def skip_next(self) -> Optional[TrackItem]:
        if not self._queue:
            return None
        if self.playback.shuffle_enabled and len(self._queue) > 1:
            choices = [i for i in range(len(self._queue)) if i != self._index]
            self._index = random.choice(choices)
        else:
            self._index = (self._index + 1) % len(self._queue)
        nxt = self._queue[self._index]
        self.play_track(nxt, self._queue)
        return nxt

    def skip_previous(self) -> Optional[TrackItem]:
        if self.current_position_ms() > 3500:
            self.seek(0)
            return self.playback.current_track
        if not self._queue:
            return None
        self._index = (self._index - 1) % len(self._queue)
        prev = self._queue[self._index]
        self.play_track(prev, self._queue)
        return prev

    def seek(self, position_ms: int) -> None:
        if not self._mixer_ready or not self.playback.current_track:
            return
        clamped = max(0, min(self.playback.duration_ms, int(position_ms)))
        try:
            pygame.mixer.music.play(start=clamped / 1000.0)
            if not self.playback.is_playing:
                pygame.mixer.music.pause()
            self._play_offset_ms = clamped
            self._play_started_at = time.monotonic()
            self.playback.progress_ms = clamped
        except Exception:
            pass

    def set_volume(self, percent: int) -> int:
        clamped = max(0, min(100, int(percent)))
        self.playback.volume_percent = clamped
        if self._mixer_ready:
            pygame.mixer.music.set_volume(clamped / 100.0)
        return clamped

    def tick(self) -> Optional[TrackItem]:
        """Advances local playback progress and auto-advances when a track ends."""
        if not self._mixer_ready or not self.playback.is_playing or not self.playback.current_track:
            return None
        self.playback.progress_ms = min(self.playback.duration_ms, self.current_position_ms())
        if not pygame.mixer.music.get_busy():
            if self.playback.repeat_mode == "ONE":
                self.play_track(self.playback.current_track, self._queue)
                return self.playback.current_track
            if self.playback.repeat_mode == "ALL" or self._index + 1 < len(self._queue):
                return self.skip_next()
            self.playback.is_playing = False
        return None

    def current_position_ms(self) -> int:
        if not self.playback.is_playing:
            return self._play_offset_ms
        elapsed = int((time.monotonic() - self._play_started_at) * 1000)
        return max(0, self._play_offset_ms + elapsed)

    def extract_metadata(self, path: Path) -> TrackItem:
        title = re.sub(r"_[a-f0-9]{8}$", "", path.stem).replace("_", " ").strip() or path.stem
        artist = "Local Artist"
        album = path.parent.name or "Local Library"
        duration_ms = 0
        art_bytes: Optional[bytes] = None
        try:
            audio = MutagenFile(str(path), easy=False)
            if audio is not None:
                if getattr(audio, "info", None) and getattr(audio.info, "length", None):
                    duration_ms = int(float(audio.info.length) * 1000)
                tags = getattr(audio, "tags", None)
                if tags:
                    title = self._first_tag(tags, ["TIT2", "title", "\xa9nam"]) or title
                    artist = self._first_tag(tags, ["TPE1", "artist", "\xa9ART"]) or artist
                    album = self._first_tag(tags, ["TALB", "album", "\xa9alb"]) or album
                    for k in list(tags.keys()):
                        if str(k).startswith("APIC"):
                            art_bytes = getattr(tags[k], "data", None)
                            break
                pics = getattr(audio, "pictures", None)
                if not art_bytes and pics:
                    art_bytes = getattr(pics[0], "data", None)
        except Exception:
            pass
        return TrackItem(
            id=str(path.resolve()),
            title=title,
            artist=artist,
            album=album,
            duration_ms=duration_ms,
            source="LOCAL",
            local_path=str(path.resolve()),
            artwork_bytes=art_bytes,
        )

    @staticmethod
    def _first_tag(tags, keys: List[str]) -> Optional[str]:
        for k in keys:
            val = tags.get(k)
            if val:
                if isinstance(val, list) and val:
                    return str(val[0]).strip()
                text = getattr(val, "text", None)
                if isinstance(text, list) and text:
                    return str(text[0]).strip()
                return str(val).strip()
        return None

    @staticmethod
    def _validate_public_https_url(url: str) -> None:
        parsed = urlparse(url)
        if parsed.scheme.lower() != "https":
            raise ValueError("Only secure https:// audio links are supported.")
        host = (parsed.hostname or "").lower()
        if not host or host == "localhost" or host.endswith(".local"):
            raise ValueError("Local or private network hosts are not allowed.")
        infos = socket.getaddrinfo(host, parsed.port or 443, type=socket.SOCK_STREAM)
        if not infos:
            raise ValueError("Could not resolve host.")
        for info in infos:
            ip_str = info[4][0]
            ip_obj = ipaddress.ip_address(ip_str)
            if (
                ip_obj.is_private
                or ip_obj.is_loopback
                or ip_obj.is_link_local
                or ip_obj.is_multicast
                or ip_obj.is_reserved
                or ip_obj.is_unspecified
            ):
                raise ValueError("Downloads from private or loopback IP addresses are blocked.")

    @staticmethod
    def _resolve_ext(content_type: str, ext_from_url: str) -> Optional[str]:
        if ext_from_url in ALLOWED_DOWNLOAD_EXTS:
            return ext_from_url
        if "mpeg" in content_type or "mp3" in content_type:
            return "mp3"
        if "flac" in content_type:
            return "flac"
        if "ogg" in content_type or "opus" in content_type:
            return "ogg"
        if "wav" in content_type:
            return "wav"
        if "mp4" in content_type or "m4a" in content_type or "aac" in content_type:
            return "m4a"
        if content_type.startswith("audio/"):
            return "mp3"
        return None

    @staticmethod
    def format_bytes(size: int) -> str:
        if size >= 1024 * 1024:
            return f"{size / (1024 * 1024):.1f} MB"
        if size >= 1024:
            return f"{size // 1024} KB"
        return f"{size} B"

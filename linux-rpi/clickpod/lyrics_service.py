import hashlib
import os
from pathlib import Path
import re
from typing import Dict, List, Optional

import requests

from .models import CACHE_DIR, LyricLine, LyricsResult, TrackItem


LRC_LINE_RE = re.compile(r"\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?\]\s*(.*)")
TITLE_CLEAN_RE = re.compile(
    r"\s*\((?:feat\.|ft\.|Remastered|Deluxe|Radio Edit)[^)]*\)|\s*-\s*(?:Remastered|Radio Edit|Single Version).*$",
    re.IGNORECASE,
)


class LyricsService:
    """LRCLIB synced lyrics client with persistent SHA-256 disk caching."""

    BASE_URL = "https://lrclib.net"

    def __init__(self) -> None:
        self.cache_dir: Path = CACHE_DIR / "lyrics"
        self.cache_dir.mkdir(parents=True, exist_ok=True)
        self._memory: Dict[str, LyricsResult] = {}

    def track_key(self, track: TrackItem) -> str:
        return f"{track.artist.lower()}|{track.title.lower()}"

    def offline_count(self) -> int:
        return sum(1 for p in self.cache_dir.glob("*.lrc") if p.is_file())

    def clear_cache(self) -> None:
        self._memory.clear()
        for p in self.cache_dir.glob("*.lrc"):
            p.unlink(missing_ok=True)

    def fetch_lyrics(self, track: TrackItem, force_network: bool = False) -> LyricsResult:
        key = self.track_key(track)
        if not force_network:
            if key in self._memory:
                return self._memory[key]
            cached = self._read_disk_cache(key)
            if cached:
                self._memory[key] = cached
                return cached

        clean_title = TITLE_CLEAN_RE.sub("", track.title).strip() or track.title
        primary_artist = re.split(r",|&|feat\.|ft\.", track.artist, flags=re.IGNORECASE)[0].strip() or track.artist
        duration_sec = int(track.duration_ms // 1000) if track.duration_ms > 0 else None

        try:
            params: Dict[str, object] = {
                "track_name": clean_title,
                "artist_name": primary_artist,
            }
            if track.album and track.album not in ("Unknown Album", "Downloads", "Local Library"):
                params["album_name"] = track.album
            if duration_sec:
                params["duration"] = duration_sec

            headers = {"User-Agent": "ClickPod-Linux/1.0"}
            resp = requests.get(f"{self.BASE_URL}/api/get", params=params, headers=headers, timeout=12)
            dto = resp.json() if resp.ok else None

            if not dto:
                s_resp = requests.get(
                    f"{self.BASE_URL}/api/search",
                    params={"q": f"{clean_title} {primary_artist}".strip()},
                    headers=headers,
                    timeout=12,
                )
                if s_resp.ok:
                    candidates = s_resp.json() or []
                    dto = next(
                        (c for c in candidates if c.get("syncedLyrics") or c.get("plainLyrics")),
                        None,
                    )

            if dto:
                parsed = self._parse_dto(dto, key)
                if parsed.status in ("SYNCED", "PLAIN"):
                    self._write_disk_cache(key, dto)
                    self._memory[key] = parsed
                return parsed
            return LyricsResult(status="NOT_FOUND", message=f'No lyrics found for "{track.title}".', track_key=key)
        except Exception:
            cached = self._read_disk_cache(key)
            if cached:
                return cached
            return LyricsResult(status="NOT_FOUND", message="Offline or unable to reach LRCLIB.", track_key=key)

    def download_batch(self, tracks: List[TrackItem]) -> int:
        saved = 0
        for track in tracks:
            res = self.fetch_lyrics(track, force_network=False)
            if res.status in ("SYNCED", "PLAIN"):
                saved += 1
        return saved

    def _safe_cache_path(self, key: str) -> Optional[Path]:
        digest = hashlib.sha256(key.encode("utf-8")).hexdigest()
        target = self.cache_dir / f"{digest}.lrc"
        base_real = os.path.realpath(self.cache_dir) + os.sep
        if os.path.realpath(target).startswith(base_real):
            return target
        return None

    def _write_disk_cache(self, key: str, dto: Dict) -> None:
        path = self._safe_cache_path(key)
        if not path:
            return
        if dto.get("syncedLyrics"):
            content = "SYNCED\n" + str(dto["syncedLyrics"])
        elif dto.get("plainLyrics"):
            content = "PLAIN\n" + str(dto["plainLyrics"])
        else:
            return
        try:
            path.write_text(content, encoding="utf-8")
        except Exception:
            pass

    def _read_disk_cache(self, key: str) -> Optional[LyricsResult]:
        path = self._safe_cache_path(key)
        if not path or not path.exists():
            return None
        try:
            raw = path.read_text(encoding="utf-8")
            mode, _, body = raw.partition("\n")
            if mode == "SYNCED":
                lines = self.parse_lrc(body)
                if lines:
                    return LyricsResult(status="SYNCED", synced_lines=lines, track_key=key)
            elif mode == "PLAIN":
                lines = [ln.strip() for ln in body.splitlines() if ln.strip()]
                if lines:
                    return LyricsResult(status="PLAIN", plain_lines=lines, track_key=key)
        except Exception:
            return None
        return None

    def _parse_dto(self, dto: Dict, key: str) -> LyricsResult:
        if dto.get("instrumental") and not dto.get("syncedLyrics") and not dto.get("plainLyrics"):
            return LyricsResult(status="NOT_FOUND", message="Instrumental track.", track_key=key)
        if dto.get("syncedLyrics"):
            lines = self.parse_lrc(str(dto["syncedLyrics"]))
            if lines:
                return LyricsResult(status="SYNCED", synced_lines=lines, track_key=key)
        if dto.get("plainLyrics"):
            lines = [ln.strip() for ln in str(dto["plainLyrics"]).splitlines() if ln.strip()]
            if lines:
                return LyricsResult(status="PLAIN", plain_lines=lines, track_key=key)
        return LyricsResult(status="NOT_FOUND", message="No lyrics available.", track_key=key)

    @staticmethod
    def parse_lrc(content: str) -> List[LyricLine]:
        lines: List[LyricLine] = []
        for raw in content.splitlines():
            match = LRC_LINE_RE.match(raw.strip())
            if not match:
                continue
            mins = int(match.group(1))
            secs = int(match.group(2))
            frac = match.group(3) or ""
            if len(frac) == 1:
                ms = int(frac) * 100
            elif len(frac) == 2:
                ms = int(frac) * 10
            elif len(frac) == 3:
                ms = int(frac)
            else:
                ms = 0
            text = match.group(4).strip()
            if text:
                lines.append(LyricLine(time_ms=mins * 60_000 + secs * 1_000 + ms, text=text))
        lines.sort(key=lambda ln: ln.time_ms)
        return lines

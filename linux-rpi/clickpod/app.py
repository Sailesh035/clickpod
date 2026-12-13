import io
import math
import threading
import time
from typing import Any, List, Optional, Tuple

import pygame
import requests

from .app_launcher import LinuxAppLauncher, RaspberryPiGpioWheel
from .local_audio import LocalAudioEngine
from .lyrics_service import LyricsService
from .models import (
    AlbumItem,
    ClickPodSettings,
    DesktopAppItem,
    LyricsResult,
    PlaybackState,
    PlaylistItem,
    TrackItem,
    format_duration,
)
from .spotify_client import SpotifyLinuxClient
from .themes import ERROR_ROSE, SPOTIFY_EMERALD, THEMES, get_theme
from .ui_renderer import ClickPodRenderer, MenuRow


class ClickPodLinuxApp:
    """Complete ClickPod controller for Linux & Raspberry Pi 3.2-inch screens."""

    def __init__(self, width: int = 320, height: int = 480, fullscreen: bool = False, use_gpio: bool = False) -> None:
        pygame.init()
        flags = pygame.FULLSCREEN if fullscreen else pygame.RESIZABLE
        self.screen = pygame.display.set_mode((width, height), flags)
        pygame.display.set_caption("ClickPod — Linux / Raspberry Pi")
        self.clock = pygame.time.Clock()

        self.settings = ClickPodSettings.load()
        self.spotify = SpotifyLinuxClient()
        self.lyrics_service = LyricsService()
        self.local_audio = LocalAudioEngine()
        self.app_launcher = LinuxAppLauncher()
        self.renderer = ClickPodRenderer()

        self.back_stack: List[Tuple[str, str, Any]] = [("MAIN", "ClickPod", None)]
        self.index_history: List[int] = []
        self.selected_index: int = 0

        self.is_loading: bool = False
        self.status_banner: str = ""
        self.banner_until: float = 0.0

        self.liked_tracks: List[TrackItem] = []
        self.playlists: List[PlaylistItem] = []
        self.active_playlist_tracks: List[TrackItem] = []
        self.saved_albums: List[AlbumItem] = []
        self.active_album_tracks: List[TrackItem] = []
        self.recent_tracks: List[TrackItem] = []
        self.local_tracks: List[TrackItem] = self.local_audio.scan_folders(self.settings.music_folders)
        self.downloaded_tracks: List[TrackItem] = self.local_audio.list_managed_downloads()
        self.installed_apps: List[DesktopAppItem] = self.app_launcher.load_apps()
        self.search_results: List[TrackItem] = []

        self.input_text: str = ""
        self.download_progress: Optional[Tuple[int, str]] = None

        self.playback: PlaybackState = PlaybackState()
        self.lyrics: LyricsResult = LyricsResult()
        self._last_lyrics_track_id: str = ""
        self.artwork_surface: Optional[pygame.Surface] = None
        self._last_art_key: str = ""

        self.scrub_mode: bool = False
        self.show_volume_until: float = 0.0
        self.manual_lyric_index: Optional[int] = None
        self.manual_lyric_until: float = 0.0

        self._dragging_wheel: bool = False
        self._wheel_did_scroll: bool = False
        self._wheel_last_angle: Optional[float] = None
        self._wheel_accum: float = 0.0
        self._wheel_active_angle: Optional[float] = None
        self._last_spotify_poll: float = 0.0
        self._last_tick_at: float = time.monotonic()

        self.gpio: Optional[RaspberryPiGpioWheel] = None
        if use_gpio:
            self.gpio = RaspberryPiGpioWheel(
                on_scroll=self.on_wheel_scroll,
                on_select=self.on_center_press,
                on_menu=self.navigate_back,
                on_play_pause=self.toggle_play_pause,
                on_next=self.skip_next,
                on_prev=self.skip_previous,
            )

        self.running = True

    def run(self) -> None:
        while self.running:
            self._handle_events()
            self._update_timers()
            self._render()
            self.clock.tick(60)
        if self.gpio:
            self.gpio.close()
        pygame.quit()

    def _current_screen(self) -> Tuple[str, str, Any]:
        return self.back_stack[-1]

    def _show_banner(self, text: str, duration: float = 3.5) -> None:
        self.status_banner = text
        self.banner_until = time.monotonic() + duration

    def navigate_to(self, screen_id: str, title: str, payload: Any = None) -> None:
        self.index_history.append(self.selected_index)
        self.back_stack.append((screen_id, title, payload))
        if screen_id == "THEMES":
            self.selected_index = next(
                (i for i, t in enumerate(THEMES) if t.key == self.settings.theme_key),
                0,
            )
        else:
            self.selected_index = 0
        self.scrub_mode = False
        self.manual_lyric_index = None
        self._on_screen_entered(screen_id, payload)

    def navigate_back(self) -> None:
        if len(self.back_stack) <= 1:
            return
        self.back_stack.pop()
        self.selected_index = self.index_history.pop() if self.index_history else 0
        self.scrub_mode = False
        self.manual_lyric_index = None

    def on_wheel_scroll(self, delta: int) -> None:
        if delta == 0:
            return
        screen_id, _, _ = self._current_screen()
        if screen_id == "NOW_PLAYING":
            if self.scrub_mode and self.playback.duration_ms > 0:
                step = max(3000, min(10000, self.playback.duration_ms // 40))
                self.seek_to(self.playback.progress_ms + delta * step)
            else:
                new_vol = max(0, min(100, self.playback.volume_percent + delta * 5))
                self.playback.volume_percent = new_vol
                self.show_volume_until = time.monotonic() + 1.8
                if self.playback.source == "LOCAL":
                    self.local_audio.set_volume(new_vol)
                elif self.playback.source == "SPOTIFY":
                    threading.Thread(target=self.spotify.set_volume, args=(new_vol,), daemon=True).start()
            return

        if screen_id == "LYRICS":
            total = len(self.lyrics.synced_lines) if self.lyrics.status == "SYNCED" else len(self.lyrics.plain_lines)
            if total > 0:
                base = self.manual_lyric_index if self.manual_lyric_index is not None else self._active_lyric_index()
                self.manual_lyric_index = max(0, min(total - 1, base + delta))
                self.manual_lyric_until = time.monotonic() + 4.5
            return

        if screen_id == "THEMES":
            nxt = max(0, min(len(THEMES) - 1, self.selected_index + delta))
            if nxt != self.selected_index:
                self.selected_index = nxt
                self.settings.theme_key = THEMES[nxt].key
                self.settings.save()
            return

        rows = self._build_current_rows()
        if rows:
            self.selected_index = max(0, min(len(rows) - 1, self.selected_index + delta))

    def on_center_press(self) -> None:
        screen_id, _, payload = self._current_screen()
        idx = self.selected_index

        if screen_id == "MAIN":
            routes = [
                ("SPOTIFY_HUB", "Spotify"),
                ("DOWNLOADS", "Downloads"),
                ("LOCAL_LIBRARY", "My Library"),
                ("LYRICS", "Lyrics"),
                ("APPS", "Apps"),
                ("SEARCH", "Search"),
                ("NOW_PLAYING", "Now Playing"),
                ("SETTINGS", "Settings"),
            ]
            if 0 <= idx < len(routes):
                self.navigate_to(routes[idx][0], routes[idx][1])
        elif screen_id == "SPOTIFY_HUB":
            self._handle_spotify_hub(idx)
        elif screen_id == "SPOTIFY_LIKED" and 0 <= idx < len(self.liked_tracks):
            self._play_spotify_track(self.liked_tracks[idx], None)
        elif screen_id == "SPOTIFY_PLAYLISTS" and 0 <= idx < len(self.playlists):
            pl = self.playlists[idx]
            self.navigate_to("SPOTIFY_PLAYLIST_TRACKS", pl.name, pl)
        elif screen_id == "SPOTIFY_PLAYLIST_TRACKS" and 0 <= idx < len(self.active_playlist_tracks):
            pl: PlaylistItem = payload
            self._play_spotify_track(self.active_playlist_tracks[idx], pl.uri)
        elif screen_id == "SPOTIFY_ALBUMS" and 0 <= idx < len(self.saved_albums):
            alb = self.saved_albums[idx]
            self.navigate_to("SPOTIFY_ALBUM_TRACKS", alb.name, alb)
        elif screen_id == "SPOTIFY_ALBUM_TRACKS" and 0 <= idx < len(self.active_album_tracks):
            alb: AlbumItem = payload
            self._play_spotify_track(self.active_album_tracks[idx], alb.uri)
        elif screen_id == "SPOTIFY_RECENT" and 0 <= idx < len(self.recent_tracks):
            self._play_spotify_track(self.recent_tracks[idx], None)
        elif screen_id == "LOCAL_LIBRARY":
            if idx == 0:
                self.local_tracks = self.local_audio.scan_folders(self.settings.music_folders)
                self._show_banner(f"Scanned {len(self.local_tracks)} local tracks")
            elif 1 <= idx <= len(self.local_tracks):
                self._play_local_track(self.local_tracks[idx - 1], self.local_tracks)
        elif screen_id == "DOWNLOADS":
            self._handle_downloads_select(idx)
        elif screen_id == "DOWNLOAD_URL":
            self._start_url_download()
        elif screen_id == "APPS" and 0 <= idx < len(self.installed_apps):
            app = self.installed_apps[idx]
            ok = self.app_launcher.launch(app)
            self._show_banner(f"Launched {app.name}" if ok else f"Failed to launch {app.name}")
        elif screen_id == "THEMES" and 0 <= idx < len(THEMES):
            self.settings.theme_key = THEMES[idx].key
            self.settings.save()
            self._show_banner(f"Theme: {THEMES[idx].label}")
        elif screen_id == "SEARCH":
            if self.search_results and 0 <= idx < len(self.search_results):
                t = self.search_results[idx]
                if t.source == "SPOTIFY":
                    self._play_spotify_track(t, None)
                else:
                    self._play_local_track(t, self.search_results)
            else:
                self._run_search()
        elif screen_id == "NOW_PLAYING":
            self.scrub_mode = not self.scrub_mode
            self.show_volume_until = 0.0
        elif screen_id == "LYRICS":
            if self.lyrics.status == "SYNCED" and self.manual_lyric_index is not None:
                if 0 <= self.manual_lyric_index < len(self.lyrics.synced_lines):
                    self.seek_to(self.lyrics.synced_lines[self.manual_lyric_index].time_ms)
                    self.manual_lyric_index = None
            else:
                self.toggle_play_pause()
        elif screen_id == "SETTINGS":
            self._handle_settings(idx)

    def toggle_play_pause(self) -> None:
        if self.playback.source == "LOCAL":
            self.local_audio.toggle_play_pause()
            self.playback = self.local_audio.playback
        elif self.playback.source == "SPOTIFY":
            currently = self.playback.is_playing
            self.playback.is_playing = not currently
            threading.Thread(target=self.spotify.play_pause, args=(currently,), daemon=True).start()
        else:
            pool = self.downloaded_tracks or self.local_tracks
            if pool:
                self._play_local_track(pool[0], pool)
            else:
                threading.Thread(target=self.spotify.play_pause, args=(False,), daemon=True).start()

    def skip_next(self) -> None:
        if self.playback.source == "LOCAL":
            nxt = self.local_audio.skip_next()
            self.playback = self.local_audio.playback
            if nxt:
                self._on_track_changed(nxt)
        else:
            threading.Thread(target=self.spotify.skip_next, daemon=True).start()

    def skip_previous(self) -> None:
        if self.playback.source == "LOCAL":
            prev = self.local_audio.skip_previous()
            self.playback = self.local_audio.playback
            if prev:
                self._on_track_changed(prev)
        else:
            threading.Thread(target=self.spotify.skip_previous, daemon=True).start()

    def seek_to(self, position_ms: int) -> None:
        clamped = max(0, min(self.playback.duration_ms, int(position_ms)))
        self.playback.progress_ms = clamped
        if self.playback.source == "LOCAL":
            self.local_audio.seek(clamped)
        elif self.playback.source == "SPOTIFY":
            threading.Thread(target=self.spotify.seek, args=(clamped,), daemon=True).start()

    def _handle_spotify_hub(self, idx: int) -> None:
        if not self.spotify.is_connected and self.spotify.offline_track_count == 0:
            self._show_banner("Opening Spotify login in browser…")
            self.spotify.start_pkce_sign_in(lambda ok, msg: self._show_banner(msg))
            return
        if idx == 0:
            self.navigate_to("SPOTIFY_LIKED", "Liked Songs")
        elif idx == 1:
            self.navigate_to("SPOTIFY_PLAYLISTS", "Playlists")
        elif idx == 2:
            self.navigate_to("SPOTIFY_ALBUMS", "Saved Albums")
        elif idx == 3:
            self.navigate_to("SPOTIFY_RECENT", "Recently Played")
        elif idx == 4:
            self._sync_spotify_offline()
        elif idx == 5:
            self.spotify.disconnect()
            self._show_banner("Disconnected from Spotify")

    def _handle_downloads_select(self, idx: int) -> None:
        if idx == 0:
            self._sync_spotify_offline()
        elif idx == 1:
            self.input_text = ""
            self.navigate_to("DOWNLOAD_URL", "Download URL")
        elif idx == 2:
            self.local_tracks = self.local_audio.scan_folders(self.settings.music_folders)
            self.downloaded_tracks = self.local_audio.list_managed_downloads()
            self._show_banner(f"Rescanned {len(self.local_tracks) + len(self.downloaded_tracks)} offline tracks")
        elif idx == 3:
            self._download_all_lyrics()
        elif 4 <= idx < 4 + len(self.downloaded_tracks):
            t = self.downloaded_tracks[idx - 4]
            self._play_local_track(t, self.downloaded_tracks)
        elif idx == 4 + len(self.downloaded_tracks) and self.lyrics_service.offline_count() > 0:
            self.lyrics_service.clear_cache()
            self._show_banner("Cleared offline lyrics cache")

    def _handle_settings(self, idx: int) -> None:
        if idx == 0:
            self.navigate_to("THEMES", "Themes")
        elif idx == 1:
            self.settings.display_mode = (
                "FULL_LCD" if self.settings.display_mode == "CLASSIC_WHEEL" else "CLASSIC_WHEEL"
            )
            self.settings.save()
        elif idx == 2:
            self.settings.click_sound_enabled = not self.settings.click_sound_enabled
            self.settings.save()
        elif idx == 3:
            if self.spotify.is_connected:
                self.spotify.disconnect()
                self._show_banner("Disconnected from Spotify")
            else:
                self._show_banner("Opening Spotify OAuth in browser…")
                self.spotify.start_pkce_sign_in(lambda ok, msg: self._show_banner(msg))

    def _on_screen_entered(self, screen_id: str, payload: Any) -> None:
        if screen_id == "APPS":
            self.installed_apps = self.app_launcher.load_apps()
        elif screen_id == "SPOTIFY_LIKED":
            self._bg(lambda: self._load_liked())
        elif screen_id == "SPOTIFY_PLAYLISTS":
            self._bg(lambda: self._load_playlists())
        elif screen_id == "SPOTIFY_PLAYLIST_TRACKS" and payload is not None:
            self._bg(lambda: self._load_playlist_tracks(payload))
        elif screen_id == "SPOTIFY_ALBUMS":
            self._bg(lambda: self._load_albums())
        elif screen_id == "SPOTIFY_ALBUM_TRACKS" and payload is not None:
            self._bg(lambda: self._load_album_tracks(payload))
        elif screen_id == "SPOTIFY_RECENT":
            self._bg(lambda: self._load_recent())
        elif screen_id == "LYRICS" and self.playback.current_track:
            self._on_track_changed(self.playback.current_track)

    def _bg(self, fn) -> None:
        def runner() -> None:
            self.is_loading = True
            try:
                fn()
            finally:
                self.is_loading = False

        threading.Thread(target=runner, daemon=True).start()

    def _load_liked(self) -> None:
        tracks, offline = self.spotify.get_liked_tracks()
        self.liked_tracks = tracks
        if offline and tracks:
            self._show_banner(f"Offline Spotify cache ({len(tracks)} liked)")

    def _load_playlists(self) -> None:
        pls, offline = self.spotify.get_playlists()
        self.playlists = pls
        if offline and pls:
            self._show_banner(f"Offline playlists ({len(pls)})")

    def _load_playlist_tracks(self, pl: PlaylistItem) -> None:
        tracks, _ = self.spotify.get_playlist_tracks(pl)
        self.active_playlist_tracks = tracks

    def _load_albums(self) -> None:
        albs, _ = self.spotify.get_saved_albums()
        self.saved_albums = albs

    def _load_album_tracks(self, alb: AlbumItem) -> None:
        tracks, _ = self.spotify.get_album_tracks(alb)
        self.active_album_tracks = tracks

    def _load_recent(self) -> None:
        tracks, _ = self.spotify.get_recently_played()
        self.recent_tracks = tracks

    def _sync_spotify_offline(self) -> None:
        if not self.spotify.is_connected:
            self._show_banner("Connect Spotify first")
            return

        def worker() -> None:
            self._show_banner("Syncing Spotify catalog & lyrics offline…")
            total, tracks = self.spotify.sync_offline_catalog()
            saved = self.lyrics_service.download_batch(tracks[:35])
            self._show_banner(f"Synced {total} Spotify items + {saved} lyrics")

        self._bg(worker)

    def _download_all_lyrics(self) -> None:
        pool = list(self.downloaded_tracks) + list(self.local_tracks) + list(self.liked_tracks[:25])
        if not pool:
            self._show_banner("No tracks available to cache lyrics")
            return

        def worker() -> None:
            saved = self.lyrics_service.download_batch(pool)
            self._show_banner(f"Cached offline lyrics for {saved}/{len(pool)} tracks")

        self._bg(worker)

    def _start_url_download(self) -> None:
        url = self.input_text.strip()
        if not url or self.download_progress is not None:
            return

        def worker() -> None:
            self.download_progress = (0, "Connecting…")
            track, msg = self.local_audio.download_audio_url(
                url,
                on_progress=lambda pct, name: setattr(self, "download_progress", (pct, name)),
            )
            self.download_progress = None
            self._show_banner(msg)
            if track:
                self.input_text = ""
                self.downloaded_tracks = self.local_audio.list_managed_downloads()
                self.lyrics_service.fetch_lyrics(track)

        threading.Thread(target=worker, daemon=True).start()

    def _run_search(self) -> None:
        q = self.input_text.strip()
        if not q:
            return

        def worker() -> None:
            results = self.spotify.search_tracks(q) if self.spotify.is_connected else []
            if not results:
                ql = q.lower()
                pool = self.downloaded_tracks + self.local_tracks + self.liked_tracks
                results = [t for t in pool if ql in t.title.lower() or ql in t.artist.lower()]
            self.search_results = results
            self.selected_index = 0
            if not results:
                self._show_banner(f'No matches for "{q}"')

        self._bg(worker)

    def _play_spotify_track(self, track: TrackItem, context_uri: Optional[str]) -> None:
        if not track.spotify_uri:
            return
        self.local_audio.pause()
        self.playback = PlaybackState(
            current_track=track,
            is_playing=True,
            progress_ms=0,
            duration_ms=track.duration_ms,
            volume_percent=self.playback.volume_percent,
            active_device_name="Spotify",
            source="SPOTIFY",
        )
        self._on_track_changed(track)
        self.navigate_to("NOW_PLAYING", "Now Playing")

        def worker() -> None:
            ok, msg = self.spotify.play_track(track.spotify_uri or "", context_uri)
            if not ok and msg:
                self.playback.is_playing = False
                self._show_banner(msg)

        threading.Thread(target=worker, daemon=True).start()

    def _play_local_track(self, track: TrackItem, queue: List[TrackItem]) -> None:
        if self.local_audio.play_track(track, queue):
            self.playback = self.local_audio.playback
            self._on_track_changed(track)
            self.navigate_to("NOW_PLAYING", "Now Playing")
        else:
            self._show_banner("Could not play audio file on mixer")

    def _on_track_changed(self, track: TrackItem) -> None:
        key = f"{track.id}|{track.title}|{track.artist}"
        if key != self._last_lyrics_track_id:
            self._last_lyrics_track_id = key
            self.lyrics = LyricsResult(status="LOADING", track_key=key)

            def fetch_lrc() -> None:
                self.lyrics = self.lyrics_service.fetch_lyrics(track)

            threading.Thread(target=fetch_lrc, daemon=True).start()

        art_key = track.artwork_url or track.id
        if art_key != self._last_art_key:
            self._last_art_key = art_key
            self.artwork_surface = None
            if track.artwork_bytes:
                try:
                    self.artwork_surface = pygame.image.load(io.BytesIO(track.artwork_bytes))
                except Exception:
                    self.artwork_surface = None
            elif track.artwork_url and track.artwork_url.startswith("https://"):
                def fetch_art(url: str) -> None:
                    try:
                        r = requests.get(url, timeout=10)
                        if r.ok:
                            self.artwork_surface = pygame.image.load(io.BytesIO(r.content))
                    except Exception:
                        pass

                threading.Thread(target=fetch_art, args=(track.artwork_url,), daemon=True).start()

    def _active_lyric_index(self) -> int:
        if self.lyrics.status != "SYNCED" or not self.lyrics.synced_lines:
            return 0
        pos = self.playback.progress_ms
        idx = 0
        for i, line in enumerate(self.lyrics.synced_lines):
            if line.time_ms <= pos + 200:
                idx = i
            else:
                break
        return idx

    def _update_timers(self) -> None:
        now = time.monotonic()
        dt_ms = int((now - self._last_tick_at) * 1000)
        self._last_tick_at = now

        if self.status_banner and now > self.banner_until:
            self.status_banner = ""
        if self.manual_lyric_index is not None and now > self.manual_lyric_until:
            self.manual_lyric_index = None

        if self.playback.source == "LOCAL":
            nxt = self.local_audio.tick()
            self.playback = self.local_audio.playback
            if nxt:
                self._on_track_changed(nxt)
        elif self.playback.source == "SPOTIFY" and self.playback.is_playing and self.playback.duration_ms > 0:
            self.playback.progress_ms = min(self.playback.duration_ms, self.playback.progress_ms + dt_ms)

        if self.spotify.is_connected and now - self._last_spotify_poll > 4.0:
            self._last_spotify_poll = now
            threading.Thread(target=self._poll_spotify_once, daemon=True).start()

    def _poll_spotify_once(self) -> None:
        remote = self.spotify.get_playback_state()
        if remote and remote.current_track:
            if self.playback.source != "LOCAL" or not self.local_audio.playback.is_playing or remote.is_playing:
                self.playback = remote
                self._on_track_changed(remote.current_track)

    def _handle_events(self) -> None:
        screen_id, _, _ = self._current_screen()
        is_text_screen = screen_id in ("SEARCH", "DOWNLOAD_URL")

        for event in pygame.event.get():
            if event.type == pygame.QUIT:
                self.running = False
            elif event.type == pygame.KEYDOWN:
                if event.key == pygame.K_ESCAPE:
                    self.navigate_back()
                elif event.key == pygame.K_UP:
                    self.on_wheel_scroll(-1)
                elif event.key == pygame.K_DOWN:
                    self.on_wheel_scroll(1)
                elif event.key == pygame.K_RETURN:
                    if screen_id == "SEARCH":
                        self._run_search()
                    elif screen_id == "DOWNLOAD_URL":
                        self._start_url_download()
                    else:
                        self.on_center_press()
                elif is_text_screen and event.key == pygame.K_BACKSPACE:
                    self.input_text = self.input_text[:-1]
                elif is_text_screen and event.unicode and event.unicode.isprintable():
                    self.input_text += event.unicode
                elif not is_text_screen:
                    if event.key == pygame.K_BACKSPACE:
                        self.navigate_back()
                    elif event.key == pygame.K_SPACE:
                        self.toggle_play_pause()
                    elif event.key == pygame.K_RIGHT:
                        self.skip_next()
                    elif event.key == pygame.K_LEFT:
                        self.skip_previous()
                    elif event.key == pygame.K_l:
                        self.navigate_to("LYRICS", "Lyrics")
                    elif event.key == pygame.K_t:
                        self.navigate_to("THEMES", "Themes")
            elif event.type == pygame.MOUSEWHEEL:
                self.on_wheel_scroll(-event.y)
            elif event.type == pygame.MOUSEBUTTONDOWN and event.button == 1:
                self._on_pointer_down(event.pos)
            elif event.type == pygame.MOUSEMOTION and self._dragging_wheel:
                self._on_pointer_drag(event.pos)
            elif event.type == pygame.MOUSEBUTTONUP and event.button == 1:
                self._on_pointer_up(event.pos)

    def _on_pointer_down(self, pos: Tuple[int, int]) -> None:
        geom = self.renderer.wheel_geom
        if geom:
            dx = pos[0] - geom.center[0]
            dy = pos[1] - geom.center[1]
            dist = math.hypot(dx, dy)
            if geom.inner_radius <= dist <= geom.outer_radius:
                self._dragging_wheel = True
                self._wheel_did_scroll = False
                self._wheel_last_angle = math.degrees(math.atan2(dy, dx))
                self._wheel_active_angle = self._wheel_last_angle
                self._wheel_accum = 0.0
                return

    def _on_pointer_drag(self, pos: Tuple[int, int]) -> None:
        geom = self.renderer.wheel_geom
        if not geom:
            return
        dx = pos[0] - geom.center[0]
        dy = pos[1] - geom.center[1]
        if math.hypot(dx, dy) < geom.inner_radius * 0.75:
            return
        angle = math.degrees(math.atan2(dy, dx))
        self._wheel_active_angle = angle
        if self._wheel_last_angle is not None:
            delta = angle - self._wheel_last_angle
            while delta > 180.0:
                delta -= 360.0
            while delta < -180.0:
                delta += 360.0
            self._wheel_accum += delta
            while self._wheel_accum >= 18.0:
                self._wheel_accum -= 18.0
                self._wheel_did_scroll = True
                self.on_wheel_scroll(1)
            while self._wheel_accum <= -18.0:
                self._wheel_accum += 18.0
                self._wheel_did_scroll = True
                self.on_wheel_scroll(-1)
        self._wheel_last_angle = angle

    def _on_pointer_up(self, pos: Tuple[int, int]) -> None:
        was_scroll = self._wheel_did_scroll
        self._dragging_wheel = False
        self._wheel_did_scroll = False
        self._wheel_last_angle = None
        self._wheel_active_angle = None
        self._wheel_accum = 0.0
        if was_scroll:
            return

        # Check Click Wheel tap zones
        geom = self.renderer.wheel_geom
        if geom:
            if geom.center_rect.collidepoint(pos):
                self.on_center_press()
                return
            if geom.menu_rect.collidepoint(pos):
                self.navigate_back()
                return
            if geom.play_rect.collidepoint(pos):
                self.toggle_play_pause()
                return
            if geom.next_rect.collidepoint(pos):
                self.skip_next()
                return
            if geom.prev_rect.collidepoint(pos):
                self.skip_previous()
                return

        # Check Full LCD dock buttons
        for key, rect in self.renderer.dock_hitboxes.items():
            if rect.collidepoint(pos):
                if key == "MENU":
                    self.navigate_back()
                elif key == "PREV":
                    self.skip_previous()
                elif key == "PLAY":
                    self.toggle_play_pause()
                elif key == "NEXT":
                    self.skip_next()
                elif key == "LYRICS":
                    self.navigate_to("LYRICS", "Lyrics")
                return

        # Check Now Playing lyrics pill
        if self.renderer.lyrics_jump_rect and self.renderer.lyrics_jump_rect.collidepoint(pos):
            self.navigate_to("LYRICS", "Lyrics")
            return

        # Check Synced Lyrics tap-to-seek
        for rect, ts_ms in self.renderer.lyrics_hitboxes:
            if rect.collidepoint(pos):
                self.seek_to(ts_ms)
                return

        # Check LCD menu rows
        for rect, idx in self.renderer.row_hitboxes:
            if rect.collidepoint(pos):
                self.selected_index = idx
                self.on_center_press()
                return

    def _build_current_rows(self) -> List[MenuRow]:
        screen_id, _, _ = self._current_screen()
        theme = get_theme(self.settings.theme_key)

        if screen_id == "MAIN":
            off_count = len(self.downloaded_tracks) + self.spotify.offline_track_count
            lrc_count = self.lyrics_service.offline_count()
            return [
                MenuRow("Spotify", badge="LIVE" if self.spotify.is_connected else "SIGN IN", accent=SPOTIFY_EMERALD),
                MenuRow("Downloads", badge=str(off_count) if off_count else "OFFLINE", accent=theme.lcd.lyric_glow),
                MenuRow("My Library", badge=str(len(self.local_tracks)), accent=theme.lcd.highlight_top),
                MenuRow("Lyrics", badge=f"{lrc_count} LRC" if lrc_count else "SYNC", accent=theme.lcd.lyric_glow),
                MenuRow("Apps", badge=str(len(self.installed_apps))),
                MenuRow("Search"),
                MenuRow("Now Playing", badge="PLAY" if self.playback.is_playing else ""),
                MenuRow("Settings"),
            ]
        if screen_id == "SPOTIFY_HUB":
            if not self.spotify.is_connected and self.spotify.offline_track_count == 0:
                return [
                    MenuRow(
                        "Sign In with Spotify",
                        subtitle="OAuth PKCE via 127.0.0.1:8888/callback",
                        badge="PKCE",
                        accent=SPOTIFY_EMERALD,
                        chevron=False,
                    )
                ]
            return [
                MenuRow("Liked Songs", badge=str(len(self.liked_tracks)) if self.liked_tracks else "", accent=SPOTIFY_EMERALD),
                MenuRow("Playlists", badge=str(len(self.playlists)) if self.playlists else ""),
                MenuRow("Saved Albums", badge=str(len(self.saved_albums)) if self.saved_albums else ""),
                MenuRow("Recently Played"),
                MenuRow("Sync Spotify Offline", subtitle="Cache playlists & lyrics", badge="SYNC", accent=theme.lcd.lyric_glow, chevron=False),
                MenuRow("Disconnect Spotify", accent=ERROR_ROSE, chevron=False),
            ]
        if screen_id == "SPOTIFY_LIKED":
            return [MenuRow(t.title, t.artist, format_duration(t.duration_ms)) for t in self.liked_tracks]
        if screen_id == "SPOTIFY_PLAYLISTS":
            return [MenuRow(p.name, f"{p.owner_name} • {p.track_count} tracks") for p in self.playlists]
        if screen_id == "SPOTIFY_PLAYLIST_TRACKS":
            return [MenuRow(t.title, t.artist, format_duration(t.duration_ms)) for t in self.active_playlist_tracks]
        if screen_id == "SPOTIFY_ALBUMS":
            return [MenuRow(a.name, f"{a.artist} • {a.track_count} tracks") for a in self.saved_albums]
        if screen_id == "SPOTIFY_ALBUM_TRACKS":
            return [MenuRow(t.title, t.artist, format_duration(t.duration_ms)) for t in self.active_album_tracks]
        if screen_id == "SPOTIFY_RECENT":
            return [MenuRow(t.title, t.artist, format_duration(t.duration_ms)) for t in self.recent_tracks]
        if screen_id == "LOCAL_LIBRARY":
            rows = [MenuRow("Rescan ~/Music & ~/Downloads", subtitle="Refresh local tracks", badge="SCAN", chevron=False)]
            rows.extend(MenuRow(t.title, t.artist, format_duration(t.duration_ms)) for t in self.local_tracks)
            return rows
        if screen_id == "DOWNLOADS":
            size_lbl = self.local_audio.format_bytes(self.local_audio.total_downloads_bytes())
            rows = [
                MenuRow("Sync Spotify Offline", subtitle="Cache Spotify catalog & lyrics", badge=str(self.spotify.offline_track_count), accent=SPOTIFY_EMERALD, chevron=False),
                MenuRow("Download Audio URL", subtitle="Save direct https:// MP3/FLAC/OGG", badge=size_lbl),
                MenuRow("Rescan Downloads Folder", subtitle="Scan ~/Downloads & ~/Music", chevron=False),
                MenuRow("Download Offline Lyrics", subtitle="Cache .lrc lyrics on Pi", badge=str(self.lyrics_service.offline_count()), accent=theme.lcd.lyric_glow, chevron=False),
            ]
            rows.extend(MenuRow(t.title, t.artist, format_duration(t.duration_ms)) for t in self.downloaded_tracks)
            if self.lyrics_service.offline_count() > 0:
                rows.append(MenuRow("Clear Offline Lyrics Cache", accent=ERROR_ROSE, chevron=False))
            return rows
        if screen_id == "APPS":
            return [MenuRow(a.name, "Spotify" if a.is_spotify else "", "OPEN" if a.is_spotify else "") for a in self.installed_apps]
        if screen_id == "THEMES":
            return [
                MenuRow(
                    t.label,
                    t.subtitle,
                    badge="ON" if t.key == self.settings.theme_key else "",
                    swatch=t.swatch,
                    chevron=False,
                )
                for t in THEMES
            ]
        if screen_id == "SEARCH":
            return [MenuRow(t.title, t.artist, format_duration(t.duration_ms)) for t in self.search_results]
        if screen_id == "SETTINGS":
            return [
                MenuRow("Themes", badge=theme.label),
                MenuRow("3.2\" Layout", badge="WHEEL" if self.settings.display_mode == "CLASSIC_WHEEL" else "FULL LCD", chevron=False),
                MenuRow("Wheel Click Sound", badge="ON" if self.settings.click_sound_enabled else "OFF", chevron=False),
                MenuRow("Spotify Account", badge="LIVE" if self.spotify.is_connected else "SIGN IN", accent=SPOTIFY_EMERALD, chevron=False),
            ]
        return []

    def _render(self) -> None:
        theme = get_theme(self.settings.theme_key)
        screen_id, header_title, _ = self._current_screen()
        rows = self._build_current_rows()
        if rows and self.selected_index >= len(rows):
            self.selected_index = len(rows) - 1

        prompt = "Paste https:// MP3/FLAC/OGG link…" if screen_id == "DOWNLOAD_URL" else "Search Spotify or local songs…"
        self.renderer.draw_frame(
            surface=self.screen,
            theme=theme,
            display_mode=self.settings.display_mode,
            screen_name=screen_id,
            header_title=header_title,
            is_spotify_connected=self.spotify.is_connected,
            is_loading=self.is_loading,
            status_banner=self.status_banner,
            rows=rows,
            selected_index=self.selected_index,
            playback=self.playback,
            lyrics=self.lyrics,
            active_lyric_index=self._active_lyric_index(),
            manual_lyric_index=self.manual_lyric_index,
            scrub_mode=self.scrub_mode,
            show_volume=time.monotonic() < self.show_volume_until,
            input_text=self.input_text,
            input_prompt=prompt,
            download_progress=self.download_progress,
            artwork_surface=self.artwork_surface,
            wheel_active_angle=self._wheel_active_angle,
        )
        pygame.display.flip()

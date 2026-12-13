import base64
import hashlib
import hmac
import html
from http.server import BaseHTTPRequestHandler, HTTPServer
import json
import os
from pathlib import Path
import secrets
import shutil
import subprocess
import threading
import time
from typing import Callable, Dict, List, Optional, Tuple
from urllib.parse import parse_qs, urlencode, urlparse
import webbrowser

import requests

from .models import AlbumItem, CONFIG_DIR, PlaybackState, PlaylistItem, TrackItem


TOKEN_FILE = CONFIG_DIR / "spotify_tokens.json"
OFFLINE_SNAPSHOT_FILE = CONFIG_DIR / "spotify_offline_snapshot.json"
PLACEHOLDER_CLIENT_ID = "MY_SPOTIFY_CLIENT_ID"

SCOPES = " ".join(
    [
        "user-read-private",
        "user-library-read",
        "playlist-read-private",
        "playlist-read-collaborative",
        "user-read-playback-state",
        "user-modify-playback-state",
        "user-read-currently-playing",
        "user-read-recently-played",
    ]
)


class SpotifyLinuxClient:
    """Spotify OAuth 2.0 PKCE + Web API + Offline Snapshot + MPRIS fallback for Linux/RPi."""

    AUTH_URL = "https://accounts.spotify.com/authorize"
    TOKEN_URL = "https://accounts.spotify.com/api/token"
    API_BASE = "https://api.spotify.com/v1"

    def __init__(self) -> None:
        self.client_id = os.environ.get("SPOTIFY_CLIENT_ID", "").strip()
        self.redirect_port = int(os.environ.get("SPOTIFY_REDIRECT_PORT", "8888"))
        self.redirect_uri = f"http://127.0.0.1:{self.redirect_port}/callback"
        self._lock = threading.Lock()
        self._tokens: Optional[Dict] = self._load_tokens()
        self.offline_snapshot: Dict = self._load_offline_snapshot()
        self._oauth_server: Optional[HTTPServer] = None

    @property
    def is_configured(self) -> bool:
        return bool(self.client_id) and self.client_id != PLACEHOLDER_CLIENT_ID

    @property
    def is_connected(self) -> bool:
        return bool(self._tokens and self._tokens.get("access_token"))

    @property
    def offline_track_count(self) -> int:
        liked = len(self.offline_snapshot.get("liked_tracks", []))
        pl = sum(len(p.get("tracks", [])) for p in self.offline_snapshot.get("playlists", []))
        alb = sum(len(a.get("tracks", [])) for a in self.offline_snapshot.get("albums", []))
        return liked + pl + alb

    def start_pkce_sign_in(self, on_complete: Callable[[bool, str], None]) -> None:
        if not self.is_configured:
            on_complete(False, "Set SPOTIFY_CLIENT_ID in linux-rpi/.env first.")
            return

        verifier = secrets.token_urlsafe(64)
        state = secrets.token_urlsafe(32)
        digest = hashlib.sha256(verifier.encode("ascii")).digest()
        challenge = base64.urlsafe_b64encode(digest).rstrip(b"=").decode("ascii")

        params = {
            "client_id": self.client_id,
            "response_type": "code",
            "redirect_uri": self.redirect_uri,
            "code_challenge_method": "S256",
            "code_challenge": challenge,
            "state": state,
            "scope": SCOPES,
        }
        auth_url = f"{self.AUTH_URL}?{urlencode(params)}"
        client_ref = self

        class CallbackHandler(BaseHTTPRequestHandler):
            def log_message(self, format: str, *args) -> None:  # noqa: A002
                return  # Never log OAuth query strings or codes

            def do_GET(self) -> None:  # noqa: N802
                parsed = urlparse(self.path)
                if parsed.path != "/callback":
                    self.send_response(404)
                    self.end_headers()
                    return
                query = parse_qs(parsed.query)
                error = query.get("error", [None])[0]
                code = query.get("code", [None])[0]
                returned_state = query.get("state", [""])[0]

                if error:
                    msg = f"Spotify sign-in cancelled ({html.escape(error)})."
                    self._respond_html(msg)
                    threading.Thread(target=self.server.shutdown, daemon=True).start()
                    on_complete(False, msg)
                    return

                if not code or not hmac.compare_digest(state, returned_state):
                    msg = "OAuth state verification failed."
                    self._respond_html(msg)
                    threading.Thread(target=self.server.shutdown, daemon=True).start()
                    on_complete(False, msg)
                    return

                ok, status_msg = client_ref._exchange_code(code, verifier)
                self._respond_html(
                    "Connected to ClickPod! You may close this browser tab."
                    if ok
                    else f"Sign-in failed: {html.escape(status_msg)}"
                )
                threading.Thread(target=self.server.shutdown, daemon=True).start()
                on_complete(ok, status_msg)

            def _respond_html(self, body_text: str) -> None:
                payload = (
                    "<!doctype html><html><body style='font-family:sans-serif;padding:24px;"
                    "background:#10141c;color:#f3f6fb'><h3>ClickPod</h3>"
                    f"<p>{body_text}</p></body></html>"
                ).encode("utf-8")
                self.send_response(200)
                self.send_header("Content-Type", "text/html; charset=utf-8")
                self.send_header("Content-Length", str(len(payload)))
                self.end_headers()
                self.wfile.write(payload)

        def run_server() -> None:
            try:
                if self._oauth_server:
                    try:
                        self._oauth_server.shutdown()
                    except Exception:
                        pass
                server = HTTPServer(("127.0.0.1", self.redirect_port), CallbackHandler)
                self._oauth_server = server
                webbrowser.open(auth_url)
                server.serve_forever()
            except Exception as exc:
                on_complete(False, f"OAuth listener error: {exc}")

        threading.Thread(target=run_server, daemon=True).start()

    def disconnect(self) -> None:
        with self._lock:
            self._tokens = None
            if TOKEN_FILE.exists():
                TOKEN_FILE.unlink(missing_ok=True)
            self.offline_snapshot = {}
            if OFFLINE_SNAPSHOT_FILE.exists():
                OFFLINE_SNAPSHOT_FILE.unlink(missing_ok=True)

    def _exchange_code(self, code: str, verifier: str) -> Tuple[bool, str]:
        try:
            resp = requests.post(
                self.TOKEN_URL,
                data={
                    "client_id": self.client_id,
                    "grant_type": "authorization_code",
                    "code": code,
                    "redirect_uri": self.redirect_uri,
                    "code_verifier": verifier,
                },
                timeout=15,
            )
            if not resp.ok:
                return False, f"Spotify token exchange failed (HTTP {resp.status_code})."
            data = resp.json()
            self._save_tokens(
                access_token=data["access_token"],
                refresh_token=data.get("refresh_token", ""),
                expires_in=int(data.get("expires_in", 3600)),
            )
            return True, "Connected to Spotify"
        except Exception as exc:
            return False, f"Token exchange error: {exc}"

    def _get_valid_access_token(self) -> Optional[str]:
        with self._lock:
            if not self._tokens:
                return None
            now = time.time()
            if self._tokens.get("access_token") and now < float(self._tokens.get("expires_at", 0)) - 60:
                return str(self._tokens["access_token"])
            refresh = self._tokens.get("refresh_token", "")
            if not refresh or not self.is_configured:
                return None

        try:
            resp = requests.post(
                self.TOKEN_URL,
                data={
                    "client_id": self.client_id,
                    "grant_type": "refresh_token",
                    "refresh_token": refresh,
                },
                timeout=15,
            )
            if not resp.ok:
                if resp.status_code in (400, 401):
                    self.disconnect()
                return None
            data = resp.json()
            self._save_tokens(
                access_token=data["access_token"],
                refresh_token=data.get("refresh_token") or refresh,
                expires_in=int(data.get("expires_in", 3600)),
            )
            return str(data["access_token"])
        except Exception:
            return None

    def _api(self, method: str, path: str, params: Optional[Dict] = None, json_body: Optional[Dict] = None) -> Optional[requests.Response]:
        token = self._get_valid_access_token()
        if not token:
            return None
        try:
            return requests.request(
                method,
                f"{self.API_BASE}/{path.lstrip('/')}",
                headers={"Authorization": f"Bearer {token}"},
                params=params,
                json=json_body,
                timeout=12,
            )
        except Exception:
            return None

    def get_liked_tracks(self) -> Tuple[List[TrackItem], bool]:
        resp = self._api("GET", "me/tracks", params={"limit": 50})
        if resp is not None and resp.ok:
            tracks = [t for item in resp.json().get("items", []) if (t := self._parse_track(item.get("track")))]
            self.offline_snapshot["liked_tracks"] = [self._track_to_dict(t) for t in tracks]
            self._save_offline_snapshot()
            return tracks, False
        cached = [self._dict_to_track(d) for d in self.offline_snapshot.get("liked_tracks", [])]
        return cached, True

    def get_playlists(self) -> Tuple[List[PlaylistItem], bool]:
        resp = self._api("GET", "me/playlists", params={"limit": 50})
        if resp is not None and resp.ok:
            playlists: List[PlaylistItem] = []
            for item in resp.json().get("items", []):
                images = item.get("images") or []
                art = images[0].get("url") if images else None
                if art and not str(art).startswith("https://"):
                    art = None
                playlists.append(
                    PlaylistItem(
                        id=str(item.get("id", "")),
                        name=str(item.get("name") or "Untitled Playlist"),
                        owner_name=str((item.get("owner") or {}).get("display_name") or "Spotify"),
                        track_count=int((item.get("tracks") or {}).get("total") or 0),
                        uri=str(item.get("uri", "")),
                        artwork_url=art,
                    )
                )
            return playlists, False
        cached = [
            PlaylistItem(
                id=p["id"],
                name=p["name"],
                owner_name=p.get("owner_name", "Spotify"),
                track_count=int(p.get("track_count", 0)),
                uri=p.get("uri", ""),
                artwork_url=p.get("artwork_url"),
            )
            for p in self.offline_snapshot.get("playlists", [])
        ]
        return cached, True

    def get_playlist_tracks(self, playlist: PlaylistItem) -> Tuple[List[TrackItem], bool]:
        resp = self._api("GET", f"playlists/{playlist.id}/tracks", params={"limit": 50})
        if resp is not None and resp.ok:
            tracks = [t for item in resp.json().get("items", []) if (t := self._parse_track(item.get("track")))]
            self._upsert_cached_playlist(playlist, tracks)
            return tracks, False
        for p in self.offline_snapshot.get("playlists", []):
            if p.get("id") == playlist.id:
                return [self._dict_to_track(d) for d in p.get("tracks", [])], True
        return [], True

    def get_saved_albums(self) -> Tuple[List[AlbumItem], bool]:
        resp = self._api("GET", "me/albums", params={"limit": 50})
        if resp is not None and resp.ok:
            albums: List[AlbumItem] = []
            for wrapper in resp.json().get("items", []):
                alb = wrapper.get("album") or {}
                images = alb.get("images") or []
                art = images[0].get("url") if images else None
                if art and not str(art).startswith("https://"):
                    art = None
                artists = ", ".join(a.get("name", "") for a in alb.get("artists", []) if a.get("name"))
                albums.append(
                    AlbumItem(
                        id=str(alb.get("id", "")),
                        name=str(alb.get("name") or "Unknown Album"),
                        artist=artists or "Unknown Artist",
                        track_count=int(alb.get("total_tracks") or 0),
                        uri=str(alb.get("uri", "")),
                        artwork_url=art,
                    )
                )
            return albums, False
        cached = [
            AlbumItem(
                id=a["id"],
                name=a["name"],
                artist=a.get("artist", "Unknown Artist"),
                track_count=int(a.get("track_count", 0)),
                uri=a.get("uri", ""),
                artwork_url=a.get("artwork_url"),
            )
            for a in self.offline_snapshot.get("albums", [])
        ]
        return cached, True

    def get_album_tracks(self, album: AlbumItem) -> Tuple[List[TrackItem], bool]:
        resp = self._api("GET", f"albums/{album.id}/tracks", params={"limit": 50})
        if resp is not None and resp.ok:
            tracks: List[TrackItem] = []
            for dto in resp.json().get("items", []):
                tid = dto.get("id")
                if not tid:
                    continue
                artists = ", ".join(a.get("name", "") for a in dto.get("artists", []) if a.get("name"))
                tracks.append(
                    TrackItem(
                        id=str(tid),
                        title=str(dto.get("name") or "Untitled Track"),
                        artist=artists or album.artist,
                        album=album.name,
                        duration_ms=int(dto.get("duration_ms") or 0),
                        source="SPOTIFY",
                        spotify_uri=str(dto.get("uri") or ""),
                        artwork_url=album.artwork_url,
                    )
                )
            self._upsert_cached_album(album, tracks)
            return tracks, False
        for a in self.offline_snapshot.get("albums", []):
            if a.get("id") == album.id:
                return [self._dict_to_track(d) for d in a.get("tracks", [])], True
        return [], True

    def get_recently_played(self) -> Tuple[List[TrackItem], bool]:
        resp = self._api("GET", "me/player/recently-played", params={"limit": 30})
        if resp is not None and resp.ok:
            seen = set()
            tracks: List[TrackItem] = []
            for item in resp.json().get("items", []):
                t = self._parse_track(item.get("track"))
                if t and t.id not in seen:
                    seen.add(t.id)
                    tracks.append(t)
            self.offline_snapshot["recent_tracks"] = [self._track_to_dict(t) for t in tracks]
            self._save_offline_snapshot()
            return tracks, False
        cached = [self._dict_to_track(d) for d in self.offline_snapshot.get("recent_tracks", [])]
        return cached, True

    def search_tracks(self, query: str) -> List[TrackItem]:
        resp = self._api("GET", "search", params={"q": query.strip(), "type": "track", "limit": 25})
        if resp is None or not resp.ok:
            return []
        items = (resp.json().get("tracks") or {}).get("items", [])
        return [t for dto in items if (t := self._parse_track(dto))]

    def get_playback_state(self) -> Optional[PlaybackState]:
        resp = self._api("GET", "me/player")
        if resp is None or resp.status_code == 204 or not resp.ok:
            return None
        data = resp.json()
        track = self._parse_track(data.get("item"))
        if not track:
            return None
        repeat_map = {"track": "ONE", "context": "ALL"}
        device = data.get("device") or {}
        return PlaybackState(
            current_track=track,
            is_playing=bool(data.get("is_playing")),
            progress_ms=int(data.get("progress_ms") or 0),
            duration_ms=track.duration_ms,
            shuffle_enabled=bool(data.get("shuffle_state")),
            repeat_mode=repeat_map.get(str(data.get("repeat_state")), "OFF"),
            volume_percent=int(device.get("volume_percent") or 75),
            active_device_name=str(device.get("name") or "Spotify"),
            source="SPOTIFY",
        )

    def play_track(self, track_uri: str, context_uri: Optional[str] = None) -> Tuple[bool, str]:
        body = (
            {"context_uri": context_uri, "offset": {"uri": track_uri}}
            if context_uri
            else {"uris": [track_uri]}
        )
        resp = self._api("PUT", "me/player/play", json_body=body)
        if resp is not None and (resp.ok or resp.status_code == 204):
            return True, ""
        # Fallback: try xdg-open spotify: URI for desktop/offline Spotify client
        if track_uri.startswith("spotify:") and shutil.which("xdg-open"):
            try:
                subprocess.Popen(["xdg-open", track_uri], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
                return True, "Opened in Spotify client"
            except Exception:
                pass
        code = resp.status_code if resp is not None else 0
        if code == 404:
            return False, "No active Spotify device (start raspotify on Pi)"
        if code == 403:
            return False, "Spotify Premium required for Web API control"
        return False, "Spotify offline or unreachable"

    def play_pause(self, currently_playing: bool) -> bool:
        path = "me/player/pause" if currently_playing else "me/player/play"
        resp = self._api("PUT", path)
        if resp is not None and (resp.ok or resp.status_code == 204):
            return True
        return self._mpris_command("play-pause")

    def skip_next(self) -> bool:
        resp = self._api("POST", "me/player/next")
        if resp is not None and (resp.ok or resp.status_code == 204):
            return True
        return self._mpris_command("next")

    def skip_previous(self) -> bool:
        resp = self._api("POST", "me/player/previous")
        if resp is not None and (resp.ok or resp.status_code == 204):
            return True
        return self._mpris_command("previous")

    def seek(self, position_ms: int) -> bool:
        resp = self._api("PUT", "me/player/seek", params={"position_ms": max(0, int(position_ms))})
        return resp is not None and (resp.ok or resp.status_code == 204)

    def set_volume(self, percent: int) -> bool:
        clamped = max(0, min(100, int(percent)))
        resp = self._api("PUT", "me/player/volume", params={"volume_percent": clamped})
        if resp is not None and (resp.ok or resp.status_code == 204):
            return True
        return self._mpris_command("volume", f"{clamped / 100.0:.2f}")

    def sync_offline_catalog(self) -> Tuple[int, List[TrackItem]]:
        liked, _ = self.get_liked_tracks()
        playlists, _ = self.get_playlists()
        albums, _ = self.get_saved_albums()
        self.get_recently_played()
        collected: List[TrackItem] = list(liked[:30])
        for pl in playlists[:12]:
            tracks, _ = self.get_playlist_tracks(pl)
            collected.extend(tracks[:10])
        for alb in albums[:12]:
            self.get_album_tracks(alb)
        self._save_offline_snapshot()
        return self.offline_track_count, collected

    def _mpris_command(self, *args: str) -> bool:
        if not shutil.which("playerctl"):
            return False
        try:
            subprocess.Popen(["playerctl", *args], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            return True
        except Exception:
            return False

    def _parse_track(self, dto: Optional[Dict]) -> Optional[TrackItem]:
        if not dto or not dto.get("id"):
            return None
        album = dto.get("album") or {}
        images = album.get("images") or []
        art = images[0].get("url") if images else None
        if art and not str(art).startswith("https://"):
            art = None
        artists = ", ".join(a.get("name", "") for a in dto.get("artists", []) if a.get("name"))
        return TrackItem(
            id=str(dto["id"]),
            title=str(dto.get("name") or "Untitled Track"),
            artist=artists or "Unknown Artist",
            album=str(album.get("name") or "Unknown Album"),
            duration_ms=int(dto.get("duration_ms") or 0),
            source="SPOTIFY",
            spotify_uri=str(dto.get("uri") or ""),
            artwork_url=art,
        )

    def _track_to_dict(self, t: TrackItem) -> Dict:
        return {
            "id": t.id,
            "title": t.title,
            "artist": t.artist,
            "album": t.album,
            "duration_ms": t.duration_ms,
            "spotify_uri": t.spotify_uri,
            "artwork_url": t.artwork_url,
        }

    def _dict_to_track(self, d: Dict) -> TrackItem:
        art = d.get("artwork_url")
        if art and not str(art).startswith("https://"):
            art = None
        return TrackItem(
            id=str(d.get("id", "")),
            title=str(d.get("title", "Untitled")),
            artist=str(d.get("artist", "Unknown Artist")),
            album=str(d.get("album", "Unknown Album")),
            duration_ms=int(d.get("duration_ms", 0)),
            source="SPOTIFY",
            spotify_uri=d.get("spotify_uri"),
            artwork_url=art,
        )

    def _upsert_cached_playlist(self, pl: PlaylistItem, tracks: List[TrackItem]) -> None:
        existing = [p for p in self.offline_snapshot.get("playlists", []) if p.get("id") != pl.id]
        existing.append(
            {
                "id": pl.id,
                "name": pl.name,
                "owner_name": pl.owner_name,
                "track_count": pl.track_count,
                "uri": pl.uri,
                "artwork_url": pl.artwork_url,
                "tracks": [self._track_to_dict(t) for t in tracks],
            }
        )
        self.offline_snapshot["playlists"] = existing
        self._save_offline_snapshot()

    def _upsert_cached_album(self, alb: AlbumItem, tracks: List[TrackItem]) -> None:
        existing = [a for a in self.offline_snapshot.get("albums", []) if a.get("id") != alb.id]
        existing.append(
            {
                "id": alb.id,
                "name": alb.name,
                "artist": alb.artist,
                "track_count": alb.track_count,
                "uri": alb.uri,
                "artwork_url": alb.artwork_url,
                "tracks": [self._track_to_dict(t) for t in tracks],
            }
        )
        self.offline_snapshot["albums"] = existing
        self._save_offline_snapshot()

    def _load_tokens(self) -> Optional[Dict]:
        if not TOKEN_FILE.exists():
            return None
        try:
            return json.loads(TOKEN_FILE.read_text(encoding="utf-8"))
        except Exception:
            return None

    def _save_tokens(self, access_token: str, refresh_token: str, expires_in: int) -> None:
        CONFIG_DIR.mkdir(parents=True, exist_ok=True)
        payload = {
            "access_token": access_token,
            "refresh_token": refresh_token,
            "expires_at": time.time() + expires_in,
        }
        with self._lock:
            self._tokens = payload
            TOKEN_FILE.write_text(json.dumps(payload), encoding="utf-8")
            os.chmod(TOKEN_FILE, 0o600)

    def _load_offline_snapshot(self) -> Dict:
        if not OFFLINE_SNAPSHOT_FILE.exists():
            return {}
        try:
            return json.loads(OFFLINE_SNAPSHOT_FILE.read_text(encoding="utf-8"))
        except Exception:
            return {}

    def _save_offline_snapshot(self) -> None:
        CONFIG_DIR.mkdir(parents=True, exist_ok=True)
        try:
            OFFLINE_SNAPSHOT_FILE.write_text(json.dumps(self.offline_snapshot), encoding="utf-8")
        except Exception:
            pass

from dataclasses import dataclass
from datetime import datetime
import math
from typing import Dict, List, Optional, Tuple

import pygame

from .models import LyricsResult, PlaybackState, TrackItem, format_duration
from .themes import (
    ERROR_ROSE,
    HardwareTheme,
    RGB,
    SPOTIFY_EMERALD,
    THEMES,
)


@dataclass
class MenuRow:
    title: str
    subtitle: str = ""
    badge: str = ""
    swatch: Optional[RGB] = None
    accent: Optional[RGB] = None
    chevron: bool = True


@dataclass
class WheelGeometry:
    center: Tuple[int, int]
    outer_radius: int
    inner_radius: int
    menu_rect: pygame.Rect
    prev_rect: pygame.Rect
    next_rect: pygame.Rect
    play_rect: pygame.Rect
    center_rect: pygame.Rect


class ClickPodRenderer:
    """High-contrast 3.2-inch (320x480 / 480x320) Pygame renderer for Linux & Raspberry Pi."""

    def __init__(self) -> None:
        pygame.font.init()
        self.font_title = pygame.font.SysFont("dejavusans", 13, bold=True)
        self.font_row = pygame.font.SysFont("dejavusans", 13, bold=False)
        self.font_row_bold = pygame.font.SysFont("dejavusans", 13, bold=True)
        self.font_sub = pygame.font.SysFont("dejavusans", 10, bold=False)
        self.font_mono = pygame.font.SysFont("dejavusansmono", 10, bold=True)
        self.font_wheel = pygame.font.SysFont("dejavusans", 11, bold=True)
        self.row_hitboxes: List[Tuple[pygame.Rect, int]] = []
        self.dock_hitboxes: Dict[str, pygame.Rect] = {}
        self.lyrics_hitboxes: List[Tuple[pygame.Rect, int]] = []
        self.lyrics_jump_rect: Optional[pygame.Rect] = None
        self.wheel_geom: Optional[WheelGeometry] = None

    def draw_frame(
        self,
        surface: pygame.Surface,
        theme: HardwareTheme,
        display_mode: str,
        screen_name: str,
        header_title: str,
        is_spotify_connected: bool,
        is_loading: bool,
        status_banner: str,
        rows: List[MenuRow],
        selected_index: int,
        playback: PlaybackState,
        lyrics: LyricsResult,
        active_lyric_index: int,
        manual_lyric_index: Optional[int],
        scrub_mode: bool,
        show_volume: bool,
        input_text: str,
        input_prompt: str,
        download_progress: Optional[Tuple[int, str]],
        artwork_surface: Optional[pygame.Surface],
        wheel_active_angle: Optional[float],
    ) -> None:
        w, h = surface.get_size()
        self.row_hitboxes.clear()
        self.dock_hitboxes.clear()
        self.lyrics_hitboxes.clear()
        self.lyrics_jump_rect = None
        self.wheel_geom = None

        self._draw_vertical_gradient(surface, pygame.Rect(0, 0, w, h), theme.body_top, theme.body_bottom)
        pad = 8 if min(w, h) <= 360 else 14

        if display_mode == "FULL_LCD":
            dock_h = 48
            lcd_rect = pygame.Rect(pad, pad, w - pad * 2, h - pad * 3 - dock_h)
            dock_rect = pygame.Rect(pad, lcd_rect.bottom + pad, w - pad * 2, dock_h)
            self._draw_lcd(
                surface,
                lcd_rect,
                theme,
                screen_name,
                header_title,
                is_spotify_connected,
                is_loading,
                status_banner,
                rows,
                selected_index,
                playback,
                lyrics,
                active_lyric_index,
                manual_lyric_index,
                scrub_mode,
                show_volume,
                input_text,
                input_prompt,
                download_progress,
                artwork_surface,
            )
            self._draw_full_lcd_dock(surface, dock_rect, theme, playback.is_playing)
        elif w >= h + 80:
            # Landscape 480x320 Raspberry Pi layout: LCD left, Click Wheel right
            lcd_w = int((w - pad * 3) * 0.56)
            lcd_rect = pygame.Rect(pad, pad, lcd_w, h - pad * 2)
            wheel_area = pygame.Rect(lcd_rect.right + pad, pad, w - lcd_rect.right - pad * 2, h - pad * 2)
            self._draw_lcd(
                surface,
                lcd_rect,
                theme,
                screen_name,
                header_title,
                is_spotify_connected,
                is_loading,
                status_banner,
                rows,
                selected_index,
                playback,
                lyrics,
                active_lyric_index,
                manual_lyric_index,
                scrub_mode,
                show_volume,
                input_text,
                input_prompt,
                download_progress,
                artwork_surface,
            )
            self._draw_click_wheel(surface, wheel_area, theme, playback.is_playing, wheel_active_angle)
        else:
            # Classic 3.2-inch 320x480 Portrait iPod layout
            lcd_h = int((h - pad * 3) * 0.49)
            lcd_rect = pygame.Rect(pad, pad, w - pad * 2, lcd_h)
            wheel_area = pygame.Rect(pad, lcd_rect.bottom + pad, w - pad * 2, h - lcd_rect.bottom - pad * 2)
            self._draw_lcd(
                surface,
                lcd_rect,
                theme,
                screen_name,
                header_title,
                is_spotify_connected,
                is_loading,
                status_banner,
                rows,
                selected_index,
                playback,
                lyrics,
                active_lyric_index,
                manual_lyric_index,
                scrub_mode,
                show_volume,
                input_text,
                input_prompt,
                download_progress,
                artwork_surface,
            )
            self._draw_click_wheel(surface, wheel_area, theme, playback.is_playing, wheel_active_angle)

    def _draw_lcd(
        self,
        surface: pygame.Surface,
        outer_rect: pygame.Rect,
        theme: HardwareTheme,
        screen_name: str,
        header_title: str,
        is_spotify_connected: bool,
        is_loading: bool,
        status_banner: str,
        rows: List[MenuRow],
        selected_index: int,
        playback: PlaybackState,
        lyrics: LyricsResult,
        active_lyric_index: int,
        manual_lyric_index: Optional[int],
        scrub_mode: bool,
        show_volume: bool,
        input_text: str,
        input_prompt: str,
        download_progress: Optional[Tuple[int, str]],
        artwork_surface: Optional[pygame.Surface],
    ) -> None:
        lcd = theme.lcd
        pygame.draw.rect(surface, lcd.bezel, outer_rect, border_radius=12)
        pygame.draw.rect(surface, lcd.divider, outer_rect, width=1, border_radius=12)

        inner = outer_rect.inflate(-10, -10)
        pygame.draw.rect(surface, lcd.surface, inner, border_radius=8)
        pygame.draw.rect(surface, lcd.divider, inner, width=1, border_radius=8)

        # Status Bar
        bar_h = 24
        bar_rect = pygame.Rect(inner.x, inner.y, inner.width, bar_h)
        self._draw_vertical_gradient(surface, bar_rect, lcd.header_top, lcd.header_bottom)
        pygame.draw.line(surface, lcd.divider, (inner.x, bar_rect.bottom), (inner.right, bar_rect.bottom))

        # Play/Pause glyph
        glyph_color = SPOTIFY_EMERALD if playback.is_playing else lcd.text_muted
        if playback.is_playing:
            pts = [(bar_rect.x + 8, bar_rect.y + 7), (bar_rect.x + 8, bar_rect.y + 17), (bar_rect.x + 16, bar_rect.y + 12)]
            pygame.draw.polygon(surface, glyph_color, pts)
        else:
            pygame.draw.rect(surface, glyph_color, pygame.Rect(bar_rect.x + 8, bar_rect.y + 7, 3, 10))
            pygame.draw.rect(surface, glyph_color, pygame.Rect(bar_rect.x + 13, bar_rect.y + 7, 3, 10))

        title_surf = self.font_title.render(self._truncate(header_title, 18), True, lcd.text_primary)
        surface.blit(title_surf, (bar_rect.x + 22, bar_rect.y + 4))

        # Right side: Clock + Spotify live dot + Pi/Battery indicator
        clock_str = datetime.now().strftime("%H:%M")
        clock_surf = self.font_mono.render(clock_str, True, lcd.text_secondary)
        clock_x = bar_rect.right - 34 - clock_surf.get_width()
        surface.blit(clock_surf, (clock_x, bar_rect.y + 6))

        dot_color = SPOTIFY_EMERALD if is_spotify_connected else lcd.text_muted
        pygame.draw.circle(surface, dot_color, (bar_rect.right - 26, bar_rect.y + 12), 3)

        batt = pygame.Rect(bar_rect.right - 19, bar_rect.y + 8, 13, 8)
        pygame.draw.rect(surface, lcd.text_secondary, batt, width=1, border_radius=2)
        pygame.draw.rect(surface, SPOTIFY_EMERALD, batt.inflate(-4, -4))

        content_y = bar_rect.bottom + 1
        if status_banner:
            banner_h = 18
            banner_rect = pygame.Rect(inner.x + 1, content_y, inner.width - 2, banner_h)
            pygame.draw.rect(surface, lcd.surface_elevated, banner_rect)
            b_surf = self.font_sub.render(self._truncate(status_banner, 42), True, lcd.lyric_glow)
            surface.blit(b_surf, (banner_rect.x + 6, banner_rect.y + 3))
            content_y = banner_rect.bottom

        if download_progress:
            pct, fname = download_progress
            dl_rect = pygame.Rect(inner.x + 1, content_y, inner.width - 2, 22)
            pygame.draw.rect(surface, lcd.surface_elevated, dl_rect)
            dl_surf = self.font_sub.render(self._truncate(f"DL {pct}% {fname}", 40), True, lcd.lyric_glow)
            surface.blit(dl_surf, (dl_rect.x + 6, dl_rect.y + 2))
            bar_bg = pygame.Rect(dl_rect.x + 6, dl_rect.bottom - 5, dl_rect.width - 12, 3)
            pygame.draw.rect(surface, lcd.divider, bar_bg)
            pygame.draw.rect(surface, lcd.lyric_glow, pygame.Rect(bar_bg.x, bar_bg.y, int(bar_bg.width * pct / 100), 3))
            content_y = dl_rect.bottom

        body_rect = pygame.Rect(inner.x + 1, content_y, inner.width - 2, max(20, inner.bottom - content_y - 1))
        prev_clip = surface.get_clip()
        surface.set_clip(body_rect)

        if screen_name == "NOW_PLAYING":
            self._draw_now_playing(surface, body_rect, theme, playback, scrub_mode, show_volume, artwork_surface)
        elif screen_name == "LYRICS":
            self._draw_lyrics(surface, body_rect, theme, playback, lyrics, active_lyric_index, manual_lyric_index)
        elif screen_name in ("SEARCH", "DOWNLOAD_URL"):
            self._draw_input_screen(surface, body_rect, theme, input_text, input_prompt, rows, selected_index)
        else:
            self._draw_menu_list(surface, body_rect, theme, rows, selected_index, is_loading)

        surface.set_clip(prev_clip)

    def _draw_menu_list(
        self,
        surface: pygame.Surface,
        rect: pygame.Rect,
        theme: HardwareTheme,
        rows: List[MenuRow],
        selected_index: int,
        is_loading: bool,
    ) -> None:
        lcd = theme.lcd
        if not rows:
            msg = "Loading…" if is_loading else "No items yet."
            surf = self.font_sub.render(msg, True, lcd.text_secondary)
            surface.blit(surf, (rect.centerx - surf.get_width() // 2, rect.centery - surf.get_height() // 2))
            return

        row_h = 29
        visible_count = max(1, rect.height // row_h)
        start_idx = max(0, min(selected_index - visible_count // 2, max(0, len(rows) - visible_count)))
        end_idx = min(len(rows), start_idx + visible_count + 1)

        y = rect.y
        for idx in range(start_idx, end_idx):
            row = rows[idx]
            row_rect = pygame.Rect(rect.x, y, rect.width, row_h)
            is_sel = idx == selected_index
            if is_sel:
                self._draw_vertical_gradient(surface, row_rect, lcd.highlight_top, lcd.highlight_bottom)

            left_x = row_rect.x + 8
            if row.swatch is not None:
                pygame.draw.circle(surface, row.swatch, (left_x + 6, row_rect.centery), 6)
                pygame.draw.circle(surface, lcd.divider, (left_x + 6, row_rect.centery), 6, width=1)
                left_x += 18

            title_color = lcd.on_highlight if is_sel else lcd.text_primary
            sub_color = lcd.on_highlight if is_sel else lcd.text_secondary
            title_font = self.font_row_bold if is_sel else self.font_row

            max_chars = max(14, (row_rect.width - 80) // 7)
            title_surf = title_font.render(self._truncate(row.title, max_chars), True, title_color)
            if row.subtitle:
                surface.blit(title_surf, (left_x, row_rect.y + 2))
                sub_surf = self.font_sub.render(self._truncate(row.subtitle, max_chars + 6), True, sub_color)
                surface.blit(sub_surf, (left_x, row_rect.y + 16))
            else:
                surface.blit(title_surf, (left_x, row_rect.centery - title_surf.get_height() // 2))

            right_x = row_rect.right - 8
            if row.chevron:
                ch = self.font_row_bold.render(">", True, lcd.on_highlight if is_sel else lcd.text_muted)
                right_x -= ch.get_width()
                surface.blit(ch, (right_x, row_rect.centery - ch.get_height() // 2))
                right_x -= 6

            if row.badge:
                badge_color = lcd.on_highlight if is_sel else (row.accent or lcd.text_secondary)
                b_surf = self.font_mono.render(row.badge, True, badge_color)
                right_x -= b_surf.get_width()
                surface.blit(b_surf, (right_x, row_rect.centery - b_surf.get_height() // 2))

            pygame.draw.line(surface, lcd.divider, (row_rect.x, row_rect.bottom - 1), (row_rect.right, row_rect.bottom - 1))
            self.row_hitboxes.append((row_rect, idx))
            y += row_h

    def _draw_input_screen(
        self,
        surface: pygame.Surface,
        rect: pygame.Rect,
        theme: HardwareTheme,
        input_text: str,
        input_prompt: str,
        rows: List[MenuRow],
        selected_index: int,
    ) -> None:
        lcd = theme.lcd
        box = pygame.Rect(rect.x + 6, rect.y + 6, rect.width - 12, 26)
        pygame.draw.rect(surface, lcd.surface_elevated, box, border_radius=6)
        pygame.draw.rect(surface, lcd.highlight_top, box, width=1, border_radius=6)
        display_txt = input_text if input_text else input_prompt
        color = lcd.text_primary if input_text else lcd.text_muted
        t_surf = self.font_sub.render(self._truncate(display_txt, 38), True, color)
        surface.blit(t_surf, (box.x + 6, box.centery - t_surf.get_height() // 2))

        hint = self.font_sub.render("Type with keyboard & press Enter", True, lcd.text_muted)
        surface.blit(hint, (rect.x + 8, box.bottom + 4))

        list_rect = pygame.Rect(rect.x, box.bottom + 20, rect.width, max(10, rect.bottom - (box.bottom + 20)))
        self._draw_menu_list(surface, list_rect, theme, rows, selected_index, is_loading=False)

    def _draw_now_playing(
        self,
        surface: pygame.Surface,
        rect: pygame.Rect,
        theme: HardwareTheme,
        playback: PlaybackState,
        scrub_mode: bool,
        show_volume: bool,
        artwork_surface: Optional[pygame.Surface],
    ) -> None:
        lcd = theme.lcd
        track = playback.current_track
        if not track:
            msg = self.font_row.render("Nothing Playing", True, lcd.text_primary)
            sub = self.font_sub.render("Pick a song from Spotify, Downloads, or Library.", True, lcd.text_secondary)
            surface.blit(msg, (rect.centerx - msg.get_width() // 2, rect.centery - 14))
            surface.blit(sub, (rect.centerx - sub.get_width() // 2, rect.centery + 6))
            return

        art_size = min(74, rect.height // 2)
        art_rect = pygame.Rect(rect.x + 10, rect.y + 10, art_size, art_size)
        if artwork_surface is not None:
            scaled = pygame.transform.smoothscale(artwork_surface, (art_size, art_size))
            surface.blit(scaled, art_rect)
        else:
            pygame.draw.rect(surface, lcd.surface_elevated, art_rect, border_radius=6)
            pygame.draw.circle(surface, lcd.divider, art_rect.center, art_size // 3, width=2)
            pygame.draw.circle(surface, lcd.highlight_top, art_rect.center, art_size // 8)
        pygame.draw.rect(surface, lcd.divider, art_rect, width=1, border_radius=6)

        meta_x = art_rect.right + 10
        meta_chars = max(12, (rect.right - meta_x - 8) // 7)
        src_label = playback.active_device_name or ("Spotify" if track.source == "SPOTIFY" else "Local Audio")
        src_color = SPOTIFY_EMERALD if track.source == "SPOTIFY" else lcd.highlight_top
        surface.blit(self.font_mono.render(self._truncate(src_label, meta_chars + 4), True, src_color), (meta_x, art_rect.y + 2))
        surface.blit(self.font_row_bold.render(self._truncate(track.title, meta_chars), True, lcd.text_primary), (meta_x, art_rect.y + 18))
        surface.blit(self.font_sub.render(self._truncate(track.artist, meta_chars + 5), True, lcd.text_secondary), (meta_x, art_rect.y + 37))
        surface.blit(self.font_sub.render(self._truncate(track.album, meta_chars + 5), True, lcd.text_muted), (meta_x, art_rect.y + 52))

        # Lyrics jump pill
        pill = pygame.Rect(rect.right - 72, art_rect.bottom + 8, 62, 20)
        pygame.draw.rect(surface, lcd.surface_elevated, pill, border_radius=10)
        pygame.draw.rect(surface, lcd.lyric_glow, pill, width=1, border_radius=10)
        p_txt = self.font_mono.render("LYRICS", True, lcd.lyric_glow)
        surface.blit(p_txt, (pill.centerx - p_txt.get_width() // 2, pill.centery - p_txt.get_height() // 2))
        self.lyrics_jump_rect = pill

        # Mode badge left
        mode_str = "SHF " if playback.shuffle_enabled else ""
        if playback.repeat_mode != "OFF":
            mode_str += f"RPT:{playback.repeat_mode}"
        if mode_str:
            surface.blit(self.font_mono.render(mode_str, True, lcd.highlight_top), (rect.x + 10, art_rect.bottom + 11))

        # Bottom Progress or Volume Bar
        bar_rect = pygame.Rect(rect.x + 10, rect.bottom - 28, rect.width - 20, 8)
        pygame.draw.rect(surface, lcd.surface_elevated, bar_rect, border_radius=4)
        pygame.draw.rect(surface, lcd.divider, bar_rect, width=1, border_radius=4)

        if show_volume:
            frac = max(0.0, min(1.0, playback.volume_percent / 100.0))
            fill_w = int(bar_rect.width * frac)
            if fill_w > 0:
                pygame.draw.rect(surface, lcd.highlight_top, pygame.Rect(bar_rect.x, bar_rect.y, fill_w, bar_rect.height), border_radius=4)
            v_lbl = self.font_mono.render(f"VOLUME  {playback.volume_percent}%", True, lcd.text_primary)
            surface.blit(v_lbl, (rect.x + 10, bar_rect.bottom + 4))
        else:
            dur = max(1, playback.duration_ms)
            frac = max(0.0, min(1.0, playback.progress_ms / dur))
            fill_w = int(bar_rect.width * frac)
            if fill_w > 0:
                pygame.draw.rect(
                    surface,
                    lcd.lyric_glow if scrub_mode else lcd.highlight_top,
                    pygame.Rect(bar_rect.x, bar_rect.y, fill_w, bar_rect.height),
                    border_radius=4,
                )
            left_t = self.font_mono.render(format_duration(playback.progress_ms), True, lcd.text_secondary)
            right_t = self.font_mono.render(f"-{format_duration(max(0, dur - playback.progress_ms))}", True, lcd.text_secondary)
            surface.blit(left_t, (rect.x + 10, bar_rect.bottom + 4))
            surface.blit(right_t, (rect.right - 10 - right_t.get_width(), bar_rect.bottom + 4))

    def _draw_lyrics(
        self,
        surface: pygame.Surface,
        rect: pygame.Rect,
        theme: HardwareTheme,
        playback: PlaybackState,
        lyrics: LyricsResult,
        active_index: int,
        manual_index: Optional[int],
    ) -> None:
        lcd = theme.lcd
        if not playback.current_track:
            msg = self.font_sub.render("Play a track to follow synced lyrics.", True, lcd.text_secondary)
            surface.blit(msg, (rect.centerx - msg.get_width() // 2, rect.centery))
            return

        header = pygame.Rect(rect.x, rect.y, rect.width, 20)
        pygame.draw.rect(surface, lcd.surface_elevated, header)
        title_s = self.font_sub.render(
            self._truncate(f"{playback.current_track.title} — {playback.current_track.artist}", 38),
            True,
            lcd.text_primary,
        )
        surface.blit(title_s, (header.x + 6, header.y + 3))

        body = pygame.Rect(rect.x, header.bottom + 2, rect.width, rect.height - 22)
        if lyrics.status in ("IDLE", "LOADING"):
            s = self.font_sub.render("Syncing lyrics from LRCLIB…", True, lcd.lyric_glow)
            surface.blit(s, (body.centerx - s.get_width() // 2, body.centery))
            return
        if lyrics.status == "NOT_FOUND":
            s = self.font_sub.render(self._truncate(lyrics.message or "No lyrics found.", 44), True, lcd.text_secondary)
            surface.blit(s, (body.centerx - s.get_width() // 2, body.centery))
            return

        lines_list = (
            [(ln.time_ms, ln.text) for ln in lyrics.synced_lines]
            if lyrics.status == "SYNCED"
            else [(None, txt) for txt in lyrics.plain_lines]
        )
        focus = manual_index if manual_index is not None else active_index
        line_h = 22
        visible = max(1, body.height // line_h)
        start = max(0, min(focus - visible // 2, max(0, len(lines_list) - visible)))
        end = min(len(lines_list), start + visible + 1)

        y = body.y + 2
        for idx in range(start, end):
            ts, text = lines_list[idx]
            ln_rect = pygame.Rect(body.x + 4, y, body.width - 8, line_h)
            is_act = lyrics.status == "SYNCED" and idx == active_index
            is_man = manual_index == idx
            if is_man:
                pygame.draw.rect(surface, lcd.highlight_bottom, ln_rect, border_radius=4)
            elif is_act:
                pygame.draw.rect(surface, lcd.surface_elevated, ln_rect, border_radius=4)

            color = lcd.lyric_glow if is_act else (lcd.on_highlight if is_man else (lcd.text_muted if idx < active_index else lcd.text_secondary))
            font = self.font_row_bold if is_act else self.font_sub
            prefix = f"{format_duration(ts)} " if ts is not None else ""
            rendered = font.render(self._truncate(prefix + text, 38), True, color)
            surface.blit(rendered, (ln_rect.x + 5, ln_rect.centery - rendered.get_height() // 2))
            if ts is not None:
                self.lyrics_hitboxes.append((ln_rect, ts))
            y += line_h

    def _draw_click_wheel(
        self,
        surface: pygame.Surface,
        area: pygame.Rect,
        theme: HardwareTheme,
        is_playing: bool,
        active_angle: Optional[float],
    ) -> None:
        diameter = int(min(area.width * 0.84, area.height * 0.90))
        diameter = max(132, min(256, diameter))
        radius = diameter // 2
        inner_r = int(radius * 0.37)
        cx, cy = area.centerx, area.centery

        # Outer shadow & ring
        pygame.draw.circle(surface, theme.body_border, (cx, cy + 3), radius + 1)
        pygame.draw.circle(surface, theme.wheel_surface, (cx, cy), radius)
        pygame.draw.circle(surface, theme.wheel_rim, (cx, cy), radius, width=2)

        if active_angle is not None:
            arc_rect = pygame.Rect(cx - radius + 4, cy - radius + 4, diameter - 8, diameter - 8)
            start_rad = -math.radians(active_angle + 18)
            end_rad = -math.radians(active_angle - 18)
            pygame.draw.arc(surface, theme.accent, arc_rect, start_rad, end_rad, 3)

        # Center recessed button
        pygame.draw.circle(surface, theme.center_bottom, (cx, cy), inner_r)
        pygame.draw.circle(surface, theme.wheel_rim, (cx, cy), inner_r, width=2)

        # Compass labels & hit zones
        offset = int((radius + inner_r) * 0.5)
        zone = max(38, int(radius * 0.45))

        menu_lbl = self.font_wheel.render("MENU", True, theme.wheel_glyph)
        surface.blit(menu_lbl, (cx - menu_lbl.get_width() // 2, cy - offset - menu_lbl.get_height() // 2))

        prev_lbl = self.font_wheel.render("|<<", True, theme.wheel_glyph)
        surface.blit(prev_lbl, (cx - offset - prev_lbl.get_width() // 2, cy - prev_lbl.get_height() // 2))

        next_lbl = self.font_wheel.render(">>|", True, theme.wheel_glyph)
        surface.blit(next_lbl, (cx + offset - next_lbl.get_width() // 2, cy - next_lbl.get_height() // 2))

        play_txt = "||" if is_playing else ">||"
        play_lbl = self.font_wheel.render(play_txt, True, theme.wheel_glyph)
        surface.blit(play_lbl, (cx - play_lbl.get_width() // 2, cy + offset - play_lbl.get_height() // 2))

        self.wheel_geom = WheelGeometry(
            center=(cx, cy),
            outer_radius=radius,
            inner_radius=inner_r,
            menu_rect=pygame.Rect(cx - zone // 2, cy - offset - zone // 2, zone, zone),
            prev_rect=pygame.Rect(cx - offset - zone // 2, cy - zone // 2, zone, zone),
            next_rect=pygame.Rect(cx + offset - zone // 2, cy - zone // 2, zone, zone),
            play_rect=pygame.Rect(cx - zone // 2, cy + offset - zone // 2, zone, zone),
            center_rect=pygame.Rect(cx - inner_r, cy - inner_r, inner_r * 2, inner_r * 2),
        )

    def _draw_full_lcd_dock(
        self,
        surface: pygame.Surface,
        dock_rect: pygame.Rect,
        theme: HardwareTheme,
        is_playing: bool,
    ) -> None:
        pygame.draw.rect(surface, theme.wheel_surface, dock_rect, border_radius=12)
        pygame.draw.rect(surface, theme.wheel_rim, dock_rect, width=1, border_radius=12)
        buttons = [
            ("MENU", "MENU"),
            ("PREV", "|<<"),
            ("PLAY", "||" if is_playing else ">||"),
            ("NEXT", ">>|"),
            ("LYRICS", "LRC"),
        ]
        slot_w = dock_rect.width // len(buttons)
        for i, (key, label) in enumerate(buttons):
            r = pygame.Rect(dock_rect.x + i * slot_w, dock_rect.y, slot_w, dock_rect.height)
            color = theme.accent if key == "PLAY" else theme.wheel_glyph
            txt = self.font_wheel.render(label, True, color)
            surface.blit(txt, (r.centerx - txt.get_width() // 2, r.centery - txt.get_height() // 2))
            self.dock_hitboxes[key] = r

    @staticmethod
    def _draw_vertical_gradient(surface: pygame.Surface, rect: pygame.Rect, top: RGB, bottom: RGB) -> None:
        if rect.height <= 0:
            return
        for y in range(rect.height):
            t = y / max(1, rect.height - 1)
            color = (
                int(top[0] + (bottom[0] - top[0]) * t),
                int(top[1] + (bottom[1] - top[1]) * t),
                int(top[2] + (bottom[2] - top[2]) * t),
            )
            pygame.draw.line(surface, color, (rect.x, rect.y + y), (rect.right - 1, rect.y + y))

    @staticmethod
    def _truncate(text: str, max_chars: int) -> str:
        if len(text) <= max_chars:
            return text
        return text[: max(1, max_chars - 1)] + "…"

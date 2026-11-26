import json
import math
import os
import random
import subprocess
import wave
import imageio_ffmpeg
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

import tempfile
VIDEOS_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
REPO_DIR = os.path.dirname(VIDEOS_DIR)
ASSETS_DIR = os.path.join(VIDEOS_DIR, "assets", "screens")
OUT_VIDEO = os.path.join(VIDEOS_DIR, "promo", "xianji-promo-1.4.0.mp4")

W, H = 1920, 1080
FPS = 30
SR = 44100
FFMPEG = imageio_ffmpeg.get_ffmpeg_exe()

# Fonts
FONT_DIR = r"C:\Windows\Fonts"
def load_font(name, size, index=0):
    p = os.path.join(FONT_DIR, name)
    return ImageFont.truetype(p, size, index=index)

F_BOLD_128 = load_font("msyhbd.ttc", 128)
F_BOLD_112 = load_font("msyhbd.ttc", 112)
F_BOLD_64  = load_font("msyhbd.ttc", 64)
F_BOLD_48  = load_font("msyhbd.ttc", 48)
F_BOLD_40  = load_font("msyhbd.ttc", 40)
F_BOLD_34  = load_font("msyhbd.ttc", 34)
F_BOLD_30  = load_font("msyhbd.ttc", 30)
F_BOLD_26  = load_font("msyhbd.ttc", 26)
F_BOLD_24  = load_font("msyhbd.ttc", 24)
F_BOLD_22  = load_font("msyhbd.ttc", 22)
F_REG_28   = load_font("msyh.ttc", 28)
F_REG_24   = load_font("msyh.ttc", 24)
F_REG_21   = load_font("msyh.ttc", 21)
F_REG_18   = load_font("msyh.ttc", 18)
F_SUB      = load_font("msyhbd.ttc", 36)
F_MONO_22  = load_font("consolab.ttf", 22)
F_MONO_19  = load_font("consolab.ttf", 19)
F_MONO_16  = load_font("consola.ttf", 16)

# Palette (Cyber HUD + Xianji Meta Blue)
C_CYAN   = (0, 229, 255)
C_BLUE   = (8, 102, 255)
C_PINK   = (255, 42, 109)
C_RED    = (255, 64, 96)
C_GREEN  = (49, 196, 110)
C_AMBER  = (245, 166, 35)
C_WHITE  = (248, 251, 255)
C_MUTED  = (148, 168, 200)
C_DIM    = (86, 110, 148)


def ease_out_cubic(x):
    x = max(0.0, min(1.0, x))
    return 1.0 - (1.0 - x) ** 3


def ease_out_back(x):
    x = max(0.0, min(1.0, x))
    c1 = 1.45
    c3 = c1 + 1.0
    return 1.0 + c3 * ((x - 1.0) ** 3) + c1 * ((x - 1.0) ** 2)


def smoothstep(a, b, t):
    if b <= a:
        return 1.0 if t >= b else 0.0
    x = max(0.0, min(1.0, (t - a) / (b - a)))
    return x * x * (3.0 - 2.0 * x)


# ==============================================================================
# 1. PROCEDURAL AUDIO MIXER (Voiceover + Cyber SFX + Subtle Ambient Synth)
# ==============================================================================
def build_audio_track(timeline):
    total_dur = timeline["total_duration"]
    n_samples = int(math.ceil(total_dur * SR)) + SR // 4
    left = np.zeros(n_samples, dtype=np.float32)
    right = np.zeros(n_samples, dtype=np.float32)
    voice_env = np.zeros(n_samples, dtype=np.float32)

    def add_mono(buf, t_sec, gain_l=1.0, gain_r=1.0):
        i0 = max(0, int(t_sec * SR))
        i1 = min(n_samples, i0 + len(buf))
        if i1 > i0:
            seg = buf[: i1 - i0]
            left[i0:i1] += seg * gain_l
            right[i0:i1] += seg * gain_r

    # Place voiceover clips (decode MP3 directly via FFmpeg & trim silence)
    for item in timeline["lines"]:
        mp3_p = os.path.join(VIDEOS_DIR, item["audio_file"])
        raw = subprocess.check_output(
            [FFMPEG, "-v", "error", "-i", mp3_p, "-f", "s16le", "-ac", "1", "-ar", str(SR), "-"]
        )
        samples = np.frombuffer(raw, dtype=np.int16).astype(np.float32) / 32768.0
        win_t = int(SR * 0.01)
        env_t = np.convolve(np.abs(samples), np.ones(win_t) / win_t, mode="same")
        idx_t = np.where(env_t > 0.006)[0]
        v = samples[max(0, idx_t[0] - int(SR * 0.03)) : min(len(samples), idx_t[-1] + int(SR * 0.06))] if len(idx_t) else samples
        pk = float(np.max(np.abs(v)))
        if pk > 1e-4:
            v = v * (0.88 / pk)
        i0 = int(item["voice_start"] * SR)
        i1 = min(n_samples, i0 + len(v))
        left[i0:i1] += v[: i1 - i0] * 0.92
        right[i0:i1] += v[: i1 - i0] * 0.92
        voice_env[i0:i1] = 1.0

    # Smooth ducking envelope for ambient & sfx
    win = int(SR * 0.18)
    duck = 1.0 - 0.58 * np.convolve(voice_env, np.ones(win) / win, mode="same")

    # Synthesize subtle futuristic ambient bed (warm A-minor9 / Fmaj7 cyber pad + soft pulse)
    t_arr = np.arange(n_samples, dtype=np.float32) / SR
    pad = (
        0.32 * np.sin(2 * np.pi * 110.0 * t_arr)
        + 0.22 * np.sin(2 * np.pi * 164.81 * t_arr + 0.4)
        + 0.18 * np.sin(2 * np.pi * 220.0 * t_arr + 1.1)
        + 0.12 * np.sin(2 * np.pi * 261.63 * t_arr + 0.7)
        + 0.10 * np.sin(2 * np.pi * 329.63 * t_arr + 2.0)
    )
    # Slow breathing LFO + gentle 120BPM eighth-note shimmer
    lfo = 0.65 + 0.35 * np.sin(2 * np.pi * 0.25 * t_arr)
    pulse = 0.75 + 0.25 * (np.sin(2 * np.pi * 2.0 * t_arr) ** 2)
    fade_in = np.clip(t_arr / 0.8, 0.0, 1.0)
    fade_out = np.clip((total_dur - t_arr) / 1.1, 0.0, 1.0)
    bed = pad * lfo * pulse * fade_in * fade_out * duck * 0.065
    left += bed * 0.95
    right += bed * 1.05

    # SFX helpers
    rng = np.random.default_rng(20261126)

    def sfx_whoosh(dur=0.34, amp=0.14):
        n = int(dur * SR)
        tt = np.linspace(0, 1, n, dtype=np.float32)
        noise = rng.normal(0, 1, n).astype(np.float32)
        # Moving simple lowpass via windowed smoothing + frequency sweep sub-thump
        k = 14
        smooth_n = np.convolve(noise, np.ones(k) / k, mode="same")
        sweep = np.sin(2 * np.pi * (190 * tt - 110 * tt * tt) * dur)
        env = np.maximum(0.0, np.sin(np.pi * tt)) ** 1.4
        return (0.55 * smooth_n + 0.45 * sweep) * env * amp

    def sfx_glitch(dur=0.22, amp=0.11):
        n = int(dur * SR)
        tt = np.linspace(0, dur, n, dtype=np.float32)
        carrier = np.sign(np.sin(2 * np.pi * 420 * tt + 8 * np.sin(2 * np.pi * 35 * tt)))
        gate = (np.sin(2 * np.pi * 28 * tt) > -0.1).astype(np.float32)
        env = np.exp(-8.0 * tt)
        return carrier * gate * env * amp

    def sfx_pop(freq=880.0, dur=0.09, amp=0.09):
        n = int(dur * SR)
        tt = np.linspace(0, dur, n, dtype=np.float32)
        tone = np.sin(2 * np.pi * freq * tt) + 0.4 * np.sin(2 * np.pi * freq * 1.5 * tt)
        env = np.exp(-28.0 * tt)
        return tone * env * amp

    def sfx_chime(dur=0.55, amp=0.12):
        n = int(dur * SR)
        tt = np.linspace(0, dur, n, dtype=np.float32)
        c = (
            0.55 * np.sin(2 * np.pi * 1046.5 * tt) * np.exp(-5.0 * tt)
            + 0.45 * np.sin(2 * np.pi * 1318.5 * tt) * np.exp(-4.2 * np.maximum(0, tt - 0.07)) * (tt >= 0.07)
        )
        return c * amp

    # Trigger SFX on sector transitions and sub-beats
    prev_sec = None
    for item in timeline["lines"]:
        t0 = item["seg_start"]
        sec = item["sector"]
        if sec != prev_sec:
            if sec == 1:
                add_mono(sfx_glitch(0.28, 0.12), t0 + 0.08, 0.9, 1.0)
                add_mono(sfx_pop(320.0, 0.22, 0.14), item["voice_end"] - 0.55, 1.0, 0.9)
            elif sec in (2, 9):
                add_mono(sfx_whoosh(0.38, 0.15), max(0.0, t0 - 0.06), 1.0, 1.0)
                add_mono(sfx_chime(0.65, 0.12), t0 + 0.15, 0.95, 1.05)
            else:
                add_mono(sfx_whoosh(0.30, 0.13), max(0.0, t0 - 0.05), 1.0, 0.92)
                add_mono(sfx_glitch(0.16, 0.07), t0 + 0.06, 0.85, 1.0)
            prev_sec = sec
        else:
            # Sub-phase card pop
            add_mono(sfx_pop(740.0, 0.10, 0.08), t0 + 0.05, 0.9, 1.0)
            add_mono(sfx_pop(987.7, 0.10, 0.07), t0 + 0.32, 1.0, 0.9)

        if sec in (4, 5):
            add_mono(sfx_chime(0.48, 0.10), t0 + 0.55, 1.0, 1.0)

    # Soft limiter
    stereo = np.nan_to_num(np.stack([left, right], axis=1), nan=0.0, posinf=0.0, neginf=0.0)
    peak = float(np.max(np.abs(stereo)))
    if peak > 0.96:
        stereo = stereo * (0.95 / peak)

    wav_out = os.path.join(tempfile.gettempdir(), "xianji_promo_final_audio.wav")
    pcm = (np.clip(stereo, -1.0, 1.0) * 32767).astype(np.int16)
    with wave.open(wav_out, "wb") as wf:
        wf.setnchannels(2)
        wf.setsampwidth(2)
        wf.setframerate(SR)
        wf.writeframes(pcm.tobytes())
    print("Audio track built:", wav_out)
    return wav_out


# ==============================================================================
# 2. PRE-BAKED VISUAL SPRITES (Background, Grid, Phones, Glowing Cards, Icons)
# ==============================================================================
def make_glow_box(w, h, radius=24, fill=(8, 18, 38, 225), border=(0, 229, 255, 210), border_w=2, glow_color=(0, 229, 255), glow_r=18, pad=28):
    cw, ch = w + pad * 2, h + pad * 2
    glow = Image.new("RGBA", (cw, ch), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.rounded_rectangle([pad, pad, pad + w, pad + h], radius=radius, outline=(*glow_color, 155), width=border_w + 4)
    glow = glow.filter(ImageFilter.GaussianBlur(glow_r))

    fg = Image.new("RGBA", (cw, ch), (0, 0, 0, 0))
    fd = ImageDraw.Draw(fg)
    fd.rounded_rectangle([pad, pad, pad + w, pad + h], radius=radius, fill=fill, outline=border, width=border_w)
    return Image.alpha_composite(glow, fg), pad


def make_app_icon(size=148):
    pad = 36
    cw = size + pad * 2
    glow = Image.new("RGBA", (cw, cw), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    r = int(size * 0.24)
    gd.rounded_rectangle([pad, pad, pad + size, pad + size], radius=r, fill=(8, 130, 255, 190))
    glow = glow.filter(ImageFilter.GaussianBlur(22))

    fg = Image.new("RGBA", (cw, cw), (0, 0, 0, 0))
    fd = ImageDraw.Draw(fg)
    fd.rounded_rectangle([pad, pad, pad + size, pad + size], radius=r, fill=(8, 102, 255, 255), outline=(90, 195, 255, 220), width=3)

    # Calendar + Checkmark vector (from ic_launcher_foreground.xml)
    s = size / 36.0
    ox, oy = pad + size * 0.21, pad + size * 0.20
    cal_w, cal_h = size * 0.58, size * 0.58
    lw = max(4, int(size * 0.055))
    fd.rounded_rectangle([ox, oy + cal_h * 0.12, ox + cal_w, oy + cal_h], radius=int(size * 0.08), outline=(255, 255, 255, 255), width=lw)
    fd.line([ox, oy + cal_h * 0.36, ox + cal_w, oy + cal_h * 0.36], fill=(255, 255, 255, 255), width=lw)
    fd.line([ox + cal_w * 0.28, oy, ox + cal_w * 0.28, oy + cal_h * 0.22], fill=(255, 255, 255, 255), width=lw)
    fd.line([ox + cal_w * 0.72, oy, ox + cal_w * 0.72, oy + cal_h * 0.22], fill=(255, 255, 255, 255), width=lw)
    # Checkmark
    p1 = (ox + cal_w * 0.28, oy + cal_h * 0.66)
    p2 = (ox + cal_w * 0.44, oy + cal_h * 0.81)
    p3 = (ox + cal_w * 0.74, oy + cal_h * 0.51)
    fd.line([p1, p2, p3], fill=(255, 255, 255, 255), width=lw, joint="curve")
    return Image.alpha_composite(glow, fg), pad


def make_phone_sprite(img_path, target_w=324):
    raw = Image.open(img_path).convert("RGBA")
    aspect = raw.height / raw.width
    scr_w = target_w
    scr_h = int(round(scr_w * aspect))
    # Cap height at 700 so it fits comfortably above horizon y=888
    if scr_h > 696:
        scr_h = 696
        scr_w = int(round(scr_h / aspect))
    scr = raw.resize((scr_w, scr_h), Image.Resampling.LANCZOS)

    # Mask screen with rounded corners
    scr_r = 34
    mask = Image.new("L", (scr_w, scr_h), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, scr_w - 1, scr_h - 1], radius=scr_r, fill=255)

    pad = 36
    bezel = 11
    bw, bh = scr_w + bezel * 2, scr_h + bezel * 2
    cw, ch = bw + pad * 2, bh + pad * 2

    glow = Image.new("RGBA", (cw, ch), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.rounded_rectangle([pad - 2, pad - 2, pad + bw + 2, pad + bh + 2], radius=scr_r + bezel, fill=(0, 175, 255, 115))
    glow = glow.filter(ImageFilter.GaussianBlur(22))

    body = Image.new("RGBA", (cw, ch), (0, 0, 0, 0))
    bd = ImageDraw.Draw(body)
    bd.rounded_rectangle(
        [pad, pad, pad + bw, pad + bh],
        radius=scr_r + bezel,
        fill=(14, 22, 38, 255),
        outline=(56, 189, 248, 220),
        width=2,
    )
    body.paste(scr, (pad + bezel, pad + bezel), mask)
    # Camera punch-hole
    cx = pad + bw // 2
    cy = pad + bezel + 13
    bd.ellipse([cx - 5, cy - 5, cx + 5, cy + 5], fill=(20, 24, 32, 255))
    return Image.alpha_composite(glow, body), pad, scr_w, scr_h, bezel


def make_base_background():
    # Vectorized radial + vertical dark cyber space gradient
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    nx = (xx - W * 0.5) / (W * 0.55)
    ny = (yy - H * 0.42) / (H * 0.55)
    rad = np.clip(1.0 - 0.55 * (nx * nx + ny * ny), 0.0, 1.0)

    r = 3.0 + 9.0 * rad
    g = 8.0 + 24.0 * rad
    b = 20.0 + 54.0 * rad

    # Subtle horizon glow around y = 856 (pink) and y = 888 (cyan)
    pink_glow = np.exp(-((yy - 854.0) / 14.0) ** 2)
    cyan_glow = np.exp(-((yy - 888.0) / 18.0) ** 2)
    r += 110.0 * pink_glow + 12.0 * cyan_glow
    g += 15.0 * pink_glow + 115.0 * cyan_glow
    b += 48.0 * pink_glow + 150.0 * cyan_glow

    # Floor darken below y = 888
    below = (yy > 888).astype(np.float32)
    r = r * (1.0 - 0.45 * below)
    g = g * (1.0 - 0.45 * below)
    b = b * (1.0 - 0.35 * below)

    # Subtle CRT scanlines every 3px
    scan = np.where((yy.astype(np.int32) % 3) == 0, 0.95, 1.0)
    rgb = np.stack([r * scan, g * scan, b * scan], axis=-1)

    # Star dust
    rng = np.random.default_rng(42)
    for _ in range(95):
        sx = int(rng.integers(40, W - 40))
        sy = int(rng.integers(35, 845))
        br = float(rng.uniform(45, 145))
        rgb[sy : sy + 2, sx : sx + 2, 0] += br * 0.5
        rgb[sy : sy + 2, sx : sx + 2, 1] += br * 0.85
        rgb[sy : sy + 2, sx : sx + 2, 2] += br

    img = Image.fromarray(np.clip(rgb, 0, 255).astype(np.uint8), mode="RGB")
    d = ImageDraw.Draw(img)

    # Crisp horizon lines
    d.line([(0, 854), (W, 854)], fill=(190, 38, 86), width=1)
    d.line([(0, 888), (W, 888)], fill=(0, 215, 245), width=2)

    # 4 HUD Corner Brackets
    bk = (68, 128, 168)
    L = 28
    # Top-left (48, 36)
    d.line([(48, 36 + L), (48, 36), (48 + L, 36)], fill=bk, width=2)
    # Top-right (W-48, 36)
    d.line([(W - 48 - L, 36), (W - 48, 36), (W - 48, 36 + L)], fill=bk, width=2)
    # Bottom-left (48, H-32)
    d.line([(48, H - 32 - L), (48, H - 32), (48 + L, H - 32)], fill=bk, width=2)
    # Bottom-right (W-48, H-32)
    d.line([(W - 48 - L, H - 32), (W - 48, H - 32), (W - 48, H - 32 - L)], fill=bk, width=2)

    # Static Top-Left HUD text
    d.text((74, 42), "//  XIANJI  v1.4.0", font=F_MONO_19, fill=(118, 162, 198))
    return img


def make_grid_strips(base_img, period=30):
    strips = []
    y0 = 889
    gh = H - y0
    base_crop = base_img.crop((0, y0, W, H))
    for step in range(period):
        st = base_crop.copy().convert("RGBA")
        ov = Image.new("RGBA", (W, gh), (0, 0, 0, 0))
        od = ImageDraw.Draw(ov)
        # Perspective radial lines from vanishing point (W/2, -160 relative to y0)
        vx, vy = W // 2, -140
        for i in range(-14, 15):
            bx = W // 2 + i * 165
            # Intersect with y = 0 and y = gh
            t_top = (0 - vy) / (gh - vy)
            tx = vx + (bx - vx) * t_top
            alpha = int(58 * max(0.15, 1.0 - abs(i) / 15.5))
            od.line([(tx, 0), (bx, gh)], fill=(0, 195, 235, alpha), width=1)
        # Moving horizontal perspective lines
        phase = step / float(period)
        for k in range(8):
            u = (k + phase) / 8.0
            py = int((u ** 1.85) * gh)
            alpha = int(18 + 56 * u)
            col = (210, 50, 95, alpha // 2) if k % 3 == 0 else (0, 200, 240, alpha)
            od.line([(0, py), (W, py)], fill=col, width=1)
        strips.append(Image.alpha_composite(st, ov).convert("RGB"))
    return strips


# ==============================================================================
# 3. DRAWING HELPERS (Glitch Text, Pills, Subtitles, Transitions)
# ==============================================================================
GLITCH_CHARS = "$!<B%#=^*01?/+X"

def draw_glitch_text(canvas, text, x, y, font, color, local_t, dur=0.30, anchor="mm", glow_col=None):
    d = ImageDraw.Draw(canvas)
    if local_t < 0:
        return
    if local_t < dur:
        prog = local_t / dur
        rng = random.Random(int(local_t * 60) + len(text) * 17)
        n_reveal = int(len(text) * prog)
        disp = "".join(
            text[i] if i < n_reveal else rng.choice(GLITCH_CHARS)
            for i in range(len(text))
        )
        off = int((1.0 - prog) * 7) + 2
        d.text((x - off, y), disp, font=font, fill=(0, 229, 255), anchor=anchor)
        d.text((x + off, y), disp, font=font, fill=(255, 42, 109), anchor=anchor)
        d.text((x, y), disp, font=font, fill=color, anchor=anchor)
    else:
        if glow_col is not None:
            # Fast crisp 4-way halo
            for dx, dy in ((-2, 0), (2, 0), (0, -2), (0, 2)):
                d.text((x + dx, y + dy), text, font=font, fill=glow_col, anchor=anchor)
        d.text((x, y), text, font=font, fill=color, anchor=anchor)


def paste_rgba(frame_rgb, sprite_rgba, x, y, alpha_mul=1.0):
    if alpha_mul <= 0.01:
        return
    if alpha_mul < 0.995:
        r, g, b, a = sprite_rgba.split()
        a = a.point(lambda p: int(p * alpha_mul))
        sprite_rgba = Image.merge("RGBA", (r, g, b, a))
    # Clip safely to canvas bounds
    sw, sh = sprite_rgba.size
    x0, y0 = int(round(x)), int(round(y))
    cx0, cy0 = max(0, x0), max(0, y0)
    cx1, cy1 = min(W, x0 + sw), min(H, y0 + sh)
    if cx1 <= cx0 or cy1 <= cy0:
        return
    sub_sp = sprite_rgba.crop((cx0 - x0, cy0 - y0, cx1 - x0, cy1 - y0))
    bg_crop = frame_rgb.crop((cx0, cy0, cx1, cy1)).convert("RGBA")
    comp = Image.alpha_composite(bg_crop, sub_sp).convert("RGB")
    frame_rgb.paste(comp, (cx0, cy0))


def make_pill(text, font=F_BOLD_22, text_col=C_WHITE, border_col=C_CYAN, fill_col=(8, 28, 56, 220), px=24, py=11):
    dummy = ImageDraw.Draw(Image.new("RGBA", (10, 10)))
    bb = dummy.textbbox((0, 0), text, font=font)
    tw, th = bb[2] - bb[0], bb[3] - bb[1]
    w, h = tw + px * 2, th + py * 2 + 4
    box, pad = make_glow_box(w, h, radius=h // 2, fill=fill_col, border=(*border_col, 225), border_w=2, glow_color=border_col, glow_r=10, pad=16)
    d = ImageDraw.Draw(box)
    d.text((pad + w // 2, pad + h // 2 - 1), text, font=font, fill=text_col, anchor="mm")
    return box, pad, w, h


def draw_subtitle(frame_rgb, sub_parts, alpha=1.0):
    if alpha <= 0.02 or not sub_parts:
        return
    dummy = ImageDraw.Draw(frame_rgb)
    widths = []
    for txt, _ in sub_parts:
        bb = dummy.textbbox((0, 0), txt, font=F_SUB)
        widths.append(bb[2] - bb[0])
    total_w = sum(widths)
    pad_x, pad_y = 32, 13
    bw, bh = total_w + pad_x * 2, 62
    bx, by = (W - bw) // 2, 926

    ov = Image.new("RGBA", (bw, bh), (0, 0, 0, 0))
    od = ImageDraw.Draw(ov)
    od.rounded_rectangle([0, 0, bw - 1, bh - 1], radius=16, fill=(4, 10, 24, int(205 * alpha)), outline=(45, 95, 145, int(120 * alpha)), width=1)
    cx = pad_x
    cmap = {
        "white": (248, 251, 255),
        "cyan": (34, 211, 238),
        "red": (255, 77, 109),
    }
    for (txt, cname), tw in zip(sub_parts, widths):
        col = cmap.get(cname, (248, 251, 255))
        od.text((cx, bh // 2 - 2), txt, font=F_SUB, fill=(*col, int(255 * alpha)), anchor="lm")
        cx += tw
    paste_rgba(frame_rgb, ov, bx, by, 1.0)


def draw_hud_overlay(frame_rgb, frame_idx, sector_num):
    d = ImageDraw.Draw(frame_rgb)
    # Top-right timecode: MM:SS:FF
    secs = frame_idx // FPS
    ff = frame_idx % FPS
    tc = f"{secs // 60:02d}:{secs % 60:02d}:{ff:02d}"
    dot_col = (245, 158, 11) if (frame_idx // 15) % 2 == 0 else (180, 95, 12)
    d.ellipse([1696, 47, 1708, 59], fill=dot_col)
    d.text((1720, 42), tc, font=F_MONO_19, fill=(215, 175, 95))

    # Bottom-left sector
    d.text((74, 1018), f"SECTOR  {sector_num:02d}  /  09", font=F_MONO_16, fill=(92, 126, 165))

    # Bottom-right signal bars
    d.text((1685, 1018), "SIGNAL", font=F_MONO_16, fill=(92, 126, 165))
    active_bars = 4 + ((frame_idx // 10) % 2)
    for b in range(5):
        bx = 1762 + b * 11
        col = (0, 215, 245) if b < active_bars else (45, 70, 98)
        d.rectangle([bx, 1022, bx + 7, 1033], fill=col)


def draw_glitch_wipe(frame_rgb, prog):
    # Horizontal translucent cyber scan bars during sector transitions (prog in 0..1)
    strength = math.sin(prog * math.pi)
    if strength <= 0.02:
        return
    ov = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    od = ImageDraw.Draw(ov)
    bars = [
        (110, 68, (0, 210, 255)),
        (235, 95, (215, 45, 105)),
        (395, 58, (0, 185, 235)),
        (510, 105, (190, 40, 95)),
        (675, 72, (0, 215, 245)),
        (790, 52, (220, 55, 110)),
    ]
    for idx, (by, bh, col) in enumerate(bars):
        shift = int((prog - 0.5) * 420 * (1 if idx % 2 == 0 else -1))
        x0 = max(0, shift)
        x1 = min(W, W + shift)
        od.rectangle([x0, by, x1, by + bh], fill=(*col, int(92 * strength)))
    bg = frame_rgb.convert("RGBA")
    frame_rgb.paste(Image.alpha_composite(bg, ov).convert("RGB"), (0, 0))


def draw_vec_check(d, cx, cy, r=8, col=(255, 255, 255), width=3):
    d.line([(cx - r, cy + 1), (cx - r // 4, cy + r - 1), (cx + r + 1, cy - r + 2)], fill=col, width=width, joint="curve")


def draw_vec_heart(d, cx, cy, r=8, col=(255, 110, 155)):
    d.ellipse([cx - r, cy - r, cx + 1, cy + 1], fill=col)
    d.ellipse([cx - 1, cy - r, cx + r, cy + 1], fill=col)
    d.polygon([(cx - r, cy - r // 4), (cx + r, cy - r // 4), (cx, cy + r + 2)], fill=col)


# ==============================================================================
# 4. PRE-BUILD RICH FEATURE CARDS FOR SECTORS 01 - 09
# ==============================================================================
def build_sprites():
    sp = {}
    sp["logo"], sp["logo_pad"] = make_app_icon(148)
    sp["logo_lg"], sp["logo_lg_pad"] = make_app_icon(158)

    # Phones
    sp["ph_ocr"]    = make_phone_sprite(os.path.join(REPO_DIR, "docs", "screenshots", "ocr-confirm.png"), 320)
    sp["ph_home"]   = make_phone_sprite(os.path.join(REPO_DIR, "docs", "screenshots", "home.png"), 320)
    sp["ph_chat"]   = make_phone_sprite(os.path.join(REPO_DIR, "docs", "screenshots", "chat.png"), 320)
    sp["ph_med"]    = make_phone_sprite(os.path.join(ASSETS_DIR, "screen_medicine_zh.png"), 320)
    sp["ph_invite"] = make_phone_sprite(os.path.join(ASSETS_DIR, "screen_invite_qr_zh.png"), 306)
    sp["ph_family"] = make_phone_sprite(os.path.join(ASSETS_DIR, "screen_family_feed_zh.png"), 306)
    sp["ph_backup"] = make_phone_sprite(os.path.join(ASSETS_DIR, "screen_me_backup_zh.png"), 320)

    # Sector 01 floating expiry warning tags
    warn_tags = [
        "EXP 2026.10.28",
        "BB 10/2026",
        "有效期至 2026-10-30",
        "生产日期 2026.04.01",
        "布洛芬 · EXP 2026.09",
        "开封后 7 天内用完",
    ]
    sp["warn_tags"] = []
    for wt in warn_tags:
        box, pad = make_glow_box(248, 52, radius=10, fill=(38, 8, 18, 190), border=(225, 48, 82, 185), border_w=1, glow_color=C_PINK, glow_r=8, pad=14)
        d = ImageDraw.Draw(box)
        d.text((pad + 124, pad + 26), wt, font=F_BOLD_22, fill=(255, 115, 138), anchor="mm")
        d.line([(pad + 18, pad + 27), (pad + 230, pad + 27)], fill=(255, 58, 92, 220), width=2)
        sp["warn_tags"].append((box, pad))

    # Sector 02 brand pills
    s2_defs = [
        ("拍照离线识别", C_CYAN),
        ("到期与吃药提醒", C_CYAN),
        ("扫码 / 摇一摇共享", C_PINK),
        ("家庭群与动态", C_PINK),
        ("价格与营养月报", C_GREEN),
        ("本地备份与双语", C_AMBER),
    ]
    sp["s2_pills"] = [make_pill(t, F_BOLD_26, C_WHITE, col, (8, 22, 46, 230), 28, 13) for t, col in s2_defs]

    # Sector 03A pills
    sp["s3_pills"] = [
        make_pill("不需要联网", F_BOLD_24, C_WHITE, C_CYAN, (8, 28, 56, 230), 24, 11),
        make_pill("国产手机直接可用", F_BOLD_24, C_WHITE, C_CYAN, (8, 28, 56, 230), 24, 11),
        make_pill("重拍换图自动择优", F_BOLD_24, C_WHITE, C_GREEN, (8, 36, 30, 230), 24, 11),
    ]

    # Sector 03B formula cards
    c_prod, p_prod = make_glow_box(370, 128, radius=18, fill=(8, 22, 46, 235), border=(*C_CYAN, 220), glow_color=C_CYAN)
    d = ImageDraw.Draw(c_prod)
    d.text((p_prod + 28, p_prod + 26), "生产日期", font=F_REG_21, fill=C_MUTED)
    d.text((p_prod + 28, p_prod + 62), "2026.05.08", font=F_BOLD_40, fill=C_WHITE)
    sp["s3_prod"] = (c_prod, p_prod)

    c_shelf, p_shelf = make_glow_box(370, 128, radius=18, fill=(8, 22, 46, 235), border=(*C_CYAN, 220), glow_color=C_CYAN)
    d = ImageDraw.Draw(c_shelf)
    d.text((p_shelf + 28, p_shelf + 26), "保质期", font=F_REG_21, fill=C_MUTED)
    d.text((p_shelf + 28, p_shelf + 62), "9 个月", font=F_BOLD_40, fill=C_WHITE)
    sp["s3_shelf"] = (c_shelf, p_shelf)

    c_exp, p_exp = make_glow_box(450, 225, radius=22, fill=(8, 34, 28, 240), border=(*C_GREEN, 240), border_w=3, glow_color=C_GREEN, glow_r=20)
    d = ImageDraw.Draw(c_exp)
    d.text((p_exp + 32, p_exp + 28), "自动推算到期日", font=F_BOLD_22, fill=(110, 235, 160))
    d.text((p_exp + 32, p_exp + 68), "2027.02.07", font=F_BOLD_48, fill=C_WHITE)
    d.rounded_rectangle([p_exp + 32, p_exp + 145, p_exp + 235, p_exp + 195], radius=24, fill=(22, 92, 52, 240), outline=(*C_GREEN, 230), width=2)
    d.text((p_exp + 133, p_exp + 170), "还剩 98 天", font=F_BOLD_26, fill=(134, 255, 180), anchor="mm")
    sp["s3_exp"] = (c_exp, p_exp)

    sp["s3_open_pill"] = make_pill("开封后另算保质期  ·  必填项柔和呼吸提示", F_BOLD_22, (220, 242, 255), C_BLUE, (10, 28, 62, 225), 26, 11)

    # Sector 04A Stat & Item cards (Compose white crisp cards with cyan HUD glow!)
    c_stat, p_stat = make_glow_box(920, 148, radius=22, fill=(248, 250, 255, 250), border=(*C_CYAN, 210), glow_color=C_CYAN)
    d = ImageDraw.Draw(c_stat)
    cols_s = [("0", "已过期", (228, 30, 63), 155), ("1", "快过期", (235, 145, 12), 460), ("4", "全部物品", (28, 30, 33), 765)]
    for num, lbl, nc, cx in cols_s:
        d.text((p_stat + cx, p_stat + 48), num, font=F_BOLD_48, fill=nc, anchor="mm")
        d.text((p_stat + cx, p_stat + 106), lbl, font=F_BOLD_24, fill=(101, 103, 107), anchor="mm")
    d.line([(p_stat + 308, p_stat + 28), (p_stat + 308, p_stat + 120)], fill=(224, 228, 235), width=2)
    d.line([(p_stat + 612, p_stat + 28), (p_stat + 612, p_stat + 120)], fill=(224, 228, 235), width=2)
    sp["s4_stat"] = (c_stat, p_stat)

    c_item, p_item = make_glow_box(920, 182, radius=22, fill=(248, 250, 255, 250), border=(245, 166, 35, 230), glow_color=C_AMBER)
    d = ImageDraw.Draw(c_item)
    d.rounded_rectangle([p_item + 28, p_item + 24, p_item + 108, p_item + 104], radius=16, fill=(231, 240, 255))
    d.text((p_item + 68, p_item + 64), "奶", font=F_BOLD_34, fill=C_BLUE, anchor="mm")
    d.text((p_item + 132, p_item + 34), "鲜牛奶  Milk", font=F_BOLD_30, fill=(28, 30, 33))
    d.text((p_item + 132, p_item + 74), "冰箱  ·  11月3日到期", font=F_REG_24, fill=(101, 103, 107))
    d.rounded_rectangle([p_item + 725, p_item + 38, p_item + 888, p_item + 86], radius=24, fill=(254, 243, 219))
    d.text((p_item + 806, p_item + 62), "还剩 2 天", font=F_BOLD_24, fill=(195, 112, 8), anchor="mm")
    d.line([(p_item + 28, p_item + 122), (p_item + 892, p_item + 122)], fill=(226, 230, 236), width=2)
    draw_vec_check(d, p_item + 192, p_item + 153, r=8, col=(42, 148, 72), width=3)
    d.text((p_item + 255, p_item + 151), "吃完了", font=F_BOLD_24, fill=(42, 148, 72), anchor="mm")
    d.text((p_item + 675, p_item + 151), "×  扔掉了（支持随时撤销）", font=F_BOLD_24, fill=(101, 103, 107), anchor="mm")
    sp["s4_item"] = (c_item, p_item)

    # Sector 04B Merged Notification + v1.4.0 Inline Action Card
    c_notif, p_notif = make_glow_box(920, 168, radius=22, fill=(10, 26, 56, 240), border=(*C_BLUE, 240), border_w=2, glow_color=C_BLUE)
    d = ImageDraw.Draw(c_notif)
    d.rounded_rectangle([p_notif + 32, p_notif + 24, p_notif + 60, p_notif + 52], radius=7, fill=C_BLUE)
    draw_vec_check(d, p_notif + 46, p_notif + 38, r=6, col=C_WHITE, width=3)
    d.text((p_notif + 72, p_notif + 26), "鲜记  ·  每天 09:00 定时合并成一条通知", font=F_BOLD_22, fill=(96, 175, 255))
    d.text((p_notif + 32, p_notif + 66), "3 件快过期", font=F_BOLD_34, fill=C_WHITE)
    d.text((p_notif + 32, p_notif + 114), "牛奶（明天）、面包（今天）、酸奶（还剩 2 天）", font=F_REG_24, fill=(205, 222, 245))
    sp["s4_notif"] = (c_notif, p_notif)

    c_inl, p_inl = make_glow_box(920, 128, radius=20, fill=(8, 30, 48, 238), border=(*C_CYAN, 230), glow_color=C_CYAN)
    d = ImageDraw.Draw(c_inl)
    d.text((p_inl + 32, p_inl + 36), "v1.4.0 提醒列表直接操作", font=F_BOLD_26, fill=C_WHITE)
    d.text((p_inl + 32, p_inl + 76), "单件提醒卡片下直接点处理，不用再跳回首页", font=F_REG_21, fill=C_MUTED)
    d.rounded_rectangle([p_inl + 575, p_inl + 38, p_inl + 725, p_inl + 90], radius=26, fill=(22, 92, 52, 245), outline=(*C_GREEN, 230), width=2)
    draw_vec_check(d, p_inl + 610, p_inl + 65, r=7, col=(134, 255, 180), width=3)
    d.text((p_inl + 664, p_inl + 64), "吃完了", font=F_BOLD_22, fill=(134, 255, 180), anchor="mm")
    d.rounded_rectangle([p_inl + 742, p_inl + 38, p_inl + 892, p_inl + 90], radius=26, fill=(38, 48, 66, 245), outline=(140, 165, 195, 200), width=2)
    d.text((p_inl + 817, p_inl + 64), "× 扔掉了", font=F_BOLD_22, fill=C_WHITE, anchor="mm")
    sp["s4_inline"] = (c_inl, p_inl)

    # Sector 05 Medicine Alarm Card + Pills
    c_med, p_med = make_glow_box(920, 225, radius=22, fill=(10, 26, 54, 242), border=(*C_CYAN, 235), border_w=2, glow_color=C_CYAN)
    d = ImageDraw.Draw(c_med)
    d.text((p_med + 34, p_med + 28), "[ ALARM ]  系统精确闹钟  ·  每天 08:00  /  20:00", font=F_BOLD_22, fill=C_CYAN)
    d.text((p_med + 34, p_med + 72), "该吃药了 · 爷爷", font=F_BOLD_40, fill=C_WHITE)
    d.text((p_med + 34, p_med + 132), "布洛芬缓释胶囊：每次 1 粒（每日 2 次）", font=F_REG_24, fill=(208, 224, 248))
    d.text((p_med + 34, p_med + 172), "▲ 若药盒已过有效期，闹钟自动附带换新提醒", font=F_REG_18, fill=(245, 182, 82))
    d.rounded_rectangle([p_med + 705, p_med + 78, p_med + 886, p_med + 142], radius=32, fill=(8, 102, 255, 255), outline=(120, 205, 255, 230), width=2)
    draw_vec_check(d, p_med + 746, p_med + 111, r=8, col=C_WHITE, width=3)
    d.text((p_med + 812, p_med + 110), "吃过了", font=F_BOLD_26, fill=C_WHITE, anchor="mm")
    sp["s5_med"] = (c_med, p_med)

    sp["s5_pills"] = [
        make_pill("只在吃药人手机上响", F_BOLD_24, C_WHITE, C_CYAN, (8, 28, 56, 230), 24, 11),
        make_pill("支持片 / 粒 / 袋 / 毫升 / 滴 / 喷", F_BOLD_24, C_WHITE, C_BLUE, (8, 28, 56, 230), 24, 11),
    ]

    # Sector 06 Family Sync Center Badges
    sp["s6_join_pills"] = [
        make_pill("扫二维码", F_BOLD_22, C_WHITE, C_CYAN, (8, 28, 56, 235), 22, 10),
        make_pill("摇一摇", F_BOLD_22, C_WHITE, C_CYAN, (8, 28, 56, 235), 22, 10),
        make_pill("6位邀请码", F_BOLD_22, C_WHITE, C_CYAN, (8, 28, 56, 235), 22, 10),
    ]
    sp["s6_noserver"] = make_pill("不用服务器  ·  不用注册账号", F_BOLD_24, (255, 195, 215), C_PINK, (46, 12, 28, 235), 28, 12)
    sp["s6_feed_pill"] = make_pill("成员贡献数 & 家庭动态实时同步", F_BOLD_22, (205, 245, 255), C_CYAN, (8, 28, 52, 230), 26, 11)

    c_shake, p_shake = make_glow_box(520, 120, radius=20, fill=(248, 250, 255, 250), border=(*C_BLUE, 230), glow_color=C_BLUE, glow_r=14)
    d = ImageDraw.Draw(c_shake)
    d.text((p_shake + 26, p_shake + 26), "小雨 想加入「我们家」", font=F_BOLD_26, fill=(28, 30, 33))
    d.text((p_shake + 26, p_shake + 68), "对方在附近摇了摇手机，点同意即刻同步", font=F_REG_18, fill=(101, 103, 107))
    d.rounded_rectangle([p_shake + 402, p_shake + 34, p_shake + 494, p_shake + 84], radius=14, fill=(8, 102, 255, 255))
    d.text((p_shake + 448, p_shake + 59), "同意", font=F_BOLD_22, fill=C_WHITE, anchor="mm")
    sp["s6_shake_card"] = (c_shake, p_shake)

    # Sector 07A Chat + Like cards
    c_chat, p_chat = make_glow_box(920, 215, radius=22, fill=(248, 250, 255, 250), border=(*C_CYAN, 215), glow_color=C_CYAN)
    d = ImageDraw.Draw(c_chat)
    d.text((p_chat + 32, p_chat + 20), "小雨", font=F_REG_18, fill=(101, 103, 107))
    d.rounded_rectangle([p_chat + 30, p_chat + 48, p_chat + 545, p_chat + 102], radius=20, fill=(231, 240, 255))
    d.text((p_chat + 52, p_chat + 75), "@所有人", font=F_BOLD_24, fill=C_BLUE, anchor="lm")
    d.text((p_chat + 154, p_chat + 75), "晚上回家吃饭吗？我买了草莓放冰箱了", font=F_REG_21, fill=(28, 30, 33), anchor="lm")
    d.rounded_rectangle([p_chat + 645, p_chat + 128, p_chat + 888, p_chat + 184], radius=22, fill=C_BLUE)
    d.text((p_chat + 766, p_chat + 156), "@小雨  好的！", font=F_BOLD_24, fill=C_WHITE, anchor="mm")
    sp["s7_chat"] = (c_chat, p_chat)

    c_like, p_like = make_glow_box(920, 118, radius=20, fill=(14, 24, 48, 240), border=(*C_PINK, 225), glow_color=C_PINK)
    d = ImageDraw.Draw(c_like)
    d.ellipse([p_like + 28, p_like + 29, p_like + 88, p_like + 89], fill=(253, 231, 243))
    d.text((p_like + 58, p_like + 59), "妈", font=F_BOLD_26, fill=(194, 24, 91), anchor="mm")
    d.text((p_like + 108, p_like + 40), "妈妈 按时吃完了「鲜牛奶」", font=F_BOLD_26, fill=C_WHITE)
    d.text((p_like + 108, p_like + 76), "给家人按时吃完的记录点赞鼓励，对方立即收到通知", font=F_REG_18, fill=C_MUTED)
    d.rounded_rectangle([p_like + 720, p_like + 34, p_like + 888, p_like + 86], radius=26, fill=(68, 16, 36, 245), outline=(*C_PINK, 235), width=2)
    draw_vec_heart(d, p_like + 758, p_like + 60, r=7, col=(255, 110, 155))
    d.text((p_like + 820, p_like + 60), "已赞 +2", font=F_BOLD_22, fill=(255, 130, 168), anchor="mm")
    sp["s7_like"] = (c_like, p_like)

    # Sector 07B Monthly Report Card (base box; bars animated dynamically!)
    c_rep, p_rep = make_glow_box(920, 395, radius=22, fill=(10, 26, 50, 242), border=(*C_GREEN, 230), border_w=2, glow_color=C_GREEN)
    d = ImageDraw.Draw(c_rep)
    d.text((p_rep + 34, p_rep + 26), "[ REPORT ]  10月家庭汇报  ·  全家 3 人（每月 1 号自动发到家庭群）", font=F_BOLD_24, fill=(120, 240, 170))
    d.rounded_rectangle([p_rep + 34, p_rep + 74, p_rep + 445, p_rep + 148], radius=16, fill=(14, 52, 36, 235), outline=(*C_GREEN, 180), width=1)
    draw_vec_check(d, p_rep + 66, p_rep + 112, r=8, col=(142, 255, 185), width=3)
    d.text((p_rep + 88, p_rep + 111), "吃完了 18 样  ·  共 ¥326.0", font=F_BOLD_26, fill=(142, 255, 185), anchor="lm")
    d.rounded_rectangle([p_rep + 470, p_rep + 74, p_rep + 886, p_rep + 148], radius=16, fill=(14, 38, 62, 235), outline=(*C_CYAN, 180), width=1)
    d.text((p_rep + 492, p_rep + 111), "★ 扔掉了 0 样  ·  一点没浪费", font=F_BOLD_26, fill=C_CYAN, anchor="lm")
    d.text((p_rep + 34, p_rep + 172), "营养摄入对比（参考《中国居民膳食营养素参考摄入量》）", font=F_REG_18, fill=C_MUTED)
    sp["s7_rep"] = (c_rep, p_rep)

    # Sector 08 Backup / I18n / Privacy stacked cards
    s8_defs = [
        ("01  ·  本地 .zip 一键备份与合并恢复", "打包物品、照片、聊天记录与设置，换手机导入自动合并、不覆盖新改动", C_CYAN),
        ("02  ·  中英文自由切换  ·  深色模式与大字号", "默认跟随系统语言，可在「我的」随时切换中英文，日夜护眼清晰易读", C_BLUE),
        ("03  ·  零服务器  ·  零账号  ·  纯本地隐私保护", "拍照本机识别不上传，家人局域网 / 蓝牙加密直连，开发者收不到任何数据", C_GREEN),
    ]
    sp["s8_cards"] = []
    for title, desc, col in s8_defs:
        cb, pb = make_glow_box(920, 126, radius=20, fill=(10, 24, 48, 240), border=(*col, 225), glow_color=col, glow_r=14)
        d = ImageDraw.Draw(cb)
        d.text((pb + 30, pb + 36), title, font=F_BOLD_26, fill=C_WHITE)
        d.text((pb + 30, pb + 80), desc, font=F_REG_21, fill=(192, 212, 238))
        sp["s8_cards"].append((cb, pb))

    # Sector 09 CTA Pill
    sp["s9_cta"] = make_pill("v1.4.0   ·   安卓 8.0+   ·   GitHub Releases 免费下载", F_BOLD_26, C_WHITE, C_PINK, (46, 12, 28, 235), 36, 15)

    return sp


# ==============================================================================
# 5. FRAME RENDERER BY SECTOR
# ==============================================================================
def render_frame(frame_idx, t, timeline, base_bg, grid_strips, sp):
    frame = base_bg.copy()
    frame.paste(grid_strips[frame_idx % len(grid_strips)], (0, 889))

    lines = timeline["lines"]
    # Find active line
    active = lines[-1]
    for item in lines:
        if item["seg_start"] <= t < item["seg_end"]:
            active = item
            break

    sec = active["sector"]
    # Find sector time bounds
    sec_lines = [l for l in lines if l["sector"] == sec]
    sec_start = sec_lines[0]["seg_start"]
    sec_end = sec_lines[-1]["seg_end"]
    st = t - sec_start
    lt = t - active["seg_start"]

    # Gentle hover offset for phones
    hover_y = int(math.sin(t * 2.2) * 5)

    # ---------------- SECTOR 01: HOOK ----------------
    if sec == 1:
        tag_positions = [
            (130, 145), (1530, 135),
            (95, 435),  (1560, 445),
            (155, 705), (1510, 710),
        ]
        for idx, ((box, pad), (tx, ty)) in enumerate(zip(sp["warn_tags"], tag_positions)):
            a = smoothstep(0.05 + idx * 0.08, 0.40 + idx * 0.08, st) * 0.85
            dy = int(math.sin(t * 1.8 + idx) * 6)
            paste_rgba(frame, box, tx - pad, ty - pad + dy, a)

        d = ImageDraw.Draw(frame)
        if st > 0.08:
            d.text((W // 2, 255), "[ ! ]   W A R N I N G   ·   E X P I R E D", font=F_MONO_22, fill=(255, 92, 122), anchor="mm")
        draw_glitch_text(frame, "冰箱里的酸奶 · 药箱里的药", W // 2, 348, F_BOLD_48, C_WHITE, st - 0.12, dur=0.26)
        # "又过期了？" slams in synchronized with second half of line 1
        slam_t = st - max(1.05, active["voice_start"] - sec_start + active["voice_dur"] * 0.52)
        if slam_t >= -0.15:
            draw_glitch_text(frame, "又过期了？", W // 2, 505, F_BOLD_128, (255, 240, 245), slam_t + 0.15, dur=0.28, glow_col=(235, 28, 72))

    # ---------------- SECTOR 02: BRAND REVEAL ----------------
    elif sec == 2:
        a_logo = ease_out_back(smoothstep(0.0, 0.45, st))
        paste_rgba(frame, sp["logo"], W // 2 - 74 - sp["logo_pad"], int(142 - (1.0 - a_logo) * 35) - sp["logo_pad"], min(1.0, st / 0.25))
        draw_glitch_text(frame, "鲜 记", W // 2, 385, F_BOLD_112, C_WHITE, st - 0.16, dur=0.28, glow_col=(0, 145, 235))
        if st > 0.35:
            d = ImageDraw.Draw(frame)
            d.text((W // 2, 488), "X I A N J I   ·   E X P I R Y   &   F A M I L Y   T R A C K E R   ·   v 1 . 4 . 0", font=F_MONO_19, fill=C_CYAN, anchor="mm")

        # 2 rows of 3 pills
        rows_y = [575, 658]
        for r_idx in range(2):
            row_pills = sp["s2_pills"][r_idx * 3 : (r_idx + 1) * 3]
            gap = 24
            tot_w = sum(p[2] for p in row_pills) + gap * 2
            cx = (W - tot_w) // 2
            for c_idx, (pbox, ppad, pw, ph) in enumerate(row_pills):
                idx = r_idx * 3 + c_idx
                pa = smoothstep(0.45 + idx * 0.12, 0.80 + idx * 0.12, st)
                dy = int((1.0 - ease_out_cubic(pa)) * 22)
                paste_rgba(frame, pbox, cx - ppad, rows_y[r_idx] - ppad + dy, pa)
                cx += pw + gap

    # ---------------- SECTOR 03: SCAN & PARSE ----------------
    elif sec == 3:
        ph, pad, sw, sh, bz = sp["ph_ocr"]
        pa = ease_out_cubic(smoothstep(0.0, 0.45, st))
        px = int(230 - (1.0 - pa) * 90)
        py = 112 + hover_y
        paste_rgba(frame, ph, px - pad, py - pad, pa)

        # Cyan viewfinder brackets + laser scan beam during line 03_scan_a
        if pa > 0.4:
            d = ImageDraw.Draw(frame)
            vx0, vy0 = px - 8, py - 8
            vx1, vy1 = px + sw + bz * 2 + 8, py + sh + bz * 2 + 8
            bl = 26
            for (ax, ay, sx, sy) in [(vx0, vy0, 1, 1), (vx1, vy0, -1, 1), (vx0, vy1, 1, -1), (vx1, vy1, -1, -1)]:
                d.line([(ax, ay + sy * bl), (ax, ay), (ax + sx * bl, ay)], fill=C_CYAN, width=3)
            if active["id"] == "03_scan_a":
                beam_u = (math.sin(st * 2.8) * 0.5 + 0.5)
                by_scan = int(py + bz + 40 + beam_u * (sh - 80))
                d.line([(px + 4, by_scan), (px + sw + bz * 2 - 4, by_scan)], fill=(0, 240, 255), width=3)

        # Right Header
        d = ImageDraw.Draw(frame)
        d.text((700, 150), "[ 01 ]   S C A N   ·   P A R S E", font=F_MONO_22, fill=C_CYAN)
        draw_glitch_text(frame, "拍照识别", 700, 225, F_BOLD_64, C_WHITE, st - 0.08, dur=0.25, anchor="lm")

        if active["id"] == "03_scan_a":
            a1 = smoothstep(0.25, 0.60, lt)
            if a1 > 0.05:
                d.text((700, 345), "本机离线识别  ·  换图自动择优", font=F_BOLD_40, fill=C_WHITE)
                d.text((700, 412), "支持「有效期至 / EXP / BB」及「生产日期 + 保质期」中文数字写法", font=F_REG_24, fill=C_MUTED)
            cx = 700
            for idx, (pbox, ppad, pw, ph_h) in enumerate(sp["s3_pills"]):
                pa2 = smoothstep(0.45 + idx * 0.16, 0.80 + idx * 0.16, lt)
                paste_rgba(frame, pbox, cx - ppad, 485 - ppad + int((1 - pa2) * 18), pa2)
                cx += pw + 20
            if lt > 0.9:
                d.text((700, 600), "ML KIT  ·  ON-DEVICE OCR  ·  照片只留在手机本地", font=F_REG_21, fill=C_MUTED)
        else:
            # Phase B: Production + Shelf life -> Expiry
            c1, p1 = sp["s3_prod"]
            c2, p2 = sp["s3_shelf"]
            ce, pe = sp["s3_exp"]
            a_p = smoothstep(0.05, 0.38, lt)
            a_s = smoothstep(0.28, 0.62, lt)
            a_e = smoothstep(0.62, 1.00, lt)
            paste_rgba(frame, c1, 700 - p1, 305 - p1 + int((1 - a_p) * 18), a_p)
            if a_s > 0.1:
                d.text((885, 456), "+", font=F_BOLD_40, fill=C_CYAN, anchor="mm")
            paste_rgba(frame, c2, 700 - p2, 482 - p2 + int((1 - a_s) * 18), a_s)
            if a_e > 0.1:
                d.text((1112, 456), "→", font=F_BOLD_48, fill=C_GREEN, anchor="mm")
            paste_rgba(frame, ce, 1155 - pe, 345 - pe + int((1 - ease_out_back(a_e)) * 24), a_e)

            ob, op, ow, oh = sp["s3_open_pill"]
            ao = smoothstep(1.35, 1.75, lt)
            paste_rgba(frame, ob, 700 - op, 655 - op + int((1 - ao) * 15), ao)

    # ---------------- SECTOR 04: REMINDER & INLINE ACTIONS ----------------
    elif sec == 4:
        ph, pad, sw, sh, bz = sp["ph_home"]
        pa = ease_out_cubic(smoothstep(0.0, 0.45, st))
        px = int(230 - (1.0 - pa) * 90)
        py = 112 + hover_y
        paste_rgba(frame, ph, px - pad, py - pad, pa)

        d = ImageDraw.Draw(frame)
        d.text((700, 150), "[ 02 ]   R E M I N D E R   ·   Q U I C K   A C T I O N", font=F_MONO_22, fill=C_CYAN)
        draw_glitch_text(frame, "到期提醒", 700, 225, F_BOLD_64, C_WHITE, st - 0.08, dur=0.25, anchor="lm")

        if active["id"] == "05_rem_a":
            cs, ps = sp["s4_stat"]
            ci, pi = sp["s4_item"]
            a1 = smoothstep(0.15, 0.50, lt)
            a2 = smoothstep(0.50, 0.90, lt)
            paste_rgba(frame, cs, 700 - ps, 315 - ps + int((1 - a1) * 20), a1)
            paste_rgba(frame, ci, 700 - pi, 505 - pi + int((1 - a2) * 24), a2)
        else:
            # Phase B: Merged daily notification + v1.4.0 inline buttons
            tags = [
                ("●  牛奶  ·  明天到期", C_RED),
                ("●  面包  ·  今天到期", C_AMBER),
                ("●  酸奶  ·  还剩 2 天", C_AMBER),
            ]
            tx = 700
            for idx, (ttxt, tcol) in enumerate(tags):
                ta = smoothstep(0.05 + idx * 0.12, 0.35 + idx * 0.12, lt)
                if ta > 0.1:
                    d.rounded_rectangle([tx, 305, tx + 286, 355], radius=25, fill=(14, 28, 52), outline=tcol, width=2)
                    d.text((tx + 143, 330), ttxt, font=F_BOLD_22, fill=C_WHITE, anchor="mm")
                tx += 305
            cn, pn = sp["s4_notif"]
            ci2, pi2 = sp["s4_inline"]
            an = smoothstep(0.35, 0.72, lt)
            ai = smoothstep(1.15, 1.55, lt)
            paste_rgba(frame, cn, 700 - pn, 390 - pn + int((1 - an) * 20), an)
            paste_rgba(frame, ci2, 700 - pi2, 595 - pi2 + int((1 - ai) * 20), ai)

    # ---------------- SECTOR 05: MEDICINE ALARM ----------------
    elif sec == 5:
        ph, pad, sw, sh, bz = sp["ph_med"]
        pa = ease_out_cubic(smoothstep(0.0, 0.45, st))
        px = int(230 - (1.0 - pa) * 90)
        py = 112 + hover_y
        paste_rgba(frame, ph, px - pad, py - pad, pa)

        d = ImageDraw.Draw(frame)
        d.text((700, 150), "[ 03 ]   M E D I C I N E   ·   E X A C T   A L A R M", font=F_MONO_22, fill=C_CYAN)
        draw_glitch_text(frame, "吃药提醒", 700, 225, F_BOLD_64, C_WHITE, st - 0.08, dur=0.25, anchor="lm")

        cm, pm = sp["s5_med"]
        am = smoothstep(0.22, 0.62, st)
        paste_rgba(frame, cm, 700 - pm, 320 - pm + int((1 - am) * 22), am)

        cx = 700
        for idx, (pbox, ppad, pw, ph_h) in enumerate(sp["s5_pills"]):
            ap = smoothstep(0.85 + idx * 0.22, 1.25 + idx * 0.22, st)
            paste_rgba(frame, pbox, cx - ppad, 595 - ppad + int((1 - ap) * 18), ap)
            cx += pw + 22

    # ---------------- SECTOR 06: FAMILY SYNC (DUAL PHONES + QR + FEED) ----------------
    elif sec == 6:
        ph_l, pad_l, sw_l, sh_l, bz_l = sp["ph_invite"]
        ph_r, pad_r, sw_r, sh_r, bz_r = sp["ph_family"]
        pa = ease_out_cubic(smoothstep(0.0, 0.48, st))
        lx = int(155 - (1.0 - pa) * 80)
        rx = int(1435 + (1.0 - pa) * 80)
        py = 116 + hover_y
        paste_rgba(frame, ph_l, lx - pad_l, py - pad_l, pa)
        paste_rgba(frame, ph_r, rx - pad_r, py - pad_r, pa)

        d = ImageDraw.Draw(frame)
        d.text((W // 2, 152), "[ 04 ]   F A M I L Y   S Y N C", font=F_MONO_22, fill=C_CYAN, anchor="mm")
        draw_glitch_text(frame, "家人共享", W // 2, 225, F_BOLD_64, C_WHITE, st - 0.08, dur=0.25, anchor="mm")

        # 3 join method pills centered
        gap = 18
        tot_w = sum(p[2] for p in sp["s6_join_pills"]) + gap * 2
        cx = (W - tot_w) // 2
        for idx, (pbox, ppad, pw, ph_h) in enumerate(sp["s6_join_pills"]):
            ap = smoothstep(0.25 + idx * 0.12, 0.58 + idx * 0.12, st)
            paste_rgba(frame, pbox, cx - ppad, 305 - ppad + int((1 - ap) * 16), ap)
            cx += pw + gap

        if active["id"] == "08_fam_a":
            cs, ps = sp["s6_shake_card"]
            as_card = smoothstep(0.65, 1.05, lt)
            paste_rgba(frame, cs, (W - 520) // 2 - ps, 430 - ps + int((1 - ease_out_back(as_card)) * 22), as_card)
        else:
            # Animated encrypted Wi-Fi / Bluetooth sync bridge between left & right phones
            ab = smoothstep(0.05, 0.45, lt)
            if ab > 0.1:
                y_br = 455
                x_start, x_end = 535, 1385
                d.text((W // 2, y_br - 34), "Wi-Fi  /  蓝牙局域网自动同步", font=F_BOLD_26, fill=C_WHITE, anchor="mm")
                # Dashed line + moving data packets
                for seg_x in range(x_start, x_end, 26):
                    d.line([(seg_x, y_br), (min(x_end, seg_x + 14), y_br)], fill=(0, 195, 235), width=3)
                for p_i in range(3):
                    u = ((t * 0.85 + p_i / 3.0) % 1.0)
                    px_dot = int(x_start + u * (x_end - x_start))
                    d.ellipse([px_dot - 6, y_br - 6, px_dot + 6, y_br + 6], fill=(130, 250, 255))
                # Center Lock badge
                d.rounded_rectangle([W // 2 - 245, y_br + 24, W // 2 + 245, y_br + 76], radius=26, fill=(10, 30, 58), outline=C_CYAN, width=2)
                d.text((W // 2, y_br + 50), "[ E2EE ]  SPAKE2 + AES-GCM 加密传输", font=F_BOLD_22, fill=C_CYAN, anchor="mm")

            nb, npad, nw, nh = sp["s6_noserver"]
            an = smoothstep(0.55, 0.95, lt)
            paste_rgba(frame, nb, (W - nw) // 2 - npad, 575 - npad + int((1 - an) * 16), an)

            fb, fpad, fw, fh = sp["s6_feed_pill"]
            af = smoothstep(1.25, 1.65, lt)
            paste_rgba(frame, fb, (W - fw) // 2 - fpad, 660 - fpad + int((1 - af) * 16), af)

    # ---------------- SECTOR 07: CHAT, LIKES & MONTHLY REPORT ----------------
    elif sec == 7:
        ph, pad, sw, sh, bz = sp["ph_chat"]
        pa = ease_out_cubic(smoothstep(0.0, 0.45, st))
        px = int(230 - (1.0 - pa) * 90)
        py = 112 + hover_y
        paste_rgba(frame, ph, px - pad, py - pad, pa)

        d = ImageDraw.Draw(frame)
        d.text((700, 150), "[ 05 ]   C H A T   ·   L I K E S   ·   R E P O R T", font=F_MONO_22, fill=C_CYAN)
        draw_glitch_text(frame, "家庭群与月报", 700, 225, F_BOLD_64, C_WHITE, st - 0.08, dur=0.25, anchor="lm")

        if active["id"] == "10_chat_a":
            cc, pc = sp["s7_chat"]
            cl, pl = sp["s7_like"]
            ac = smoothstep(0.15, 0.52, lt)
            al = smoothstep(1.05, 1.48, lt)
            paste_rgba(frame, cc, 700 - pc, 310 - pc + int((1 - ac) * 20), ac)
            paste_rgba(frame, cl, 700 - pl, 565 - pl + int((1 - al) * 20), al)
        else:
            cr, pr = sp["s7_rep"]
            ar = smoothstep(0.08, 0.45, lt)
            rx0, ry0 = 700, 305 + int((1 - ar) * 20)
            paste_rgba(frame, cr, rx0 - pr, ry0 - pr, ar)
            if ar > 0.35:
                d = ImageDraw.Draw(frame)
                nutrients = [
                    ("蛋白质", 0.92, "充足 · 92%", C_GREEN),
                    ("钙元素", 0.84, "接近推荐 · 84%", C_CYAN),
                    ("维生素 C", 0.96, "达标 · 96%", C_GREEN),
                ]
                for idx, (n_name, ratio, status_txt, ncol) in enumerate(nutrients):
                    by = ry0 + 214 + idx * 54
                    bp = ease_out_cubic(smoothstep(0.35 + idx * 0.20, 1.05 + idx * 0.20, lt))
                    d.text((rx0 + 36, by + 13), n_name, font=F_BOLD_22, fill=C_WHITE, anchor="lm")
                    bar_x0, bar_x1 = rx0 + 165, rx0 + 685
                    d.rounded_rectangle([bar_x0, by + 2, bar_x1, by + 24], radius=11, fill=(22, 42, 68))
                    fill_w = max(22, int((bar_x1 - bar_x0) * ratio * bp))
                    d.rounded_rectangle([bar_x0, by + 2, bar_x0 + fill_w, by + 24], radius=11, fill=ncol)
                    d.text((rx0 + 708, by + 13), status_txt, font=F_BOLD_22, fill=ncol, anchor="lm")

    # ---------------- SECTOR 08: BACKUP, I18N & PRIVACY ----------------
    elif sec == 8:
        ph, pad, sw, sh, bz = sp["ph_backup"]
        pa = ease_out_cubic(smoothstep(0.0, 0.45, st))
        px = int(230 - (1.0 - pa) * 90)
        py = 112 + hover_y
        paste_rgba(frame, ph, px - pad, py - pad, pa)

        d = ImageDraw.Draw(frame)
        d.text((700, 150), "[ 06 ]   B A C K U P   ·   I 1 8 N   ·   P R I V A C Y", font=F_MONO_22, fill=C_CYAN)
        draw_glitch_text(frame, "备份与多语言", 700, 225, F_BOLD_64, C_WHITE, st - 0.08, dur=0.25, anchor="lm")

        for idx, (cb, pb) in enumerate(sp["s8_cards"]):
            ac = smoothstep(0.18 + idx * 0.26, 0.58 + idx * 0.26, st)
            paste_rgba(frame, cb, 700 - pb, 305 + idx * 146 - pb + int((1 - ac) * 20), ac)

    # ---------------- SECTOR 09: OUTRO ----------------
    elif sec == 9:
        a_logo = ease_out_back(smoothstep(0.0, 0.45, st))
        paste_rgba(frame, sp["logo_lg"], W // 2 - 79 - sp["logo_lg_pad"], int(165 - (1.0 - a_logo) * 30) - sp["logo_lg_pad"], min(1.0, st / 0.25))
        draw_glitch_text(frame, "鲜 记", W // 2, 420, F_BOLD_112, C_WHITE, st - 0.14, dur=0.26, glow_col=(0, 145, 235))
        if st > 0.30:
            d = ImageDraw.Draw(frame)
            d.text((W // 2, 535), "全家一起不浪费", font=F_BOLD_48, fill=(224, 238, 255), anchor="mm")
        cta_b, cta_p, cta_w, cta_h = sp["s9_cta"]
        ac = smoothstep(0.48, 0.88, st)
        paste_rgba(frame, cta_b, (W - cta_w) // 2 - cta_p, 622 - cta_p + int((1 - ac) * 18), ac)

    # Sector transition glitch wipe (first 0.22s of sectors 3..9)
    if sec >= 3 and st < 0.22:
        draw_glitch_wipe(frame, st / 0.22)

    # Subtitle & HUD overlay
    sub_in = smoothstep(active["seg_start"] + 0.08, active["seg_start"] + 0.25, t)
    sub_out = 1.0 - smoothstep(active["seg_end"] - 0.22, active["seg_end"] - 0.03, t)
    draw_subtitle(frame, active["sub_parts"], sub_in * sub_out)
    draw_hud_overlay(frame, frame_idx, sec)
    return frame


def main():
    with open(os.path.join(VIDEOS_DIR, "scripts-and-copy", "timeline-1.4.0.json"), "r", encoding="utf-8") as f:
        timeline = json.load(f)

    audio_wav = build_audio_track(timeline)
    base_bg = make_base_background()
    grid_strips = make_grid_strips(base_bg, period=30)
    sp = build_sprites()

    total_frames = int(round(timeline["total_duration"] * FPS))
    os.makedirs(os.path.dirname(OUT_VIDEO), exist_ok=True)

    cmd = [
        FFMPEG,
        "-y",
        "-f", "rawvideo",
        "-vcodec", "rawvideo",
        "-pix_fmt", "rgb24",
        "-s", f"{W}x{H}",
        "-r", str(FPS),
        "-i", "-",
        "-i", audio_wav,
        "-c:v", "libx264",
        "-preset", "medium",
        "-crf", "18",
        "-pix_fmt", "yuv420p",
        "-c:a", "aac",
        "-b:a", "192k",
        "-shortest",
        "-movflags", "+faststart",
        OUT_VIDEO,
    ]
    proc = subprocess.Popen(cmd, stdin=subprocess.PIPE, stderr=subprocess.PIPE)

    for idx in range(total_frames):
        t = idx / float(FPS)
        frm = render_frame(idx, t, timeline, base_bg, grid_strips, sp)
        proc.stdin.write(frm.tobytes())
        if idx % 300 == 0 or idx == total_frames - 1:
            print(f"Rendered frame {idx + 1}/{total_frames} ({(idx + 1) * 100.0 / total_frames:.1f}%)")

    proc.stdin.close()
    stderr_bytes = proc.stderr.read()
    rc = proc.wait()
    if rc != 0:
        raise RuntimeError(f"FFmpeg failed ({rc}): {stderr_bytes.decode('utf-8', errors='replace')}")
    print(f"SUCCESS! Saved video to {OUT_VIDEO} ({os.path.getsize(OUT_VIDEO)} bytes)")


if __name__ == "__main__":
    main()

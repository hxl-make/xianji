import asyncio
import json
import os
import shutil
import subprocess
import wave
import edge_tts
import imageio_ffmpeg
import numpy as np

BASE_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SCREENS_DIR = os.path.join(BASE_DIR, "assets", "screens")
HTML_DIR = os.path.join(SCREENS_DIR, "html")
VOICE_DIR = os.path.join(BASE_DIR, "assets", "voiceover")
COPY_DIR = os.path.join(BASE_DIR, "scripts-and-copy")

os.makedirs(HTML_DIR, exist_ok=True)
os.makedirs(VOICE_DIR, exist_ok=True)
os.makedirs(COPY_DIR, exist_ok=True)

FFMPEG = imageio_ffmpeg.get_ffmpeg_exe()
MSEDGE_CANDIDATES = [
    r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe",
    r"C:\Program Files\Microsoft\Edge\Application\msedge.exe",
    shutil.which("msedge") or "",
    shutil.which("chrome") or "",
]
BROWSER = next((p for p in MSEDGE_CANDIDATES if p and os.path.exists(p)), None)

LINES = [
    {
        "id": "01_hook",
        "sector": 1,
        "tts": "冰箱里的酸奶、药箱里的药，又过期了？",
        "sub_parts": [("冰箱里的酸奶、药箱里的药，", "white"), ("又过期了？", "red")],
        "lead_pad": 0.35,
        "tail_pad": 0.45,
    },
    {
        "id": "02_brand",
        "sector": 2,
        "tts": "鲜记：拍一下保质期，快过期时提醒你，全家一起不浪费。",
        "sub_parts": [("鲜记", "cyan"), ("：拍一下保质期，快过期时提醒你，全家一起不浪费", "white")],
        "lead_pad": 0.30,
        "tail_pad": 0.45,
    },
    {
        "id": "03_scan_a",
        "sector": 3,
        "tts": "对着包装拍一张，本机离线识别，重拍换图自动择优；",
        "sub_parts": [("对着包装拍一张，", "white"), ("本机离线识别", "cyan"), ("，重拍换图自动择优", "white")],
        "lead_pad": 0.30,
        "tail_pad": 0.25,
    },
    {
        "id": "04_scan_b",
        "sector": 3,
        "tts": "生产日期加保质期，自动算出到期日，开封后还能另算。",
        "sub_parts": [("生产日期 + 保质期，", "white"), ("自动算出到期日", "cyan"), ("，开封后还能另算", "white")],
        "lead_pad": 0.15,
        "tail_pad": 0.45,
    },
    {
        "id": "05_rem_a",
        "sector": 4,
        "tts": "首页按紧急程度排好，还剩几天一眼看清；",
        "sub_parts": [("首页按紧急程度排好，", "white"), ("还剩几天一眼看清", "cyan")],
        "lead_pad": 0.30,
        "tail_pad": 0.25,
    },
    {
        "id": "06_rem_b",
        "sector": 4,
        "tts": "每天合并一条通知不刷屏，在提醒页就能直接点吃完了或扔掉了。",
        "sub_parts": [("每天一条提醒不刷屏，提醒页直接点", "white"), ("「吃完了 / 扔掉了」", "cyan")],
        "lead_pad": 0.15,
        "tail_pad": 0.45,
    },
    {
        "id": "07_med",
        "sector": 5,
        "tts": "家里的药品还能设每日吃药提醒，到点精确闹钟，只提醒吃药的那个人。",
        "sub_parts": [("药品支持", "white"), ("每日吃药精确闹钟", "cyan"), ("，只提醒吃药的那个人", "white")],
        "lead_pad": 0.30,
        "tail_pad": 0.45,
    },
    {
        "id": "08_fam_a",
        "sector": 6,
        "tts": "扫一扫二维码或摇一摇，家人就能加入；",
        "sub_parts": [("扫一扫二维码", "cyan"), (" 或 ", "white"), ("摇一摇", "cyan"), ("，家人就能加入", "white")],
        "lead_pad": 0.30,
        "tail_pad": 0.25,
    },
    {
        "id": "09_fam_b",
        "sector": 6,
        "tts": "同一个 Wi-Fi 或蓝牙加密自动同步，不需要服务器，家庭动态一目了然。",
        "sub_parts": [("同一 Wi-Fi / 蓝牙", "white"), ("加密自动同步", "cyan"), ("，不用服务器，家庭动态一目了然", "white")],
        "lead_pad": 0.15,
        "tail_pad": 0.45,
    },
    {
        "id": "10_chat_a",
        "sector": 7,
        "tts": "家庭群里艾特一下，谁买了什么都知道，按时吃完还能互相点赞；",
        "sub_parts": [("家庭群 ", "white"), ("@ 一下", "cyan"), (" 谁买了什么都知道，按时吃完还能", "white"), ("互相点赞", "cyan")],
        "lead_pad": 0.30,
        "tail_pad": 0.25,
    },
    {
        "id": "11_chat_b",
        "sector": 7,
        "tts": "每月自动生成开销统计与营养月报，吃掉多少、省下多少清清楚楚。",
        "sub_parts": [("每月自动生成", "white"), ("开销统计与家庭营养月报", "cyan"), ("，吃掉多少清清楚楚", "white")],
        "lead_pad": 0.15,
        "tail_pad": 0.45,
    },
    {
        "id": "12_backup",
        "sector": 8,
        "tts": "支持中英文切换与本地一键备份恢复，换手机也不丢数据。",
        "sub_parts": [("支持", "white"), ("中英文切换", "cyan"), ("与", "white"), ("本地一键备份恢复", "cyan"), ("，换手机也不丢数据", "white")],
        "lead_pad": 0.30,
        "tail_pad": 0.45,
    },
    {
        "id": "13_outro",
        "sector": 9,
        "tts": "鲜记，全家一起不浪费。",
        "sub_parts": [("鲜记", "cyan"), ("，全家一起不浪费", "white")],
        "lead_pad": 0.35,
        "tail_pad": 1.15,
    },
]


async def synth_all_tts():
    for item in LINES:
        mp3_path = os.path.join(VOICE_DIR, f"{item['id']}.mp3")
        tmp_wav = os.path.join(VOICE_DIR, f"{item['id']}_tmp.wav")
        comm = edge_tts.Communicate(item["tts"], "zh-CN-XiaoxiaoNeural", rate="+6%")
        await comm.save(mp3_path)
        subprocess.run(
            [FFMPEG, "-y", "-i", mp3_path, "-ac", "1", "-ar", "44100", tmp_wav],
            check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
        )
        with wave.open(tmp_wav, "rb") as wf:
            raw = wf.readframes(wf.getnframes())
            sr = wf.getframerate()
        os.remove(tmp_wav)
        samples = np.frombuffer(raw, dtype=np.int16).astype(np.float32) / 32768.0
        win = int(sr * 0.01)
        env = np.convolve(np.abs(samples), np.ones(win) / win, mode="same")
        idx = np.where(env > 0.006)[0]
        if len(idx) > 0:
            s0 = max(0, idx[0] - int(sr * 0.03))
            s1 = min(len(samples), idx[-1] + int(sr * 0.06))
            trimmed = samples[s0:s1]
        else:
            trimmed = samples
        item["voice_dur"] = round(len(trimmed) / sr, 3)
        item["audio_file"] = f"assets/voiceover/{item['id']}.mp3"

    t = 0.0
    for item in LINES:
        item["seg_start"] = round(t, 3)
        item["voice_start"] = round(t + item["lead_pad"], 3)
        item["voice_end"] = round(item["voice_start"] + item["voice_dur"], 3)
        t = item["voice_end"] + item["tail_pad"]
        item["seg_end"] = round(t, 3)

    timeline_path = os.path.join(COPY_DIR, "timeline-1.4.0.json")
    with open(timeline_path, "w", encoding="utf-8") as f:
        json.dump({"total_duration": round(t, 3), "lines": LINES}, f, ensure_ascii=False, indent=2)
    print(f"TTS synthesized! Total duration: {t:.2f}s -> {timeline_path}")


def render_screens_from_html():
    if not BROWSER:
        print("Skip HTML screenshot render: Edge/Chrome not found")
        return
    for fn in sorted(os.listdir(HTML_DIR)):
        if not fn.endswith(".html"):
            continue
        html_path = os.path.join(HTML_DIR, fn)
        png_path = os.path.join(SCREENS_DIR, fn.replace(".html", ".png"))
        file_url = "file:///" + html_path.replace("\\", "/")
        subprocess.run(
            [
                BROWSER,
                "--headless",
                "--disable-gpu",
                "--hide-scrollbars",
                "--window-size=360,800",
                "--force-device-scale-factor=3",
                f"--screenshot={png_path}",
                file_url,
            ],
            check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
        )
        print(f"Rendered {png_path}")


if __name__ == "__main__":
    asyncio.run(synth_all_tts())
    render_screens_from_html()

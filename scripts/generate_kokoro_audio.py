import json
import os
import re
from pathlib import Path
import soundfile as sf
from kokoro_onnx import Kokoro

MODEL_PATH = os.environ.get("KOKORO_MODEL", "kokoro-v1.0.onnx")
VOICES_PATH = os.environ.get("KOKORO_VOICES", "voices-v1.0.bin")
OUT_DIR = Path("app/src/main/assets/audio")
OUT_DIR.mkdir(parents=True, exist_ok=True)

DEFAULT_SCENES = [
    {"id": 1, "speaker": "Grandma", "voice": "af_heart", "text": "Never light a lamp before the watching hour."},
    {"id": 2, "speaker": "Narrator", "voice": "bm_george", "text": "The courtyard settles into quiet paper shadows."},
]

def clean_line(text: str, speaker: str = "") -> str:
    s = text.strip()
    if speaker:
        s = re.sub(rf"^\s*{re.escape(speaker)}\s*[:\-–—]+\s*", "", s, flags=re.IGNORECASE)
    s = re.sub(r"^[A-Za-z0-9_ ]{1,24}\s*:\s*", "", s)
    return s.strip() or text.strip()

def load_scenes() -> list[dict]:
    for candidate in [
        Path("app/src/main/assets/scenes.json"),
        Path("app/src/main/assets/cast_manifest.json"),
    ]:
        if candidate.exists():
            data = json.loads(candidate.read_text(encoding="utf-8"))
            if isinstance(data, dict) and "scenes" in data:
                return data["scenes"]
            if isinstance(data, list):
                return data
    return DEFAULT_SCENES

def main() -> None:
    kokoro = Kokoro(MODEL_PATH, VOICES_PATH)
    scenes = load_scenes()
    for idx, scene in enumerate(scenes, start=1):
        speaker = scene.get("characterName") or scene.get("speaker") or ""
        voice = scene.get("speakerId") or scene.get("voice") or "af_heart"
        raw_text = scene.get("caption") or scene.get("text") or scene.get("line") or ""
        text = clean_line(raw_text, speaker)
        samples, sample_rate = kokoro.create(text, voice=voice, speed=1.0, lang="en-us")
        out_file = OUT_DIR / f"scene_{idx:02d}.wav"
        sf.write(out_file, samples, sample_rate)
        print(f"Wrote {out_file} ({voice})")

if __name__ == "__main__":
    main()

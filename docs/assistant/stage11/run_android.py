"""Автономная проверка синтеза и регрессия голосового ввода на эмуляторе."""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "stage10"))
import run_android as voice


if __name__ == "__main__":
    voice.CLASSES = ["speech.PlaybackTest", "speech.OfflineSynthesisTest",
                     "data.packs.BundledVoiceAccessTest", *voice.CLASSES]
    voice.main()

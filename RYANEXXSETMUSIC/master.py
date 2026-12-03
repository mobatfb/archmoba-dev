import argparse
import json
from pathlib import Path
from effects.pro.pitch_correction import MODES
from engine.mastering import master
from engine.presets import PROFILES

def main():
    parser = argparse.ArgumentParser(description="RYANEXXSETMUSIC: mastering modular")
    parser.add_argument("input")
    parser.add_argument("-o", "--output", default="output")
    parser.add_argument("--profile", choices=PROFILES, default="auto")
    parser.add_argument("--strength", type=float, default=0.65)
    parser.add_argument("--format", choices=("wav","mp3","flac","all"), default="wav")
    parser.add_argument("--lufs", type=float)
    parser.add_argument("--peak", type=float)
    parser.add_argument("--reference")
    parser.add_argument("--source-type", choices=("mix","vocal","beat"), default="mix")
    parser.add_argument("--pitch", choices=tuple(MODES), default="off")
    parser.add_argument("--key", default="auto", help="auto, chromatic, C:maj, A:min")
    parser.add_argument("--fx-config", help="JSON file of PRO effect overrides")
    args = parser.parse_args()
    try:
        fx = json.loads(Path(args.fx_config).read_text(encoding="utf-8")) if args.fx_config else None
        for file in master(args.input, args.output, args.profile, args.strength,
                           args.format, args.lufs, args.peak, args.reference, args.source_type, args.pitch, args.key, fx):
            print(file)
    except (RuntimeError, ValueError, OSError) as exc:
        parser.exit(1, f"Error: {exc}\n")

if __name__ == "__main__":
    main()

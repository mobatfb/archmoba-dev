import argparse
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
    args = parser.parse_args()
    try:
        for file in master(args.input, args.output, args.profile, args.strength,
                           args.format, args.lufs, args.peak, args.reference):
            print(file)
    except (RuntimeError, ValueError, OSError) as exc:
        parser.exit(1, f"Error: {exc}\n")

if __name__ == "__main__":
    main()

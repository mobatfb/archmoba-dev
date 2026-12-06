# Automatic lyrics (0.5.1)

Install the optional local multilingual Faster-Whisper Small model after reviewing terms:

    python setup_neural.py --models whisper --accept-model-terms

The model is downloaded during setup (approximately 486 MB for model files, plus dependencies). The installer runs a smoke test, records model SHA-256 hashes and a package lock. CPU INT8 by design, so no CUDA required. Python 3.10/3.11 recommended for the existing installer. Actual inference reads local weights and the original lead vocal, not the mixed master; no audio upload, translation or rewriting.

    python auto.py voz.wav pista.mp3 apoyo1.wav
    python auto.py voz.wav pista.mp3 --lyrics-language es

Language is auto-detected by default; force a language code if necessary. Supporting vocals are not transcribed into the main lyric because they can repeat/overlap it. Whisper can mishear sung and fast rap words or hallucinate, particularly in silence; VAD and independent decoding windows reduce risk but do not eliminate it. Review all lyrics manually. Low-confidence segment flags are heuristics, not calibrated confidence.

Each project contains LETRA.txt and LETRA_STATUS.json plus a revision snapshot LETRA.txt and LYRICS.json in reports/vNNN. A segment-level LETRA.lrc is created when transcription succeeds; timestamps are approximate and shifted to the project's vocal offset. The standalone HTML embeds the same lyric and status. The archive includes root and revision files. An existing manually supplied or edited LETRA.txt is preserved. Missing models, failed inference, or no recognized speech produce an explicitly pending notice (not invented words); rerender after installing to retry. A previously successful lyric is reused when source hash and requested language match. Lyrics do not affect audio processing or selection. No automatic GitHub commit or public release of new lyrics.

Upstream: https://github.com/SYSTRAN/faster-whisper ; https://huggingface.co/Systran/faster-whisper-small (model card lists MIT). Review third-party licenses before installation. The synthetic CI checks packaging, preservation and fallback with a test double; it does not validate real lyric accuracy.

## Standalone extractor (0.5.5)

After the one-time Whisper setup above, run:

    python letra.py "voz coro en 2m27s.wav"
    python letra.py "voz.wav" --language es --output output/mi_letra --offset 0.0

The default language is Spanish (`es`); use `--language auto` for detection. The default output is `output/lyrics/<source-name>-<hash-prefix>-<language>`. The root holds `LETRA.txt` and `LETRA_STATUS.json`; every invocation creates `reports/vNNN/` with `LETRA.txt`, `LYRICS.json` and (when successfully transcribed) `LETRA.lrc` and `LETRA.srt`. A matching original/language reuses successful recognition, and artist-edited text remains authoritative. Use a different output directory to transcribe a different source or language. `--offset` shifts subtitle timestamps in seconds; SRT segments entirely before zero are omitted. The normal autonomous production also generates SRT from recognized segments. Timing is segment-level and must be reviewed before rendering a lyric video.

Exit codes: 0 (recognized or artist-provided lyrics), 1 (invalid input/runtime error), 2 (transcription pending). A pending result includes a reason and installation instructions; run again after setup. No model installation is implicit; no audio is uploaded, no mastering performed, no automatic GitHub commits. Tests use a fake recognizer, not a real model.

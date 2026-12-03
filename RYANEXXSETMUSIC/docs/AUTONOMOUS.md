# AUTONOMOUS STUDIO 0.3.0

## Two files in
Install Python 3.10+, NumPy and FFmpeg (prefer 7+, built with rubberband and libmp3lame).
From RYANEXXSETMUSIC:
    python -m pip install -r requirements.txt
    python auto.py voz.wav instrumental.mp3

Or run python app.py and open http://127.0.0.1:8765/auto. The web server is intentionally localhost-only and accepts at most 200 MB combined uploads. No GitHub publication occurs automatically. Default: 5 candidate mixes. Use --candidates 8 for extended search.

The engine analyzes original files, selects a conservative DSP plan, detects approximate BPM/key, retains timing unless local onset evidence is unusually strong, processes tracks independently, applies automatic gain staging and band-selective unmasking, tries different balances and mastering targets, scores candidates with technical metrics, exports WAV/FLAC 24-bit with triangular dither and MP3 320 kbps, and verifies each encoded file. The selected vocal and instrumental group stems are limited separately for safe export, and do not exactly reconstruct the final bus master. A/B previews are loudness matched estimates of original sum vs master. Every input is copied without conversion and hashed.

## Session
projects/NAME/NAME.rxxmprj (schema 2.0) contains analysis, decisions, offsets, track parameters, selected candidate, all attempted alternatives, filter chains, software version, export metrics and warnings. Exports and reports use v001, v002, etc.
    python auto.py --replay projects/NAME/NAME.rxxmprj
Optional tracks: --extra backing=coros.wav --extra adlib=adlibs.wav --extra drums=bateria.wav
Optional reference: --reference referencia.wav
Pitch overrides: --pitch off|recommended|soft|natural|aggressive|robotic --key A:min
Replay recalculates candidates from originals and saved plan. It is not guaranteed bit-identical across FFmpeg/NumPy versions or neural backends.

## Optional neural capabilities
    python -m pip install -r requirements-neural.txt
Demucs htdemucs needs locally available model weights or an authorized model download, RAM and compute. Default auto requests separation only when measured band overlap is high; if unavailable or unsuccessful, use intact instrumental and report fallback. --stems on/off overrides selection.
For neural speech enhancement: --neural-model /local/model.rnnn requires a compatible FFmpeg arnndn model; applies only when noise is detected. No weights are bundled. Replay with neural restoration requires the same model. Neither neural integration is guaranteed to improve a song; listen to the results.

## Remote development / deployment
GitHub-hosted Actions is used only to validate the software with synthetic audio. For production remote use, deploy on your own authorized machine or server; use private transport, authentication, TLS and resource quotas. The local web app is not a public production service. GitHub may store authorized originals and manifests, but a remote binary upload mechanism is not part of this app. Do not commit third-party beats unless redistribution is permitted.

## Limits
Genre, emotional character, BPM, key, section boundaries and masking are signal heuristics, not human-level recognition or a learned listening model. Creative harmonies, doubling and formant shifts are not imposed on the lead automatically. Section detection suggests boundaries, not verified chorus/verse labels. Alignment is a bounded global shift; no syllable-level quantization or inferred missing intro. Final duration uses longest input plus offset, retaining original samples and padding. Quality checks detect technical violations; they cannot ensure artistic quality, commercial rights, intelligibility or exact musical synchronization. No automatic publishing to music platforms. If all candidates fail, stop and save error report.

## Recorded support vocals (0.4.1)

`python auto.py voz.wav pista.mp3 apoyo.wav apoyo1.wav apoyo2.wav`

Supports are optional, case-insensitive, naturally sorted by the numeric suffix, maximum 12 additional tracks in total. The local interface at /auto accepts multiple support WAVs (200 MB combined upload limit). Export all support recordings from the same time origin as the lead (including leading silence); no automatic lyrical alignment or guessing placement of cut-out clips. Each support is analyzed independently, uses conservative optional soft pitch correction if stable melodic notes and a credible key are available, has lower target loudness, and shares the lead timing offset. Multiple supports use modest alternating pan, aggregate level control and lead-triggered ducking. Original bytes are preserved. Named support WAVs retain their basenames in originals/; the manifest records their hashes and settings. Separate lead, support bus and combined vocal WAVs are exported if at least one support has measurable audio. Existing neural adapters still require installation/integration; the base DSP pipeline works without them.

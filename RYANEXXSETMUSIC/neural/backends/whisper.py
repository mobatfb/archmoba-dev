"""Local multilingual ASR for isolated original lead vocals. No upload or translation."""
import os,math,json
from pathlib import Path
from importlib.metadata import version
from .common import sha

MODEL="Systran/faster-whisper-small"
ASSETS=("config.json","model.bin","tokenizer.json","vocabulary.txt")

def run(req):
    from faster_whisper import WhisperModel
    folder=Path(os.environ["XDG_CACHE_HOME"])/"whisper-small"
    setup=bool(req.get("setup",False))
    if setup:
        from huggingface_hub import snapshot_download
        snapshot_download(repo_id=MODEL,local_dir=str(folder),allow_patterns=list(ASSETS))
    if not all((folder/f).is_file() for f in ASSETS):
        raise RuntimeError("Whisper weights not installed; run setup_neural.py --models whisper")
    weights={f:sha(folder/f) for f in ASSETS}
    # Check recorded hashes before loading the model during normal inference.
    if not setup:
        state=json.loads((folder.parent.parent/"ready.json").read_text(encoding="utf-8"))
        if state.get("weight_hashes")!=weights:raise RuntimeError("Whisper assets changed; verify/reinstall")
    model=WhisperModel(str(folder),device="cpu",compute_type="int8",
                       cpu_threads=max(1,min(8,os.cpu_count() or 1)),local_files_only=True)
    language=req.get("language","auto")
    segments,info=model.transcribe(req["source"],language=None if language=="auto" else language,
                                  task="transcribe",beam_size=5,temperature=0.,
                                  condition_on_previous_text=False,vad_filter=True,
                                  vad_parameters={"min_silence_duration_ms":1000,"speech_pad_ms":400},
                                  word_timestamps=False,language_detection_segments=3)
    result=[]
    for s in segments:
        text=s.text.strip()
        if not text or not (math.isfinite(s.start) and math.isfinite(s.end)) or s.end<=s.start:continue
        logp=float(s.avg_logprob);ns=float(s.no_speech_prob)
        result.append({"start":round(float(s.start),3),"end":round(float(s.end),3),"text":text,
                       "avg_logprob":round(logp,4) if math.isfinite(logp) else None,
                       "no_speech_probability":round(ns,4) if math.isfinite(ns) else None,
                       "review":not math.isfinite(logp) or logp<-.8 or ns>.5})
    prob=float(info.language_probability)
    return {"status":"applied" if result or setup else "no_speech","model":MODEL,"device":"cpu","compute_type":"int8",
            "language":info.language,"language_probability":prob if math.isfinite(prob) else None,
            "segments":result,"weight_hashes":weights,"ctranslate2_version":version("ctranslate2"),
            "smoke_test_only":setup,"method":"ASR on isolated lead; segment timing approximate"}

import json
import tempfile
from pathlib import Path
from .ffmpeg import require_tools, ff, input_args, local_input, probe
from .analyzer import band_energy, loudness, adapt
from .presets import load
from .normalize import normalize
from .exporter import export, CODECS
from .cover import read_cover
from effects.chain import build
from effects.pro.config import settings
from effects.pro import pitch_correction, transient_shaper, silence_guard, reference_matching

def master(source, output_dir, profile="auto", strength=0.65, fmt="wav",
           target=None, ceiling=None, reference=None, source_type="mix", pitch="off", pitch_key="auto", fx=None):
    require_tools()
    source = local_input(source)
    output_dir = Path(output_dir).resolve()
    output_dir.mkdir(parents=True, exist_ok=True)
    if not 0 <= strength <= 1:
        raise ValueError("Intensidad de 0 a 1.")
    if fmt not in (*CODECS, "all"):
        raise ValueError("Formato inválido.")
    p = load(profile)
    pro = settings(source_type, profile, fx)
    if pitch not in pitch_correction.MODES or (pitch != "off" and source_type != "vocal"):
        raise ValueError("La afinación solo se permite en voz aislada.")
    pitch_correction.parse_key(pitch_key)
    target = float(p["lufs"] if target is None else target)
    ceiling = float(p["true_peak"] if ceiling is None else ceiling)
    if not -24 <= target <= -8 or not -3 <= ceiling <= -0.5:
        raise ValueError("LUFS permitido: -24 a -8; dBTP: -3 a -0.5.")
    info = probe(source)
    rate = info["sample_rate"] if info["sample_rate"] in (44100, 48000, 88200, 96000) else 48000
    lra = p["lra"]
    outputs = []
    with tempfile.TemporaryDirectory(prefix="ryanexx-") as tmp:
        tmp = Path(tmp)
        decoded = tmp / "decoded.wav"
        processed = tmp / "processed.wav"
        normalized = tmp / "normalized.wav"
        ff([*input_args(source), "-map", "0:a:0", "-ar", rate, "-c:a", "pcm_f32le", str(decoded)])
        decoded_info = probe(decoded)
        samples = int(decoded_info["duration_ts"])
        before = loudness(decoded, target, ceiling, lra)
        if before["input_i"] is None or before["input_i"] < -65:
            raise ValueError("Audio silencioso o demasiado débil.")
        bands = band_energy(decoded)
        ref_bands = band_energy(local_input(reference)) if reference else None
        eq = adapt(bands, p, ref_bands)
        ref_filters, ref_report = [], None
        if reference and strength > 0:
            reference_matching_amount = pro["reference_strength"] * strength
            ref_filters, ref_report = reference_matching.match(decoded, local_input(reference), reference_matching_amount)
            eq = {"low":0, "high":0}
        source_fx = decoded
        pitch_report = {"mode":"off","applied":False}
        if pitch != "off":
            tuned = tmp / "tuned.wav"
            pitch_report = pitch_correction.apply(decoded, tuned, rate, info["channels"], samples, pitch, pitch_key)
            source_fx = tuned
        transient_report = None
        if pro["transient"] * strength > 0:
            transient = tmp / "transient.wav"
            transient_report = transient_shaper.apply(source_fx, transient, rate, info["channels"], pro["transient"] * strength)
            source_fx = transient
        graph = build(p, eq, strength, info["channels"], pro, ref_filters)
        ff([*input_args(source_fx), "-filter_complex", graph, "-map", "[out]",
            "-ar", rate, "-c:a", "pcm_f32le", str(processed)])
        stage_stats = normalize(processed, normalized, target, ceiling-0.2, lra, rate, samples)
        guard_report = {"enabled":False}
        if pro["silence_guard"]:
            guarded = tmp / "guarded.wav"
            guard_report = silence_guard.apply(decoded, normalized, guarded, rate, info["channels"])
            normalized = guarded
        report = {"version":"0.2.0","source_type":source_type,"pro_fx":pro,
                  "pitch_correction":pitch_report,"transient_shaper":transient_report,
                  "silence_guard":guard_report,"reference_matching":ref_report, "source":source.name, "profile":profile,
                  "strength":strength, "target_lufs":target, "ceiling_dbtp":ceiling,
                  "original":info, "decoded_samples":samples, "output_sample_rate":rate,
                  "before":before, "bands_db":bands, "reference_bands_db":ref_bands,
                  "adaptive_eq_db":eq, "filter_graph":graph, "after_effects":stage_stats,
                  "outputs":{}, "warnings":[]}
        for form in (CODECS if fmt == "all" else (fmt,)):
            dest = output_dir / f"{source.stem}_RYANEXX_MASTER.{form}"
            if dest.resolve() == source:
                raise ValueError("No se puede sobrescribir el original.")
            stats, gain = export(normalized, dest, form, rate, ceiling, target, lra)
            final_info = probe(dest)
            report["outputs"][form] = {"file":dest.name, "metrics":stats,
                                       "gain_correction_db":gain, "audio":final_info, "cover":read_cover(dest)}
            if abs(stats["input_i"] - target) > 1.0:
                report["warnings"].append(f"{form}: LUFS fuera del objetivo por dinámica o límite de pico.")
            outputs.append(dest)
        report_path = output_dir / f"{source.stem}_RYANEXX_REPORT.json"
        report_path.write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding="utf-8")
        outputs.append(report_path)
    return outputs

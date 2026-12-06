"""Explainable DSP selection. No claim of learned genre recognition."""
from .alignment import suggest
def plan(v,b):
    musical=v["voiced_fraction"]>.62 and v["stable_pitch_fraction"]>.30
    key=b["key"]["key"];kc=b["key"]["confidence"]
    mode="recommended" if musical and kc>=.15 and key!="chromatic" else "off"
    style="melodic" if musical else "spoken_or_rap"
    tempo=b["tempo"].get("bpm")
    n=v["noise_floor_dbfs"]
    noise=0 if n is None or n < -62 else min(10,max(3,round((n+62)*.32,1)))
    f=v["band_energy_fractions"]
    dynamic=v["active_dbfs"][2]-v["active_dbfs"][0]
    align=suggest(v,b)
    vocal={"role":"vocal","gain_target_lufs":-18.0 if musical else -18.7,"pan":0,
           "offset_ms":align["offset_ms"],"pitch":mode,"key":key if mode!="off" else "chromatic",
           "declip":v["flat_top_fraction"]>.00005,"declick":v["large_jump_fraction"]>.00025,
           "denoise_db":noise,"noise_floor":max(-80,min(-32,(n or -60))),
           "rider":min(.8,max(.25,(dynamic-5)/15)),"breath":.35,
           "plosive":.65 if f[0]>.07 else .25,"mud_db":-min(3,max(.5,1.1+(f[1]-.20)*6)),
           "presence_db":min(2.5,max(.4,1.4+(0.20-f[3])*4)),
           "parallel_mix":.20 if dynamic<14 else .33,"tube":.35,"room":.065 if musical else .038,
           "delay_mix":.05 if musical and tempo else .025 if tempo else 0,
           "formant_ratio":1.0,"double_mix":0.,"harmony_mix":0.}
    beat={"role":"beat","gain_target_lufs":-18.0 if musical else -17.7,"pan":0,"offset_ms":0,
          "declip":b["flat_top_fraction"]>.00015,"transient":.35 if b["crest_proxy_db"]<16 else .12,
          "sub_db":.8 if b["band_energy_fractions"][0]<.10 else 0,
          "tape":.20,"stereo":.45,"presence_db":-.8,"parallel_mix":.08}
    return {"style_heuristic":style,"bpm":tempo,"key":b["key"],"alignment":align,
            "tracks":{"vocal":vocal,"beat":beat},
            "mix":{"unmask":.32 if not musical else .28,"glue_ratio":1.45,"clipper":.32,
                   "target_lufs":-12.0 if not musical else -13.0,"ceiling_dbtp":-1.2,
                   "stereo":.35,"silence_guard":True,"reference_strength":.55},
            "decisions":["Speech/rap or uncertain pitch is not forcibly tuned" if mode=="off" else "Stable melodic vocal and credible beat key: recommended tuning",
                         "Synthetic short ambience, no unsolicited harmonies or creative pitch shift",
                         "Tempo and key are heuristic; preserve the performance when uncertain"]}

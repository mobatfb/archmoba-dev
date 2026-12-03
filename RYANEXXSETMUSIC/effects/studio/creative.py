"""Opt-in timbre, doubling and harmony. Default automation preserves the lead."""
from engine.ffmpeg import ff,input_args
from engine.normalize import length_filter
def formant(source,dest,rate,samples,ratio=1):
    if not .85<=ratio<=1.18:raise ValueError("Formant ratio outside conservative range")
    # Two opposing pitch shifts, first shifts spectral envelope and second preserves it.
    filt=f"rubberband=pitch={ratio}:formant=shifted:tempo=1:pitchq=quality,rubberband=pitch={1/ratio}:formant=preserved:tempo=1:pitchq=quality"
    ff([*input_args(source),"-af",filt+","+length_filter(samples,rate),"-c:a","pcm_f32le",str(dest)])
    return {"ratio":ratio,"method":"approximate formant shift using paired pitch operations"}
def layers(source,dest,rate,samples,double_mix=0,harmony_mix=0,semitones=3):
    if not 0<=double_mix<=.25 or not 0<=harmony_mix<=.25 or not -12<=semitones<=12:raise ValueError("Invalid creative layer")
    filters=[];labels=[];count=1+int(double_mix>0)+int(harmony_mix>0)
    if count==1:raise ValueError("No creative layer enabled")
    names=["dry"]+(["d"] if double_mix else [])+(["h"] if harmony_mix else [])
    filters.append("[0:a]asplit="+str(count)+"".join("["+n+"]" for n in names));labels.append("[dry]")
    if double_mix:
        filters.append(f"[d]adelay=18|27,volume={double_mix}[double]");labels.append("[double]")
    if harmony_mix:
        filters.append(f"[h]rubberband=pitch={2**(semitones/12):.8f}:tempo=1:formant=preserved,volume={harmony_mix}[harm]");labels.append("[harm]")
    graph=";".join(filters)+";"+"".join(labels)+f"amix=inputs={count}:normalize=0:duration=first,"+length_filter(samples,rate)+"[out]"
    ff([*input_args(source),"-filter_complex",graph,"-map","[out]","-c:a","pcm_f32le",str(dest)])
    return {"graph":graph,"double_mix":double_mix,"harmony_mix":harmony_mix,"semitones":semitones}

def graph(amount=.45, beat_tap=False):
    """Inputs 0=vocal, 1=beat, stereo and same sample length.
    Only the beat's presence band is ducked by the filtered voice.
    """
    if amount <= 0:
        if beat_tap:
            return "[1:a]asplit=2[bmix][beatcheck];[0:a][bmix]amix=inputs=2:normalize=0:duration=first[out]"
        return "[0:a][1:a]amix=inputs=2:normalize=0:duration=first[out]"
    tail = ("[beat]asplit=2[bmix][beatcheck];[v][bmix]" if beat_tap else "[v][beat]")
    return ("[0:a]asplit=2[v][sc];[sc]highpass=f=300,lowpass=f=4500[key];"
            "[1:a]acrossover=split=300 4500:order=4th[lo][mid][hi];"
            f"[mid][key]sidechaincompress=threshold=0.035:ratio={1+2*amount:.4f}:"
            f"attack=15:release=150:knee=2.8:mix={amount:.4f}[duck];"
            "[lo][duck][hi]amix=inputs=3:normalize=0:duration=first[beat];"
            +tail+"amix=inputs=2:normalize=0:duration=first[out]")

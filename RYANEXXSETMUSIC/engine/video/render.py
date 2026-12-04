"""Render an existing master, animated template and timestamped SRT into MP4."""
import argparse
import json
import math
import re
import subprocess
import tempfile
from pathlib import Path
import numpy as np
from .reactive import Spectrum, analyze, draw_bars


def capture(args):
    return subprocess.check_output([str(x) for x in args], stderr=subprocess.PIPE)


def probe(path, stream):
    data = json.loads(capture(['ffprobe','-v','error','-select_streams',stream,'-show_streams','-show_format','-of','json',path]))
    if not data.get('streams'):
        raise ValueError(f'Missing {stream} stream: {path}')
    s = data['streams'][0]
    return s, float(s.get('duration') or data['format']['duration'])


def srt_cues(path):
    def sec(t):
        h,m,s,ms = map(int,re.split(r'[:,.]',t))
        return h*3600+m*60+s+ms/1000
    cues = []
    for block in re.split(r'\n\s*\n', Path(path).read_text(encoding='utf-8-sig').strip()):
        lines = block.splitlines()
        for i, line in enumerate(lines):
            match = re.match(r'(\d+:\d+:\d+[,.]\d+)\s*-->\s*(\d+:\d+:\d+[,.]\d+)',line)
            if match:
                start,end = map(sec,match.groups())
                text = '\n'.join(lines[i+1:]).strip()
                if end <= start or not text:
                    raise ValueError('Invalid SRT cue: '+line)
                cues.append((start,end,text)); break
        else:
            raise ValueError('SRT block lacks timestamps')
    if not cues:
        raise ValueError('Empty SRT')
    return sorted(cues)


def make_ass(path, cues, title, duration):
    def stamp(t):
        n = round(max(0,t)*100); h,n = divmod(n,360000); m,n = divmod(n,6000); s,cs = divmod(n,100)
        return f'{h}:{m:02}:{s:02}.{cs:02}'
    def safe(s):
        return s.replace('\\','／').replace('{','｛').replace('}','｝').replace('\n',r'\N')
    header = '''[Script Info]\nScriptType: v4.00+\nPlayResX: 1080\nPlayResY: 1080\nWrapStyle: 0\n[V4+ Styles]\nFormat: Name,Fontname,Fontsize,PrimaryColour,SecondaryColour,OutlineColour,BackColour,Bold,Italic,Underline,StrikeOut,ScaleX,ScaleY,Spacing,Angle,BorderStyle,Outline,Shadow,Alignment,MarginL,MarginR,MarginV,Encoding\nStyle: Title,Arial,42,&H00F8F5EF,&H000000FF,&H00201308,&H00000000,-1,0,0,0,100,100,1,0,1,2,0,5,100,100,0,1\nStyle: Lyric,Arial,39,&H00FFFFFF,&H000000FF,&H00201308,&H00000000,-1,0,0,0,100,100,0,0,1,2,0,5,125,125,0,1\n[Events]\nFormat: Layer,Start,End,Style,Name,MarginL,MarginR,MarginV,Effect,Text\n'''
    rows = [f'Dialogue: 0,0:00:00.00,{stamp(duration)},Title,,0,0,0,,{{\\pos(540,550)}}{safe(title)}']
    for a,b,s in cues:
        if a < duration:
            rows.append(f'Dialogue: 0,{stamp(a)},{stamp(min(b,duration))},Lyric,,0,0,0,,{{\\pos(540,779)}}{safe(s)}')
    Path(path).write_text(header+'\n'.join(rows)+'\n',encoding='utf-8')


def render_video(master, template, lyrics, output, title, cfg=Spectrum(), preset='veryfast'):
    master,template,lyrics = [Path(p).resolve(strict=True) for p in (master,template,lyrics)]
    output = Path(output).resolve()
    if output.suffix.lower() != '.mp4' or output in (master,template,lyrics):
        raise ValueError('Output must be a distinct MP4')
    _, duration = probe(master,'a:0'); probe(template,'v:0')
    if not .1 <= duration <= 3600:
        raise ValueError('Audio duration must be 0.1..3600 seconds')
    cues = srt_cues(lyrics)
    if cues[-1][1] > duration + 1:
        raise ValueError('SRT exceeds master duration')
    pcm = capture(['ffmpeg','-v','error','-i',master,'-map','0:a:0','-ac','2','-ar','48000','-f','f32le','-'])
    values = analyze(np.frombuffer(pcm,dtype='<f4').reshape(-1,2),48000,cfg)
    output.parent.mkdir(parents=True,exist_ok=True)
    with tempfile.TemporaryDirectory(prefix='rxx-video-',dir=output.parent) as tmp:
        temp = Path(tmp); make_ass(temp/'lyrics.ass',cues,title,duration)
        target = temp/'render.mp4'
        graph = '[0:v]fps='+str(cfg.fps)+',scale=1080:1080:force_original_aspect_ratio=decrease,pad=1080:1080:(ow-iw)/2:(oh-ih)/2,setsar=1[bg];[bg][1:v]overlay=100:846:shortest=1,ass=lyrics.ass[v]'
        args = ['ffmpeg','-nostdin','-hide_banner','-loglevel','error','-y','-filter_complex_threads','2','-stream_loop','-1','-i',str(template),'-f','rawvideo','-pix_fmt','rgba','-s','880x134','-r',str(cfg.fps),'-i','pipe:0','-i',str(master),'-filter_complex',graph,'-map','[v]','-map','2:a:0','-c:v','libx264','-threads','4','-preset',preset,'-crf','19','-pix_fmt','yuv420p','-c:a','aac','-b:a','320k','-ar','48000','-movflags','+faststart','-t',f'{duration:.6f}',str(target)]
        with (temp/'ffmpeg.log').open('w+b') as log:
            p = subprocess.Popen(args,cwd=temp,stdin=subprocess.PIPE,stderr=log)
            try:
                for i, frame in enumerate(values):
                    p.stdin.write(draw_bars(frame).tobytes())
                    if (i+1) % (cfg.fps*15) == 0:
                        print(f'Video: {(i+1)/len(values)*100:.1f}%',flush=True)
                p.stdin.close()
                if p.wait() != 0:
                    raise RuntimeError('FFmpeg video failed')
            except BaseException as exc:
                if p.poll() is None:
                    p.kill()
                p.wait(); log.seek(0)
                if isinstance(exc,(BrokenPipeError,RuntimeError)):
                    raise RuntimeError(log.read().decode(errors='replace')[-5000:]) from exc
                raise
        v, vd = probe(target,'v:0'); _, ad = probe(target,'a:0')
        if (v.get('width'),v.get('height')) != (1080,1080) or abs(vd-duration) > 2/cfg.fps or abs(ad-duration) > .05:
            raise RuntimeError(f'Output validation failed: video={vd}, audio={ad}, source={duration}')
        target.replace(output)
    return output


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--master',required=True); p.add_argument('--template',required=True)
    p.add_argument('--lyrics',required=True); p.add_argument('--output',required=True); p.add_argument('--title',required=True)
    p.add_argument('--bass',type=float,default=1.55); p.add_argument('--transient',type=float,default=.65)
    p.add_argument('--preset',default='veryfast',choices=['ultrafast','superfast','veryfast','faster','fast','medium'])
    a=p.parse_args()
    print(render_video(a.master,a.template,a.lyrics,a.output,a.title,Spectrum(bass=a.bass,transient=a.transient),a.preset))

if __name__ == '__main__': main()

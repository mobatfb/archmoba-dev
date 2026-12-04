"""Render a trusted RYANEXX .rxxmprj mix session with FFmpeg 7+."""
import argparse, hashlib, json, math, re, subprocess, tempfile
from pathlib import Path
import sys
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
from engine.cover import embed

def run(args):
    p=subprocess.run(['ffmpeg','-nostdin','-hide_banner','-y',*map(str,args)],capture_output=True,text=True,encoding='utf-8',errors='replace',timeout=900)
    if p.returncode: raise RuntimeError(p.stderr[-4000:])
    return p.stderr

def stats(path, target=-12, peak=-1.3, lra=11):
    log=run(['-i',path,'-map','0:a:0','-af',f'loudnorm=I={target}:TP={peak}:LRA={lra}:print_format=json','-f','null','-'])
    data=json.loads(re.findall(r'\{[^{}]*"input_i"[^{}]*\}',log,re.S)[-1])
    return {k:(v if k=='normalization_type' else float(v)) for k,v in data.items()}

def sha256(path):
    h=hashlib.sha256()
    with path.open('rb') as f:
        for block in iter(lambda:f.read(1048576),b''):h.update(block)
    return h.hexdigest()

def resolve(root, rel):
    p=(root/rel).resolve()
    if not p.is_relative_to(root):raise ValueError('Path outside project')
    return p

def render(manifest, update=False):
    manifest=Path(manifest).resolve(); root=manifest.parent
    p=json.loads(manifest.read_text(encoding='utf-8'))
    if p.get("schema")=="rxxmprj/2.0":
        import sys
        sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
        from engine.production.autonomous import produce
        return produce(manifest,replay=True)
    if 'pro' in p:
        from render_pro import render as render_pro
        return render_pro(manifest)
    rate=p['sample_rate']; samples=p['length_samples']
    out=resolve(root,'exports'); out.mkdir(exist_ok=True)
    for t in p['tracks']:
        path=resolve(root,t['source'])
        if sha256(path)!=t['sha256']: raise ValueError(f'Original changed: {path.name}')
    with tempfile.TemporaryDirectory(prefix='rxxmix-') as tmp:
        tmp=Path(tmp); tracks=[]
        for t in p['tracks']:
            src=resolve(root,t['source']); stage=tmp/(t['id']+'.wav')
            run(['-i',src,'-map','0:a:0','-af',t['filter'],'-ar',rate,'-c:a','pcm_f32le',stage]); tracks.append(stage)
            if update:
                m=stats(stage);t['post_fx_lufs']=m['input_i'];t['post_fx_dbtp']=m['input_tp'];t['gain_db']=round(t['target_lufs']-m['input_i'],4)
                print(t['id'],t['post_fx_lufs'],t['post_fx_dbtp'],'gain',t['gain_db'],flush=True)
        vocal,beat=p['tracks']; cfg=p['mix']; graph=('[0:a]volume='+str(vocal['gain_db'])+'dB,apad=whole_len='+str(samples)+',atrim=end_sample='+str(samples)+'[v];'
            '[1:a]volume='+str(beat['gain_db'])+'dB,apad=whole_len='+str(samples)+',atrim=end_sample='+str(samples)+'[b];'
            '[v]asplit=2[voice][sc];[b][sc]'+cfg['sidechain_filter']+'[duck];'
            '[voice][duck]amix=inputs=2:normalize=0:duration=first,'+cfg['bus_filter']+'[out]')
        premaster=tmp/'mix.wav';run(['-i',tracks[0],'-i',tracks[1],'-filter_complex',graph,'-map','[out]','-ar',rate,'-c:a','pcm_f32le',premaster]); print('Mix created',flush=True)
        mcfg=p['master']; target=mcfg['target_lufs']; ceiling=mcfg['ceiling_dbtp']; internal=mcfg['normalizer_dbtp']; lra=mcfg['lra']
        if update:
            mcfg['measured']=stats(premaster,target,internal,lra)
        m=mcfg['measured']; filt=f'loudnorm=I={target}:TP={internal}:LRA={lra}:linear=true:measured_I={m["input_i"]}:measured_TP={m["input_tp"]}:measured_LRA={m["input_lra"]}:measured_thresh={m["input_thresh"]}:offset={m["target_offset"]},aresample={rate},apad=whole_len={samples},atrim=end_sample={samples}'
        normal=tmp/'master.wav';run(['-i',premaster,'-af',filt,'-ar',rate,'-c:a','pcm_f32le',normal]);print('Master normalized',flush=True)
        for item in p['exports']:
            dest=resolve(root,item['path']);gain=item.get('gain_correction_db',0); codec=item['codec_args']
            for i in range(4):
                run(['-i',normal,'-map_metadata','-1','-af',f'volume={gain}dB','-ar',rate,*codec,dest]);r=stats(dest,target,ceiling,lra)
                if r['input_tp']<=ceiling:break
                gain=round(gain+ceiling-r['input_tp']-.15,4)
            else:raise RuntimeError('True peak ceiling not met')
            item['cover']=embed(dest)
            item.update({'gain_correction_db':gain,'lufs':r['input_i'],'dbtp':r['input_tp'],'lra':r['input_lra']});print(dest.name,r['input_i'],r['input_tp'],flush=True)
    if update:
        p['mix']['filter_complex']=graph;p['master']['filter']=filt
        manifest.write_text(json.dumps(p,indent=2,ensure_ascii=False)+'\n',encoding='utf-8')
    return p

def video_from_project(args):
    from engine.video.render import render_video
    from engine.video.reactive import Spectrum
    manifest=Path(args.project).resolve(strict=True)
    data=json.loads(manifest.read_text(encoding='utf-8'))
    cfg=data.get('video_render',{})
    def choose(flag,key,default=None):
        if flag is not None:
            return Path(flag)
        value=cfg.get(key,default)
        if value is None:
            raise ValueError('Missing video input: '+key)
        return resolve(manifest.parent,value)
    master=choose(args.master_audio,'master')
    template=choose(args.template,'template')
    lyrics=choose(args.lyrics,'lyrics')
    dest=choose(args.video_output,'output','exports/'+manifest.stem+'_FINAL.mp4')
    spectrum=Spectrum(bass=float(cfg.get('bass',1.55)),transient=float(cfg.get('transient',.65)))
    return render_video(master,template,lyrics,dest,args.title or cfg.get('title') or data.get('project',manifest.stem),spectrum)

if __name__=='__main__':
    ap=argparse.ArgumentParser()
    ap.add_argument('project')
    ap.add_argument('--measure',action='store_true',help='Measure and update recipe')
    ap.add_argument('--render-video',action='store_true',help='Render existing master without changing the mix')
    ap.add_argument('--master-audio');ap.add_argument('--template');ap.add_argument('--lyrics')
    ap.add_argument('--video-output');ap.add_argument('--title')
    a=ap.parse_args()
    if a.render_video:
        if a.measure:ap.error('--measure cannot be combined with --render-video')
        print(video_from_project(a))
    else:
        if any((a.master_audio,a.template,a.lyrics,a.video_output,a.title)):ap.error('Video inputs require --render-video')
        render(a.project,a.measure)

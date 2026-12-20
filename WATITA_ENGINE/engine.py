import argparse
import subprocess
import tempfile
from pathlib import Path

def ff(*args):
    subprocess.run(["ffmpeg", "-hide_banner", "-loglevel", "error", "-y", *map(str,args)], check=True)

def main():
    p=argparse.ArgumentParser()
    p.add_argument("video", type=Path)
    p.add_argument("output", type=Path)
    p.add_argument("--model", required=True, type=Path)
    p.add_argument("--prompt", default="cinematic prehistoric jungle, realistic dinosaur in the background, natural lighting, coherent composition")
    a=p.parse_args()
    if not a.video.is_file() or not a.model.is_dir():
        p.error("Local video and model directory required")
    if a.output.resolve()==a.video.resolve():
        p.error("Output must differ from input")
    import torch
    from PIL import Image
    from diffusers import StableDiffusionImg2ImgPipeline
    if not torch.cuda.is_available():
        raise RuntimeError("CUDA unavailable; install a Pascal-compatible PyTorch build")
    pipe=StableDiffusionImg2ImgPipeline.from_pretrained(str(a.model),torch_dtype=torch.float16,local_files_only=True)
    pipe.enable_attention_slicing()
    pipe.to("cuda")
    a.output.parent.mkdir(parents=True,exist_ok=True)
    with tempfile.TemporaryDirectory() as tmp:
        d=Path(tmp)
        frame=d/"frame.png"
        ff("-ss","2","-i",a.video,"-frames:v","1",frame)
        im=Image.open(frame).convert("RGB").resize((384,640))
        result=pipe(prompt=a.prompt,image=im,strength=.65,num_inference_steps=25,guidance_scale=7)
        if result.nsfw_content_detected and result.nsfw_content_detected[0]:
            raise RuntimeError("Generated image flagged by safety checker")
        result.images[0].save(d/"world.png")
        norm="scale=480:800:force_original_aspect_ratio=decrease,pad=480:800:(ow-iw)/2:(oh-ih)/2,setsar=1,fps=24"
        for name,start,length in [("a",0,3),("c",3,2)]:
            ff("-ss",start,"-i",a.video,"-t",length,"-vf",norm,"-an","-c:v","libx264","-pix_fmt","yuv420p",d/(name+".mp4"))
        ff("-loop","1","-i",d/"world.png","-vf","scale=480:800,zoompan=z='min(zoom+0.001,1.12)':d=72:s=480x800:fps=24,setsar=1","-t","3","-an","-c:v","libx264","-pix_fmt","yuv420p",d/"b.mp4")
        ff("-f","lavfi","-i","color=c=black:s=480x800:r=24","-vf","drawtext=text=WATITA:fontcolor=white:fontsize=56:x=(w-tw)/2:y=(h-th)/2","-t","2","-an","-c:v","libx264","-pix_fmt","yuv420p",d/"d.mp4")
        (d/"concat.txt").write_text("".join("file '"+n+".mp4'\n" for n in "abcd"),encoding="utf-8")
        ff("-f","concat","-safe","1","-i",d/"concat.txt","-c","copy",a.output)
    print(a.output)

if __name__=="__main__":
    main()

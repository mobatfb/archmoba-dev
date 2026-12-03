"""Choose a compatible device; actual torch CUDA availability is verified by worker."""
import shutil,subprocess

def choose(request="auto"):
    if request not in ("auto","cpu","cuda"):raise ValueError("Device must be auto, cpu, or cuda")
    if request=="cpu":return "cpu"
    if shutil.which("nvidia-smi"):
        try:
            p=subprocess.run(["nvidia-smi","--query-gpu=driver_version,memory.total","--format=csv,noheader,nounits"],
                             capture_output=True,text=True,timeout=10)
            if p.returncode==0:
                for line in p.stdout.splitlines():
                    driver,memory=line.split(",")
                    if int(driver.strip().split(".")[0])>=525 and int(memory.strip())>=4096:return "cuda"
        except (ValueError,OSError,subprocess.TimeoutExpired):pass
    if request=="cuda":raise RuntimeError("No compatible NVIDIA GPU/driver detected for the selected CUDA 12.1 wheels")
    return "cpu"

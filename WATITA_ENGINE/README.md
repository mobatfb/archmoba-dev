# WATITA ENGINE

Local Windows 11 MVP for GTX 1080 (Pascal), 8 GB VRAM, 16 GB RAM. One SD 1.5 image-to-image model, Python/OpenCV composition and FFmpeg. No claim of realistic generative motion: initial output uses an animated transformed still. Keep one GPU job at a time; CPU preparation can be parallelized later. Never commit credentials, user videos or model weights. Verify model commercial license before deployment.

Target output: 3s original + 3s transformed + 2s original + 2s brand. Preserve original audio where appropriate; use only licensed assets. Quality gates: duration, decode, dimensions, visual review for identity and flicker. Initial universe: Jurassic. Benchmark on actual hardware before promising latency. Hosting integration, persistent queue, automated quality scoring and APK integration are subsequent milestones.

Install Python 3.10/3.11, FFmpeg on PATH, and a Pascal-compatible PyTorch CUDA build (verify torch.cuda.is_available and sm_61 support). Use a virtual environment. Model weights must be supplied locally. Do not expose a local unauthenticated server to the internet.

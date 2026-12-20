param([Parameter(Mandatory=$true)][string]$Video,[Parameter(Mandatory=$true)][string]$Model,[string]$Output="output/watita.mp4")
$ErrorActionPreference="Stop"
Set-Location $PSScriptRoot
if (!(Test-Path ".venv/Scripts/python.exe")) { throw "Create .venv and install compatible PyTorch and requirements.txt first." }
& .venv/Scripts/python.exe engine.py $Video $Output --model $Model
exit $LASTEXITCODE

<#
.SYNOPSIS
    Tai mo hinh multilingual-e5-small (ONNX int8, 384 chieu) + tokenizer.json
    cho he thong Local RAG cua LingoPrep (toi uu cho may 8 GB RAM).
.EXAMPLE
    powershell -ExecutionPolicy Bypass -File scripts/download-e5-onnx.ps1
#>

$ErrorActionPreference = "Stop"

$TargetDir = Join-Path (Get-Location) "data\models\multilingual-e5-small-int8"
New-Item -ItemType Directory -Force -Path $TargetDir | Out-Null

$ModelUrl = "https://huggingface.co/Xenova/multilingual-e5-small/resolve/main/onnx/model_quantized.onnx"
$TokenizerUrl = "https://huggingface.co/Xenova/multilingual-e5-small/resolve/main/tokenizer.json"

$ModelPath = Join-Path $TargetDir "model_quantized.onnx"
$TokenizerPath = Join-Path $TargetDir "tokenizer.json"

Write-Host "==> Thu muc dich: $TargetDir" -ForegroundColor Cyan

if (-not (Test-Path $TokenizerPath)) {
    Write-Host "==> Dang tai tokenizer.json..." -ForegroundColor Yellow
    Invoke-WebRequest -Uri $TokenizerUrl -OutFile $TokenizerPath -UseBasicParsing
} else {
    Write-Host "==> Da co tokenizer.json, bo qua." -ForegroundColor Green
}

if (-not (Test-Path $ModelPath)) {
    Write-Host "==> Dang tai model_quantized.onnx (~118 MB, int8)..." -ForegroundColor Yellow
    Invoke-WebRequest -Uri $ModelUrl -OutFile $ModelPath -UseBasicParsing
} else {
    Write-Host "==> Da co model_quantized.onnx, bo qua." -ForegroundColor Green
}

Write-Host ""
Write-Host "Hoan tat! Khoi dong lai ung dung Spring Boot de kich hoat RAG ONNX E5." -ForegroundColor Green
Write-Host "Kiem tra trang thai tai: http://localhost:8080/api/rag/status" -ForegroundColor Cyan

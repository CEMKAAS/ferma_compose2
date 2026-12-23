param([Parameter(Mandatory=$true)][ValidateSet('0.6','1.7')][string]$Size)
$ErrorActionPreference = 'Stop'
$env:PATH=(Resolve-Path .llama-stage2/toolchain/llvm-mingw-20261117-ucrt-x86_64/bin).Path+';'+$env:PATH
$evidence='docs/assistant/stage2/evidence'
$f16=".llama-stage2/models/qwen3-${Size}b-f16.gguf"
$q4=".llama-stage2/models/qwen3-${Size}b-q4_k_m.gguf"
foreach ($tool in '.llama-stage2/venv/Scripts/python.exe', '.llama-stage2/llama.cpp/convert_hf_to_gguf.py', '.llama-stage2/host/bin/llama-quantize.exe', '.llama-stage2/host/bin/llama-cli.exe', 'docs/assistant/stage2/verify_gguf.py') {
    if (!(Test-Path -LiteralPath $tool -PathType Leaf)) { throw "Required tool missing: $tool" }
}
# Windows PowerShell считает stderr ошибкой; результат native-команд определяет exit code.
$ErrorActionPreference = 'Continue'
$LASTEXITCODE = $null
& .llama-stage2/venv/Scripts/python.exe .llama-stage2/llama.cpp/convert_hf_to_gguf.py ".llama-stage2/models/Qwen3-${Size}B" --outfile $f16 --outtype f16 *> "$evidence/convert-${Size}b-2026-11-29.log"
if ($null -eq $LASTEXITCODE) { exit 1 }
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
$LASTEXITCODE = $null
& .llama-stage2/host/bin/llama-quantize.exe $f16 $q4 Q4_K_M 4 *> "$evidence/quantize-${Size}b-2026-11-29.log"
if ($null -eq $LASTEXITCODE) { exit 1 }
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
$LASTEXITCODE = $null
& .llama-stage2/venv/Scripts/python.exe docs/assistant/stage2/verify_gguf.py --size $Size --report "$evidence/gguf-${Size}b-2026-11-29.json" *> "$evidence/gguf-${Size}b-2026-11-29.log"
if ($null -eq $LASTEXITCODE) { exit 1 }
exit $LASTEXITCODE

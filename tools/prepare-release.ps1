param(
    [Parameter(Mandatory)][ValidatePattern('^[a-fA-F0-9]{64}$')][string]$Signer,
    [switch]$Draft,
    [ValidatePattern('^v[0-9][A-Za-z0-9._-]*$')][string]$Tag,
    [string]$Notes
)
$ErrorActionPreference = 'Stop'
function Invoke-CheckedCommand {
    param([string]$Program, [string[]]$Arguments)
    & $Program @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Program failed with exit code $LASTEXITCODE" }
}
Push-Location "$PSScriptRoot/.."
try {
    if (Invoke-CheckedCommand git @('status','--porcelain')) { throw 'Use a clean checkout.' }
    $repo = 'MentallyQuill/OpenGenesis'
    if ($Draft) {
        if (!$Tag -or !$Notes -or !(Test-Path -LiteralPath $Notes -PathType Leaf)) { throw 'Supply a tag and reviewed notes file.' }
        $head = Invoke-CheckedCommand git @('rev-parse','HEAD')
        $remote = Invoke-CheckedCommand gh @('api',"repos/$repo/commits/$Tag",'--jq','.sha')
        if ($remote -ne $head) { throw 'GitHub revision differs from HEAD.' }
    }
    Invoke-CheckedCommand .\gradlew.bat @('--no-daemon','-Powner',':owner:clean',':core:test',':owner:verifyAdapter',':owner:testReleaseUnitTest',':owner:lintRelease',':owner:assembleRelease')
    Invoke-CheckedCommand python @('tools/check_owner_manifest.py','release')
    $apk = 'owner/build/outputs/apk/release/owner-release.apk'
    $report = Invoke-CheckedCommand "$env:ANDROID_HOME/build-tools/35.0.0/apksigner.bat" @('verify','--verbose','--print-certs',$apk)
    $digests = @($report | Select-String '^Signer #[0-9]+ certificate SHA-256 digest: (\w+)$')
    if ($digests.Count -ne 1 -or $digests[0].Matches[0].Groups[1].Value -ne $Signer) { throw 'Unexpected signing certificate.' }
    $hash = (Get-FileHash -Algorithm SHA256 $apk).Hash.ToLowerInvariant()
    "$hash  owner-release.apk" | Set-Content -Encoding ascii "$apk.sha256"
    Write-Output "$apk SHA-256 $hash"
    if ($Draft) {
        Invoke-CheckedCommand gh @('release','create',$Tag,$apk,"$apk.sha256",'--repo',$repo,'--draft','--verify-tag','--title',"OpenGenesis $Tag",'--notes-file',$Notes)
    }
} finally { Pop-Location }

param(
    [Parameter(Mandatory)][ValidatePattern('^[a-fA-F0-9]{64}$')][string]$Signer,
    [switch]$Draft,
    [ValidatePattern('^v[0-9][A-Za-z0-9._-]*$')][string]$Tag,
    [string]$Notes,
    [ValidatePattern('^[a-fA-F0-9]{64}$')][string]$ReviewedSha256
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
        if (!$Tag -or !$Notes -or !$ReviewedSha256 -or !(Test-Path -LiteralPath $Notes -PathType Leaf)) { throw 'Supply a tag, reviewed APK digest and reviewed notes file.' }
        $head = Invoke-CheckedCommand git @('rev-parse','HEAD')
        $remote = Invoke-CheckedCommand gh @('api',"repos/$repo/commits/$Tag",'--jq','.sha')
        if ($remote -ne $head) { throw 'GitHub revision differs from HEAD.' }
    } else {
        Invoke-CheckedCommand .\gradlew.bat @('--no-daemon','-Powner',':owner:clean',':core:test',':owner:verifyAdapter',':owner:testReleaseUnitTest',':owner:lintRelease',':owner:assembleRelease')
        Invoke-CheckedCommand python @('tools/check_owner_manifest.py','release')
    }
    $dir = 'owner/build/outputs/apk/release'
    $metadata = Get-Content -Raw -LiteralPath "$dir/output-metadata.json" | ConvertFrom-Json
    $element = $metadata.elements[0]
    if ($metadata.applicationId -ne 'org.opengenesis.owner' -or $metadata.variantName -ne 'release' -or
        $metadata.elements.Count -ne 1 -or $element.outputFile -ne 'owner-release.apk' -or
        $element.versionName -cnotmatch '^\d+\.\d+\.\d+(-(alpha|beta|rc)\.[1-9]\d*)?$') { throw 'Unexpected owner release metadata.' }
    $version = $element.versionName
    $filename = "OpenGenesis-$version.apk"
    $apk = "$dir/$filename"
    if ($Draft) {
        if ($Tag -cne "v$version") { throw 'Tag differs from the reviewed APK version.' }
        if ((Get-Content -Raw "$apk.commit").Trim() -ne $head) { throw 'Candidate built from another commit.' }
    } else {
        Copy-Item -LiteralPath "$dir/owner-release.apk" -Destination $apk
        Invoke-CheckedCommand git @('rev-parse','HEAD') | Set-Content -Encoding ascii "$apk.commit"
    }
    Invoke-CheckedCommand python @('tools/check_owner_apk.py',$apk)
    $report = Invoke-CheckedCommand "$env:ANDROID_HOME/build-tools/35.0.0/apksigner.bat" @('verify','--verbose','--print-certs',$apk)
    $digests = @($report | Select-String '^Signer #[0-9]+ certificate SHA-256 digest: (\w+)$')
    if ($digests.Count -ne 1 -or $digests[0].Matches[0].Groups[1].Value -ne $Signer) { throw 'Unexpected signing certificate.' }
    $hash = (Get-FileHash -Algorithm SHA256 $apk).Hash.ToLowerInvariant()
    if ($Draft -and $hash -ne $ReviewedSha256) { throw 'APK differs from the reviewed artifact.' }
    "$hash  $filename" | Set-Content -Encoding ascii "$apk.sha256"
    Write-Output "$apk SHA-256 $hash"
    if ($Draft) {
        $releaseArgs = @('release','create',$Tag,$apk,"$apk.sha256",'--repo',$repo,'--draft','--verify-tag','--title',"OpenGenesis $Tag",'--notes-file',$Notes)
        if ($version.Contains('-')) { $releaseArgs += @('--prerelease','--latest=false') }
        Invoke-CheckedCommand gh $releaseArgs
    }
} finally { Pop-Location }

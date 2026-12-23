param(
    [Parameter(Mandatory=$true)][string]$Ndk,
    [Parameter(Mandatory=$true)][string]$SourceZip,
    [Parameter(Mandatory=$true)][string]$Aar,
    [string]$PatchTool = 'C:/Program Files/Git/usr/bin/patch.exe'
)
$ErrorActionPreference = 'Stop'
$Ndk = (Resolve-Path -LiteralPath $Ndk).Path
$SourceZip = (Resolve-Path -LiteralPath $SourceZip).Path
$Aar = (Resolve-Path -LiteralPath $Aar).Path
if ((Get-FileHash -LiteralPath $SourceZip).Hash -ne '84EA3FED61CA23A5B54BD25DE13430DAF677634B1818055D24E375941C55FB4C') {throw 'Unexpected source archive'}
if ((Get-FileHash -LiteralPath $Aar).Hash -ne '4F1295A6C6B5E8590FB7DDE3C60F30A94166DB45C2D07EFA63C85D5DA8BFFF17') {throw 'Unexpected AAR'}
$project = Split-Path -Parent $PSScriptRoot
$work = Join-Path $project ('app/build/ndk-' + [Guid]::NewGuid().ToString('N').Substring(0,8))
New-Item -ItemType Directory -Path $work | Out-Null
Push-Location $work
try {
    tar.exe -xf $SourceZip --strip-components=4 'UVCAndroid-1.0.13/libuvccamera/src/main/jni'
    if ($LASTEXITCODE) {throw 'Source extraction failed'}
    tar.exe -xf $Aar 'jni/*/*.so'
    if ($LASTEXITCODE) {throw 'AAR extraction failed'}
    foreach ($abi in @('arm64-v8a','armeabi-v7a','x86','x86_64')) {
        New-Item -Type Directory -Path "jni/prebuilt/$abi" -Force | Out-Null
        Copy-Item -Path "jni/$abi/*.so" -Destination "jni/prebuilt/$abi"
    }
    Copy-Item -Path "$PSScriptRoot/pc_stats.*", "$PSScriptRoot/Android.mk" -Destination jni
    & $PatchTool -d jni -p1 --batch --forward -i "$PSScriptRoot/uvc.patch"
    if ($LASTEXITCODE) {throw 'Native patch failed'}
    $ErrorActionPreference = 'Continue'
    & "$Ndk/ndk-build.cmd" -j6 'APP_PLATFORM=android-23' 'APP_STL=c++_static' 'APP_CPPFLAGS=-std=c++14' 'APP_SUPPORT_FLEXIBLE_PAGE_SIZES=true'
    $ErrorActionPreference = 'Stop'
    if ($LASTEXITCODE) {throw 'NDK build failed'}
    New-Item -ItemType Directory aar | Out-Null
    tar.exe -xf $Aar -C aar
    if ($LASTEXITCODE) {throw 'AAR extraction failed'}
    foreach ($abi in @('arm64-v8a','armeabi-v7a','x86','x86_64')) {
        foreach ($lib in @('libuvc.so','libUVCCamera.so')) {
            Copy-Item -LiteralPath "libs/$abi/$lib" -Destination "aar/jni/$abi/$lib" -Force
        }
    }
    & "$env:JAVA_HOME/bin/jar.exe" --create --no-manifest --file viewer.aar -C aar .
    if ($LASTEXITCODE) {throw 'AAR packaging failed'}
    New-Item -Type Directory -Path "$project/app/libs" -Force | Out-Null
    Copy-Item -LiteralPath viewer.aar -Destination "$project/app/libs/uvcandroid-1.0.13-diag.aar" -Force
} finally { Pop-Location }

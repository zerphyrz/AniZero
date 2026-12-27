<#
.SYNOPSIS
    Turns a phone into an anime vault: installs AniZero and ZeroTorrent, removes what isn't needed
    and turns off everything but the Wi-Fi. See README.md in this folder.
.EXAMPLE
    .\setup.ps1 -Apk AniZero.apk,ZeroTorrent.apk -DryRun
    Only shows what would be done.
.EXAMPLE
    .\setup.ps1 -Apk AniZero.apk,ZeroTorrent.apk -Stock
    For OPPO's own system (ColorOS), if the phone wasn't unlocked.
.EXAMPLE
    .\setup.ps1 -Undo
    Brings back the system apps that were removed.
#>
[CmdletBinding()]
param(
    [string[]]$Apk = @(),
    # Also removes the apps of ColorOS
    [switch]$Stock,
    # Keeps the Play Store and the Google Play services
    [switch]$KeepGoogle,
    # Shows what would be done without changing anything
    [switch]$DryRun,
    [switch]$Undo,
    [string]$Adb = 'adb',
    [string]$Log = (Join-Path $PSScriptRoot 'removed-apps.txt')
)

$ErrorActionPreference = 'Stop'

$AniZero = 'app.anizero'
$ZeroTorrent = 'org.proninyaroslav.libretorrent'

# Never removed, also when they aren't part of the system. Extensions are apps of their own.
$Keep = @(
    "^$([regex]::Escape($AniZero))",
    "^$([regex]::Escape($ZeroTorrent))",
    '^eu\.kanade\.tachiyomi\.(anime)?extension\.',
    '^com\.topjohnwu\.magisk$',
    '^moe\.shizuku\.'
)

$CommonApps = @(
    # LineageOS and plain Android
    'com.android.browser', 'com.android.calculator2', 'com.android.calendar', 'com.android.camera2',
    'com.android.contacts', 'com.android.deskclock', 'com.android.dialer', 'com.android.dreams.basic',
    'com.android.dreams.phototable', 'com.android.egg', 'com.android.email', 'com.android.gallery3d',
    'com.android.messaging', 'com.android.music', 'com.android.printspooler', 'com.android.stk',
    'com.android.wallpaper.livepicker', 'org.lineageos.aperture', 'org.lineageos.audiofx',
    'org.lineageos.eleven', 'org.lineageos.etar', 'org.lineageos.glimpse', 'org.lineageos.jelly',
    'org.lineageos.recorder', 'org.lineageos.twelve'
)

$GoogleApps = @(
    'com.android.chrome', 'com.google.android.apps.docs', 'com.google.android.apps.googleassistant',
    'com.google.android.apps.maps', 'com.google.android.apps.photos', 'com.google.android.apps.subscriptions.red',
    'com.google.android.apps.tachyon', 'com.google.android.apps.wellbeing', 'com.google.android.apps.youtube.music',
    'com.google.android.calendar', 'com.google.android.gm', 'com.google.android.googlequicksearchbox',
    'com.google.android.projection.gearhead', 'com.google.android.videos', 'com.google.android.youtube',
    'com.google.android.feedback', 'com.google.android.apps.messaging', 'com.google.ar.core', 'com.google.ar.lens'
)

$GoogleServices = @('com.android.vending', 'com.google.android.gms')

# All of them are "Recommended" to remove in the list of Universal Android Debloater
$ColorOsApps = @(
    'com.coloros.avastofferwall', 'com.coloros.backuprestore', 'com.coloros.backuprestore.remoteservice',
    'com.coloros.calculator', 'com.coloros.childrenspace', 'com.coloros.cloud', 'com.coloros.codebook',
    'com.coloros.colordirectservice', 'com.coloros.directui', 'com.coloros.feedback', 'com.coloros.findmyphone',
    'com.coloros.floatassistant', 'com.coloros.focusmode', 'com.coloros.gamespace', 'com.coloros.gamespaceui',
    'com.coloros.healthcheck', 'com.coloros.healthservice', 'com.coloros.karaoke', 'com.coloros.logkit',
    'com.coloros.ocrscanner', 'com.coloros.ocrservice', 'com.coloros.onekeylockscreen', 'com.coloros.operationManual',
    'com.coloros.operationtips', 'com.coloros.oppomultiapp', 'com.coloros.phonemanager',
    'com.coloros.phonenoareainquire', 'com.coloros.sceneservice', 'com.coloros.sharescreen',
    'com.coloros.smartdrive', 'com.coloros.smartsidebar', 'com.coloros.speechassist', 'com.coloros.translate',
    'com.coloros.translate.engine', 'com.coloros.video', 'com.coloros.wallet', 'com.coloros.wifisecuredetect',
    'com.heytap.browser', 'com.heytap.cloud', 'com.heytap.habit.analysis', 'com.heytap.market', 'com.heytap.mcs',
    'com.heytap.music', 'com.heytap.pictorial', 'com.heytap.quicksearchbox', 'com.heytap.speechassist',
    'com.heytap.themestore', 'com.heytap.yoli', 'com.mediatek.mdmconfig', 'com.mediatek.mtklogger',
    'com.mediatek.mtklogger.proxy', 'com.nearme.atlas', 'com.nearme.browser', 'com.nearme.deamon',
    'com.nearme.gamecenter', 'com.nearme.instant.platform', 'com.nearme.statistics.rom', 'com.nearme.themestore',
    'com.oplus.crashbox', 'com.oplus.games', 'com.oplus.logkit', 'com.oplus.pay', 'com.oplus.statistics.rom',
    'com.oplus.themestore', 'com.oppo.criticallog', 'com.oppo.logkit', 'com.oppo.logkitservice', 'com.oppo.market',
    'com.oppo.music', 'com.oppo.operationManual', 'com.oppo.oppopowermonitor', 'com.oppo.ovoicemanager',
    'com.oppo.qualityprotect', 'com.oppo.quicksearchbox', 'com.oppo.usageDump',
    # Not from OPPO, but installed with its system
    'com.facebook.appmanager', 'com.facebook.services', 'com.facebook.system', 'com.facebook.katana',
    'com.netflix.mediaclient', 'com.netflix.partner.activation'
)

$Settings = @(
    @('Turn off all radios', 'cmd connectivity airplane-mode enable'),
    @('Turn the Wi-Fi back on', 'svc wifi enable'),
    @('Turn off Bluetooth', 'svc bluetooth disable'),
    @('Turn off the location', 'settings put secure location_mode 0'),
    @('No Wi-Fi scans in the background', 'settings put global wifi_scan_always_enabled 0'),
    @('No Bluetooth scans in the background', 'settings put global ble_scan_always_enabled 0'),
    @('Turn off animations (1/3)', 'settings put global window_animation_scale 0'),
    @('Turn off animations (2/3)', 'settings put global transition_animation_scale 0'),
    @('Turn off animations (3/3)', 'settings put global animator_duration_scale 0'),
    @('Turn the screen off after 30 seconds', 'settings put system screen_off_timeout 30000')
)

function Invoke-Adb {
    param([string[]]$Arguments)
    # What adb writes to its error output isn't always an error
    $ErrorActionPreference = 'Continue'
    $output = & $Adb @Arguments 2>&1 | ForEach-Object { "$_" }
    [pscustomobject]@{ Ok = ($LASTEXITCODE -eq 0); Text = (@($output) -join "`n").Trim() }
}

function Invoke-Change {
    param([string]$Title, [string[]]$Arguments, [string]$Expect = '')
    if ($DryRun) {
        Write-Host "  [dry run] ${Title}: adb $($Arguments -join ' ')"
        return $true
    }
    $result = Invoke-Adb $Arguments
    # Some commands say that they failed without an error code
    $ok = $result.Ok -and $result.Text -notmatch 'Exception|Failure|Unknown command' -and $result.Text -match $Expect
    if ($ok) {
        Write-Host "  OK      $Title" -ForegroundColor Green
    } else {
        Write-Host "  FAILED  $Title" -ForegroundColor Yellow
        if ($result.Text) { Write-Host "          $(($result.Text -split "`n")[0])" }
        $script:Failures++
    }
    return $ok
}

function Get-Packages {
    param([string[]]$Options = @())
    $result = Invoke-Adb (@('shell', 'pm', 'list', 'packages', '--user', '0') + $Options)
    if (-not $result.Ok) { throw "The apps couldn't be listed: $($result.Text)" }
    return @($result.Text -split "`n" | ForEach-Object { $_.Trim() -replace '^package:', '' } | Where-Object { $_ })
}

function Confirm-Step {
    param([string]$Question)
    if ($DryRun) { return $true }
    return (Read-Host "$Question Type 'yes' to continue") -eq 'yes'
}

$script:Failures = 0

if (-not (Get-Command $Adb -ErrorAction SilentlyContinue)) {
    throw 'adb was not found. Install the platform-tools and open a new window, or use -Adb C:\path\to\adb.exe'
}
$devices = @((Invoke-Adb @('devices')).Text -split "`n" | Select-Object -Skip 1 | Where-Object { $_ -match '\S+\s+\S+' })
$ready = @($devices | Where-Object { $_ -match '\sdevice$' })
if ($devices -match 'unauthorized') { throw 'Allow USB debugging on the screen of the phone, then start this again.' }
if ($ready.Count -ne 1) { throw "Connect exactly one phone with USB debugging on, found $($ready.Count)." }

$model = (Invoke-Adb @('shell', 'getprop', 'ro.product.model')).Text
$android = (Invoke-Adb @('shell', 'getprop', 'ro.build.version.release')).Text
$build = (Invoke-Adb @('shell', 'getprop', 'ro.build.display.id')).Text
Write-Host "Phone:   $model"
Write-Host "Android: $android ($build)"

if ($Undo) {
    if (-not (Test-Path $Log)) { throw "There is no list of removed apps at $Log" }
    Get-Content $Log | Where-Object { $_ } | Select-Object -Unique | ForEach-Object {
        [void](Invoke-Change "Bring back $_" @('shell', 'cmd', 'package', 'install-existing', '--user', '0', $_))
    }
    Write-Host "`nSettings aren't changed back. Turn off airplane mode on the phone if you need it."
    exit [int]($script:Failures -gt 0)
}

foreach ($file in $Apk) {
    if (-not (Test-Path $file -PathType Leaf)) { throw "There is no file $file" }
}

$candidates = $CommonApps + $GoogleApps
if ($Stock) { $candidates += $ColorOsApps }
if (-not $KeepGoogle) { $candidates += $GoogleServices }
$installed = Get-Packages
$system = @($candidates | Where-Object { $installed -contains $_ } | Sort-Object -Unique)

$keyboard = ((Invoke-Adb @('shell', 'settings', 'get', 'secure', 'default_input_method')).Text -split '/')[0]
$own = @(Get-Packages @('-3') | Where-Object {
        $name = $_
        $name -ne $keyboard -and $system -notcontains $name -and -not ($Keep | Where-Object { $name -match $_ })
    } | Sort-Object)

Write-Host "`nThis will:"
if ($Apk) { Write-Host "- install $($Apk -join ', ')" }
Write-Host '- turn on airplane mode with only the Wi-Fi, and turn off location, scans and animations'
Write-Host "- remove $($system.Count) system apps, they can be brought back with -Undo"
$system | ForEach-Object { Write-Host "    $_" }
if (-not (Confirm-Step 'Go on?')) { Write-Host 'Nothing was changed.'; exit 0 }

if ($Apk) {
    Write-Host "`nInstalling"
    foreach ($file in $Apk) {
        [void](Invoke-Change "Install $file" @('install', '-r', $file) 'Success')
    }
}

Write-Host "`nLetting them run in the background"
$installed = if ($DryRun) { $AniZero, $ZeroTorrent } else { Get-Packages }
foreach ($name in $AniZero, $ZeroTorrent) {
    if ($installed -notcontains $name) {
        Write-Host "  $name isn't installed, skipped" -ForegroundColor Yellow
        continue
    }
    [void](Invoke-Change "No battery limits for $name" @('shell', 'dumpsys', 'deviceidle', 'whitelist', "+$name"))
}

Write-Host "`nSettings"
foreach ($setting in $Settings) {
    [void](Invoke-Change $setting[0] (@('shell') + ($setting[1] -split ' ')))
}

Write-Host "`nRemoving system apps"
foreach ($name in $system) {
    $removed = Invoke-Change $name @('shell', 'pm', 'uninstall', '-k', '--user', '0', $name) 'Success'
    if ($removed -and -not $DryRun) { Add-Content -Path $Log -Value $name }
}

if ($own) {
    Write-Host "`nThese apps were installed by you. Removing them deletes their data, -Undo can't bring it back:"
    $own | ForEach-Object { Write-Host "    $_" }
    if (Confirm-Step 'Remove them too?') {
        foreach ($name in $own) {
            [void](Invoke-Change $name @('uninstall', $name) 'Success')
        }
    }
}

if ($DryRun) {
    Write-Host "`nNothing was changed. Run it without -DryRun to do this."
} elseif ($script:Failures) {
    Write-Host "`nDone, but $($script:Failures) step(s) failed. See README.md for the usual reasons." -ForegroundColor Yellow
} else {
    Write-Host "`nDone. Restart the phone, then follow 'Finish on the phone' in README.md." -ForegroundColor Green
}
exit [int]($script:Failures -gt 0)

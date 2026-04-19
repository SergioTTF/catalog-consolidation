[CmdletBinding()]
param(
    [string[]]$Paths
)

Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

function Get-StagedPaths {
    param(
        [string[]]$ProvidedPaths
    )

    if ($ProvidedPaths -and $ProvidedPaths.Count -gt 0) {
        return $ProvidedPaths
    }

    $gitCommand = Get-Command git -ErrorAction SilentlyContinue
    if (-not $gitCommand) {
        throw "git is required when no explicit -Paths are provided."
    }

    return @(git diff --cached --name-only --diff-filter=ACMR)
}

function Normalize-PathForMatch {
    param(
        [string]$Path
    )

    return ($Path -replace "\\", "/").Trim()
}

function Get-BlockReason {
    param(
        [string]$NormalizedPath
    )

    if ($NormalizedPath -eq "catalog.db") {
        return "catalog.db is a fixture database and should not be committed."
    }

    if ($NormalizedPath -eq ".claude/settings.local.json") {
        return ".claude/settings.local.json is a local-only Claude settings file."
    }

    if ($NormalizedPath.StartsWith("target/")) {
        return "target/ contains local build output."
    }

    if ($NormalizedPath.StartsWith(".idea/")) {
        return ".idea/ contains local IDE state."
    }

    if ($NormalizedPath.StartsWith(".vscode/")) {
        return ".vscode/ contains local editor state."
    }

    if ($NormalizedPath -like "*.local.db") {
        return "Local database copies should stay out of commits."
    }

    if ($NormalizedPath -like "*.tmp.db") {
        return "Temporary database copies should stay out of commits."
    }

    return $null
}

$stagedPaths = Get-StagedPaths -ProvidedPaths $Paths
$blocked = @()

foreach ($path in $stagedPaths) {
    if ([string]::IsNullOrWhiteSpace($path)) {
        continue
    }

    $normalizedPath = Normalize-PathForMatch -Path $path
    $reason = Get-BlockReason -NormalizedPath $normalizedPath

    if ($reason) {
        $blocked += [pscustomobject]@{
            Path = $normalizedPath
            Reason = $reason
        }
    }
}

if ($blocked.Count -gt 0) {
    Write-Host "Commit blocked by repo safeguard:" -ForegroundColor Red
    foreach ($entry in $blocked) {
        Write-Host (" - {0}: {1}" -f $entry.Path, $entry.Reason) -ForegroundColor Red
    }

    Write-Host ""
    Write-Host "Use a local database copy such as catalog.local.db for importer runs, and keep local artifacts out of commits." -ForegroundColor Yellow
    exit 1
}

exit 0

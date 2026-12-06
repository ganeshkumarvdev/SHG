param(
    [switch]$Rebuild,
    [switch]$NoScanner
)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
Push-Location $projectRoot
try {
    $env:SHG_LOCAL_DIR = Join-Path $projectRoot '.local/local-testing'
    $env:SHG_IMAGE_TAG = 'local-testing'
    $env:SHG_BOOTSTRAP_LOGIN = 'local-admin'
    $env:SHG_HTTPS_PORT = '8443'
    $env:SHG_EVIDENCE_SCANNER_HOST = if ($NoScanner) { '' } else { 'clamav' }
    $composeArgs = @('compose', '-p', 'shg-local-testing', '-f', 'compose.yml', '-f', 'compose.frontend.yml')

    function Run-Docker {
        param([string[]]$DockerArguments)
        $savedErrorPreference = $ErrorActionPreference
        try {
            # Windows PowerShell treats normal Docker progress on stderr as error records.
            $ErrorActionPreference = 'Continue'
            & docker @DockerArguments 2>&1 | ForEach-Object { Write-Output $_.ToString() }
            $dockerExitCode = $LASTEXITCODE
        } finally { $ErrorActionPreference = $savedErrorPreference }
        if ($dockerExitCode -ne 0) { throw 'Docker command failed; existing local data was retained.' }
    }

    & python ops/prepare_local.py --directory $env:SHG_LOCAL_DIR
    if ($LASTEXITCODE -ne 0) { throw 'Local secret/certificate preparation failed.' }

    if ($Rebuild -or !(Test-Path 'backend/target/shg-backend-0.0.1-SNAPSHOT.jar')) {
        $java17Directory = Join-Path $env:ProgramFiles 'Java/jdk-17'
        if (Test-Path $java17Directory) {
            $env:JAVA_HOME = $java17Directory
            $env:PATH = "$java17Directory/bin;$env:PATH"
        }
        Push-Location backend
        try {
            & .\mvnw.cmd -B -ntp -DskipTests package
            if ($LASTEXITCODE -ne 0) { throw 'Backend packaging failed.' }
        } finally { Pop-Location }
    }
    if ($Rebuild -or !(Test-Path 'frontend/dist/namma-shg/browser/index.html')) {
        if (!(Test-Path 'frontend/node_modules')) {
            & npm.cmd ci --prefix frontend
            if ($LASTEXITCODE -ne 0) { throw 'Frontend dependency installation failed.' }
        }
        & npm.cmd run build --prefix frontend
        if ($LASTEXITCODE -ne 0) { throw 'Frontend build failed.' }
    }

    Run-Docker -DockerArguments ($composeArgs + @('build', 'backend'))
    Run-Docker -DockerArguments ($composeArgs + @('up', '-d', '--wait', 'nginx'))
    $userCount = & docker @composeArgs exec -T db psql -U postgres -d shg -At -c 'SELECT count(*) FROM users'
    if ($LASTEXITCODE -ne 0) { throw 'Could not check the local account store.' }
    if ($userCount.Trim() -eq '0') {
        # This project is explicitly isolated for local testing. Never reset an existing account store.
        $permissionSource = Get-Content 'backend/src/main/java/org/shg/authorization/domain/Permission.java' -Raw
        $permissionBlock = [regex]::Match($permissionSource, '(?s)public enum Permission\s*\{([^}]*)\}').Groups[1].Value
        $permissions = (($permissionBlock -split ',') | ForEach-Object { $_.Trim() } | Where-Object { $_ -match '^[A-Z][A-Z_]+$' }) -join ','
        if (!$permissions) { throw 'Could not resolve the explicit local test administrator permissions.' }
        Run-Docker -DockerArguments ($composeArgs + @('--profile', 'bootstrap', 'run', '--rm', '--no-deps', 'bootstrap', '--spring.main.web-application-type=none', '--shg.bootstrap.enabled=true', "--shg.bootstrap.additional-permissions=$permissions"))
        Write-Output 'Created local-admin for this local-only testing database. First login requires a password change.'
        Write-Output 'Read the temporary password locally: Get-Content .local/local-testing/bootstrap_password'
    } else {
        Write-Output 'Existing local accounts and records retained. Use your saved password.'
    }
    if (!$NoScanner) {
        Run-Docker -DockerArguments ($composeArgs + @('--profile', 'evidence', 'up', '-d', 'clamav'))
        Write-Output 'The receipt scanner may need time to download signatures before scans succeed.'
    }
    Write-Output 'Open https://localhost:8443. This local certificate is self-signed.'
    Write-Output 'Database and uploaded receipts persist in the shg-local-testing Docker volumes.'
} finally { Pop-Location }

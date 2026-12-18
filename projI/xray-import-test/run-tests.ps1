<#
    Tests of import-to-xray.ps1 against an imitation of Xray and Jira (mock_xray.py), with the
    synthetic features of ./features. Nothing reaches the real Xray or Jira.
    Needs Python 3 and curl. Runs in Windows PowerShell 5.1 and PowerShell 7 (CI).
        powershell -ExecutionPolicy Bypass -File projI/xray-import-test/run-tests.ps1
        pwsh projI/xray-import-test/run-tests.ps1
#>
$ErrorActionPreference = "Stop"
$here = $PSScriptRoot
$script = Join-Path (Split-Path $here) "import-to-xray.ps1"
$features = Join-Path $here "features"
$shell = (Get-Process -Id $PID).Path
# o primeiro que corre mesmo (no Windows, "python3" pode ser so o atalho da Microsoft Store)
$python = @("python3", "python") | Where-Object {
    $cmd = Get-Command $_ -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $cmd) { return $false }
    try { $null = & $cmd.Source -c "import sys; sys.exit(0 if sys.version_info >= (3, 8) else 1)" 2>$null; $LASTEXITCODE -eq 0 } catch { $false }
} | Select-Object -First 1
if (-not $python) { throw "Preciso de Python 3 (python3 ou python)." }

$work = Join-Path ([System.IO.Path]::GetTempPath()) ("xray-import-test-" + [guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory $work | Out-Null
$report = Join-Path $work "cucumber.json"
& $python (Join-Path $here "mock_xray.py") report $features $report
if ($LASTEXITCODE -ne 0) { throw "Nao consegui gerar o cucumber.json de teste." }

$port = Get-Random -Minimum 20000 -Maximum 40000
$base = "http://127.0.0.1:$port"
$serverArgs = @{ FilePath = (Get-Command $python).Source; ArgumentList = @((Join-Path $here "mock_xray.py"), "serve", $port); PassThru = $true }
# -WindowStyle so existe no Windows (no pwsh do Linux do CI da erro)
if ($PSVersionTable.PSEdition -eq "Desktop" -or $IsWindows) { $serverArgs.WindowStyle = "Hidden" }
$server = Start-Process @serverArgs
$secret = "segredo-de-teste-que-nao-pode-aparecer"

$initialState = @{
    tests         = @(
        @{ key = "SCRUM-11"; summary = "Existing one"; stories = @("SCRUM-901"); preconditions = @("PRE-1") },
        @{ key = "SCRUM-12"; summary = "Existing two"; stories = @("SCRUM-901"); preconditions = @("PRE-1") },
        @{ key = "SCRUM-13"; summary = "Kept"; stories = @("SCRUM-903"); preconditions = @() },
        @{ key = "SCRUM-14"; summary = "Old renamed name"; stories = @("SCRUM-903"); preconditions = @() },
        @{ key = "SCRUM-15"; summary = "Has test"; stories = @("SCRUM-904"); preconditions = @("PRE-7") },
        @{ key = "SCRUM-16"; summary = "Has test too"; stories = @("SCRUM-904"); preconditions = @("PRE-8") }
    )
    preconditions = @("PRE-1", "PRE-7", "PRE-8")
}

$failures = 0
function Check([bool]$Condition, [string]$Message) {
    if ($Condition) { Write-Host "  ok   $Message" } else { Write-Host "  FAIL $Message" -ForegroundColor Red; $script:failures++ }
}

function Reset-Mock([string]$Mode = "ok") {
    $state = $initialState.Clone()
    $state.mode = $Mode
    Invoke-RestMethod -Method Post -Uri "$base/__reset" -ContentType "application/json" -Body ($state | ConvertTo-Json -Depth 10) | Out-Null
}

function Get-MockState { return Invoke-RestMethod -Uri "$base/__state" }

# Corre o script verdadeiro num processo novo, como o CI; devolve o output e o resumo do job
function Invoke-Import([string[]]$Extra) {
    $summaryFile = Join-Path $work ("summary-" + [guid]::NewGuid().ToString("N") + ".md")
    New-Item -ItemType File $summaryFile | Out-Null
    $env:GITHUB_STEP_SUMMARY = $summaryFile
    $env:GITHUB_ACTIONS = "true"
    $env:XRAY_CLIENT_ID = "id-de-teste"
    $env:XRAY_CLIENT_SECRET = $secret
    $env:JIRA_EMAIL = "tester@example.invalid"
    $env:JIRA_API_TOKEN = $secret
    $args = @("-NoProfile", "-ExecutionPolicy", "Bypass", "-File", $script, "-OnlyResults", "-CucumberJson", $report,
        "-FeaturesDir", $features, "-XrayBaseUrl", "$base/api/v2", "-JiraBaseUrl", $base, "-SummaryPrefix", "CI #1",
        "-VerifyDelaySeconds", "0") + $Extra
    # um erro do script (stderr) e um resultado a verificar, nao um erro destes testes (Windows PowerShell 5.1)
    $ErrorActionPreference = "Continue"
    $output = (& $shell @args 2>&1 | Out-String)
    # o pwsh parte as mensagens de erro longas em varias linhas ("    | ..."): juntas numa so, para as procurar
    $flat = $output -replace '\s*\r?\n\s*(\|\s*)?', ' '
    return [pscustomobject]@{ Output = $output; Flat = $flat; Exit = $LASTEXITCODE; Summary = [System.IO.File]::ReadAllText($summaryFile) }
}

function Get-ResultScenarios($State) {
    return @($State.result_imports[-1] | ForEach-Object { $_ } | ForEach-Object { $_.elements } | Where-Object { $_.type -ne "background" })
}

function Get-TestTag($Scenario) { return @($Scenario.tags | ForEach-Object { $_.name } | Where-Object { $_ -like "@TEST_*" }) }

try {
    for ($i = 0; $i -lt 50; $i++) {
        try { Invoke-RestMethod -Uri "$base/__state" | Out-Null; break } catch { Start-Sleep -Milliseconds 200 }
    }

    Write-Host "1. Dry-run: so lista o que criaria"
    Reset-Mock
    $r = Invoke-Import @("-CreateMissingTests", "-DryRun")
    $s = Get-MockState
    Check ($r.Exit -eq 0) "termina sem erro"
    Check (@($s.feature_imports).Count -eq 0 -and @($s.result_imports).Count -eq 0 -and @($s.sprint_moves).Count -eq 0) "nada e escrito no Xray nem no Jira"
    Check ($r.Output -match "Criaria 5 Tests") "anuncia 5 Tests (um Outline conta como um)"
    Check ($r.Output -match "old_with_bg.feature: 2 Tests: 'New plain', 'New outline for <kind>' \(Background = Pre-Condition PRE-1") "reutilizaria a Pre-Condition PRE-1"
    Check ($r.Output -match "bg_two_preconditions.feature: tem Background e os seus Tests tem 2 Pre-Conditions") "recusa a feature com 2 Pre-Conditions"
    Check ($r.Summary -match "Tests que seriam criados: 5" -and $r.Summary -match "Cenarios ligados aos seus Tests: 12") "resumo do dry-run"
    Check ($r.Output -match "Background de classpath:features/old_with_bg.feature: Pre-Conditions PRE-1 \(reutilizavel\)") "mostra a Pre-Condition de cada Background"
    Check ($r.Output -match "Background de classpath:features/bg_two_preconditions.feature: Pre-Conditions PRE-7, PRE-8 \(NAO reutilizavel") "mostra quando nao ha uma so Pre-Condition"

    Write-Host "2. Corrida a serio: cria so os Tests em falta e importa os resultados"
    Reset-Mock
    $r = Invoke-Import @("-CreateMissingTests")
    $s = Get-MockState
    Check ($r.Exit -eq 0) "termina sem erro"
    Check (@($s.feature_imports).Count -eq 3) "importa 3 copias de .feature ($(@($s.feature_imports).Count))"
    $withBg = @($s.feature_imports | Where-Object { $_ -match "Old feature with a Background" })[0]
    Check ($withBg -match "#@PRECOND_PRE-1" -and $withBg -match "Given a shared setup") "a copia leva o Background a referir PRE-1"
    Check ($withBg -match "@SCRUM-901" -and $withBg -match "@BR2" -and $withBg -match "# AC3") "a copia mantem as tags da story, do cenario e o comentario"
    Check ($withBg -notmatch "Existing one" -and $withBg -notmatch "Existing two") "a copia nao leva cenarios que ja tem Test"
    Check ($withBg -match "\| bike \|") "a copia leva os Examples do Outline"
    Check (@($s.feature_imports | Where-Object { $_ -match "Missing here" }).Count -eq 0) "nao envia a feature recusada"
    Check (@($s.tests).Count -eq 11) "cria exatamente 5 Tests ($(@($s.tests).Count - 6))"
    Check (@($s.preconditions).Count -eq 3) "nao cria nenhuma Pre-Condition nova"
    $scen = Get-ResultScenarios $s
    Check ($scen.Count -eq 12) "importa 12 resultados ($($scen.Count))"
    Check (@($scen | Where-Object { (Get-TestTag $_).Count -ne 1 }).Count -eq 0) "cada resultado tem uma tag @TEST_"
    $outlineKeys = @($scen | Where-Object { $_.name -like "New outline for *" } | ForEach-Object { Get-TestTag $_ } | Sort-Object -Unique)
    Check (@($scen | Where-Object { $_.name -like "New outline for *" }).Count -eq 3 -and $outlineKeys.Count -eq 1) "as 3 linhas do Outline ligam ao mesmo Test"
    Check (@($scen | Where-Object { $_.name -eq "Missing here" }).Count -eq 0) "o cenario sem Test fica fora"
    Check ($r.Output -match "::warning::1 cenarios sem um Test unico") "avisa do cenario que ficou fora"
    Check (@($s.sprint_moves).Count -eq 1) "move a Test Execution para o sprint"
    Check ($r.Summary -match "Tests criados: \[SCRUM-" -and $r.Summary -match "Test Execution: \[SCRUM-999\]" -and $r.Summary -match "Sprint: Sprint de teste") "resumo: Tests criados, Test Execution e sprint"
    Check ($r.Summary -match "Cenarios ligados aos seus Tests: 12" -and $r.Summary -match "Missing here") "resumo: cenarios ligados e os que ficaram sem Test"
    Check ($r.Summary -match "SCRUM-14.*Old renamed name") "resumo: Test sem cenario (renomeado)"
    Check ($r.Output -match "Confirmado no Xray: SCRUM-999 tem os 10 Tests enviados" -and $r.Summary -match "Confirmado no Xray: 10 Tests") "confirma no Xray os 10 Tests enviados (12 resultados, um Outline de 3 linhas)"
    Check ($r.Output -notmatch [regex]::Escape($secret) -and $r.Summary -notmatch [regex]::Escape($secret)) "nenhum segredo nos logs nem no resumo"

    Write-Host "3. Segunda corrida: nao volta a criar nada"
    $before = @((Get-MockState).tests).Count
    $r = Invoke-Import @("-CreateMissingTests")
    $s = Get-MockState
    Check (@($s.feature_imports).Count -eq 3 -and @($s.tests).Count -eq $before) "nenhum Test novo"
    Check ((Get-ResultScenarios $s).Count -eq 12) "importa os mesmos 12 resultados"

    Write-Host "4. Limite: acima de -MaxNewTests nao cria nenhum"
    Reset-Mock
    $r = Invoke-Import @("-CreateMissingTests", "-MaxNewTests", "4")
    $s = Get-MockState
    Check ($r.Exit -eq 0) "termina sem erro"
    Check (@($s.feature_imports).Count -eq 0) "nenhuma importacao de .feature"
    Check ($r.Output -match "::warning::Seriam criados 5 Tests, mais do que o limite de 4") "avisa do limite"
    Check ((Get-ResultScenarios $s).Count -eq 5) "importa na mesma os 5 resultados que ja tinham Test"

    Write-Host "5. O Xray falha a criar os Tests"
    Reset-Mock "fail"
    $r = Invoke-Import @("-CreateMissingTests")
    $s = Get-MockState
    Check ($r.Exit -eq 0) "termina sem erro (nao falha o build)"
    Check ($r.Output -match "::warning::O Xray nao criou os Tests") "avisa da falha"
    Check ((Get-ResultScenarios $s).Count -eq 5) "importa na mesma os 5 resultados que ja tinham Test"
    Check ($r.Summary -match "Tests criados: nenhum") "resumo: nenhum Test criado"

    Write-Host "6. O Xray cria Tests duplicados"
    Reset-Mock "duplicate"
    $r = Invoke-Import @("-CreateMissingTests")
    $s = Get-MockState
    Check ($r.Exit -eq 0) "termina sem erro"
    Check ($r.Output -match "::warning::Depois de criar os Tests, ha cenarios com mais de um Test") "avisa dos duplicados"
    Check ((Get-ResultScenarios $s).Count -eq 5) "os cenarios duplicados ficam fora; os outros 5 sao importados"

    Write-Host "7. Sem -CreateMissingTests: nada e criado"
    Reset-Mock
    $r = Invoke-Import @()
    $s = Get-MockState
    Check (@($s.feature_imports).Count -eq 0 -and (Get-ResultScenarios $s).Count -eq 5) "so importa os 5 resultados que ja tem Test"

    Write-Host "8. O Xray esta em baixo ao receber os resultados"
    Reset-Mock "down"
    $r = Invoke-Import @()
    Check ($r.Exit -ne 0) "termina com erro (o job fica vermelho)"
    Check ($r.Flat -match "O Xray recusou os resultados \(HTTP 503\)") "diz porque falhou"
    Check ($r.Output -notmatch [regex]::Escape($secret)) "nenhum segredo nos logs"

    Write-Host "9. A Test Execution fica sem todos os resultados"
    Reset-Mock "lose"
    $r = Invoke-Import @()
    Check ($r.Exit -ne 0) "termina com erro"
    Check ($r.Flat -match "A Test Execution SCRUM-999 tem 4 Tests no Xray, mas foram enviados resultados de 5") "diz quantos Tests faltam"

    Write-Host "10. O Xray aceita os resultados mas nao devolve a Test Execution"
    Reset-Mock "nokey"
    $r = Invoke-Import @()
    Check ($r.Exit -ne 0) "termina com erro"
    Check ($r.Flat -match "sem a chave da Test Execution") "diz porque falhou"

    Write-Host "11. Nenhum cenario tem Test: nada chega ao Xray"
    $noTests = $initialState.Clone()
    $noTests.tests = @()
    $noTests.mode = "ok"
    Invoke-RestMethod -Method Post -Uri "$base/__reset" -ContentType "application/json" -Body ($noTests | ConvertTo-Json -Depth 10) | Out-Null
    $r = Invoke-Import @()
    $s = Get-MockState
    Check ($r.Exit -ne 0) "termina com erro"
    Check (@($s.result_imports).Count -eq 0) "nao cria nenhuma Test Execution"
} finally {
    Stop-Process -Id $server.Id -Force -ErrorAction SilentlyContinue
    Remove-Item -Recurse -Force $work -ErrorAction SilentlyContinue
}

if ($failures -gt 0) {
    Write-Host "$failures verificacoes falharam." -ForegroundColor Red
    exit 1
}
Write-Host "Todas as verificacoes passaram." -ForegroundColor Green
# explicito: o ultimo processo dos testes falha de proposito, e o pwsh do CI sairia com o seu $LASTEXITCODE
exit 0

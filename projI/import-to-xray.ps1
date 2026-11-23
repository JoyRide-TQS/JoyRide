<#
    Importa os testes Cucumber do JoyRide para o Xray Cloud e depois os resultados.
    Corre no Windows PowerShell 5.1 e no PowerShell 7 (pwsh, tambem no runner Linux do CI).

    Credenciais, so em variaveis de ambiente (nunca em ficheiros):
        XRAY_CLIENT_ID, XRAY_CLIENT_SECRET   Xray -> Settings -> API Keys -> Create API Key
        JIRA_EMAIL, JIRA_API_TOKEN           opcionais: sprint ativo (id.atlassian.com -> API tokens)
    Exemplo (na MESMA janela do PowerShell):
        $env:XRAY_CLIENT_ID = "<client id>"; $env:XRAY_CLIENT_SECRET = "<client secret>"

    Uso (a partir da pasta projI):
        powershell -ExecutionPolicy Bypass -File .\import-to-xray.ps1 -OnlyResults
        powershell -ExecutionPolicy Bypass -File .\import-to-xray.ps1 -OnlyResults -DryRun
        powershell -ExecutionPolicy Bypass -File .\import-to-xray.ps1 -OnlyFeatures
    Sem -OnlyResults nem -OnlyFeatures faz os dois passos. ATENCAO: importar as features
    outra vez cria Tests duplicados no Xray; so o faz para features novas.

    -DryRun: so leituras. Mostra o sprint ativo, o nome da Test Execution e a que Test fica
    ligado cada cenario, sem criar nem alterar nada no Xray ou no Jira.

    Nota: o passo 2 deve ser feito com um cucumber.json GERADO DEPOIS de correr os testes
    (mvn verify) com o codigo atual, para os resultados serem verdadeiros.

    Como os resultados sao ligados aos Tests: o Xray Cloud so aceita um resultado de cenario
    se o cenario tiver a tag com a chave do seu Test (@TEST_SCRUM-123). Os .feature so tem a
    tag da story (@SCRUM-48), por isso o passo 2 le os Tests Cucumber do projeto (GraphQL) e
    acrescenta essa tag a cada cenario numa COPIA temporaria do cucumber.json. O Test e o que
    tem o mesmo nome do cenario e esta ligado a story da tag. Os resultados nao sao alterados.
    Se faltar o Test de algum cenario, o script para sem importar nada (importa as features).

    Sprint: com JIRA_EMAIL e JIRA_API_TOKEN, le o sprint ativo do board (API Agile do Jira),
    chama a Test Execution "<SummaryPrefix> - <sprint>" e move-a para esse sprint. Sem sprint
    ativo, ou se o Jira falhar, avisa e deixa a Test Execution sem sprint (nao falha).
#>
param(
    [string]$ProjectKey = "SCRUM",
    [string]$FeaturesDir = "./backend/src/test/resources/features",
    [string]$CucumberJson = "./backend/target/cucumber-reports/cucumber.json",
    [string]$SummaryPrefix = "Execucao local (Cucumber)",
    [Alias("BaseUrl")]
    [string]$XrayBaseUrl = "https://xray.cloud.getxray.app/api/v2",
    [string]$JiraBaseUrl = "https://joyride-tqs.atlassian.net",
    [int]$BoardId = 1,
    [switch]$OnlyFeatures,
    [switch]$OnlyResults,
    [switch]$DryRun
)

$ErrorActionPreference = "Stop"
$inCi = [bool]$env:GITHUB_ACTIONS
$utf8 = New-Object System.Text.UTF8Encoding($false)
# curl verdadeiro (no Windows PowerShell 5.1, "curl" e um alias do Invoke-WebRequest)
$curl = (Get-Command curl -CommandType Application | Select-Object -First 1).Source
$JiraBaseUrl = $JiraBaseUrl.TrimEnd("/")

function Write-Warn([string]$Message) {
    if ($inCi) { Write-Host "::warning::$Message" } else { Write-Host "AVISO: $Message" -ForegroundColor Yellow }
}

function Get-XrayToken {
    if (-not $env:XRAY_CLIENT_ID -or -not $env:XRAY_CLIENT_SECRET) {
        throw "Define XRAY_CLIENT_ID e XRAY_CLIENT_SECRET (ver o topo do script)."
    }
    $body = @{ client_id = $env:XRAY_CLIENT_ID; client_secret = $env:XRAY_CLIENT_SECRET } | ConvertTo-Json
    $token = Invoke-RestMethod -Method Post -Uri "$XrayBaseUrl/authenticate" -ContentType "application/json" -Body $body
    if (-not $token) { throw "Falha na autenticacao no Xray." }
    if ($inCi) { Write-Host "::add-mask::$token" }
    Write-Host "Autenticado no Xray." -ForegroundColor Green
    return $token
}

# POST multipart com curl; devolve o codigo HTTP e o corpo da resposta
function Invoke-CurlPost([string]$Token, [string]$Url, [string[]]$FormArgs) {
    $lines = @(& $curl -s -S -X POST -H "Authorization: Bearer $Token" @FormArgs -w "`n%{http_code}" $Url)
    $status = [int]$lines[-1]
    $body = ""
    if ($lines.Count -gt 1) { $body = ($lines[0..($lines.Count - 2)]) -join "`n" }
    return [pscustomobject]@{ Status = $status; Body = $body }
}

# Cabecalho de autenticacao basica do Jira, ou $null sem JIRA_EMAIL e JIRA_API_TOKEN
function Get-JiraAuthHeader {
    if (-not $env:JIRA_EMAIL -or -not $env:JIRA_API_TOKEN) { return $null }
    $pair = "$($env:JIRA_EMAIL):$($env:JIRA_API_TOKEN)"
    return @{ Authorization = "Basic " + [Convert]::ToBase64String([System.Text.Encoding]::UTF8.GetBytes($pair)); Accept = "application/json" }
}

# Sprint ativo do board, ou $null (com aviso) se nao houver ou o Jira falhar
function Get-ActiveSprint($JiraHeaders) {
    if (-not $JiraHeaders) {
        Write-Warn "JIRA_EMAIL e JIRA_API_TOKEN nao definidos: a Test Execution fica sem sprint."
        return $null
    }
    try {
        $resp = Invoke-RestMethod -Method Get -Headers $JiraHeaders `
            -Uri "$JiraBaseUrl/rest/agile/1.0/board/$BoardId/sprint?state=active"
    } catch {
        Write-Warn "Nao consegui ler o sprint ativo do board $BoardId ($($_.Exception.Message)): a Test Execution fica sem sprint."
        return $null
    }
    $sprints = @($resp.values | Where-Object { $_ })
    if ($sprints.Count -eq 0) {
        Write-Warn "O board $BoardId nao tem sprint ativo: a Test Execution fica sem sprint."
        return $null
    }
    if ($sprints.Count -gt 1) {
        Write-Warn "O board $BoardId tem $($sprints.Count) sprints ativos; uso o primeiro, '$($sprints[0].name)'."
    }
    Write-Host "Sprint ativo: '$($sprints[0].name)' (id $($sprints[0].id))."
    return $sprints[0]
}

# Dry-run: confirma que o filtro do board inclui Test Executions (senao nao aparecem no sprint)
function Test-BoardShowsTestExecutions($JiraHeaders) {
    $jql = [uri]::EscapeDataString("issuetype = ""Test Execution""")
    try {
        $resp = Invoke-RestMethod -Method Get -Headers $JiraHeaders `
            -Uri "$JiraBaseUrl/rest/agile/1.0/board/$BoardId/issue?jql=$jql&maxResults=1&fields=summary"
    } catch {
        Write-Warn "[dry-run] Nao consegui ler as issues do board $BoardId ($($_.Exception.Message))."
        return
    }
    $issues = @($resp.issues | Where-Object { $_ })
    if ($issues.Count -gt 0) {
        Write-Host "[dry-run] O board $BoardId mostra Test Executions (por exemplo $($issues[0].key))."
    } else {
        Write-Warn "[dry-run] O board $BoardId nao mostra nenhuma Test Execution: o filtro do board pode nao incluir esse tipo, e a Test Execution nao aparecera no sprint."
    }
}

function Move-IssueToSprint($JiraHeaders, $Sprint, [string]$IssueKey) {
    $body = ConvertTo-Json -InputObject @{ issues = @($IssueKey) } -Compress
    try {
        Invoke-RestMethod -Method Post -Headers $JiraHeaders -ContentType "application/json" -Body $body `
            -Uri "$JiraBaseUrl/rest/agile/1.0/sprint/$($Sprint.id)/issue" | Out-Null
        Write-Host "$IssueKey movida para o sprint '$($Sprint.name)'." -ForegroundColor Green
    } catch {
        Write-Warn "A Test Execution $IssueKey foi criada, mas nao consegui move-la para o sprint '$($Sprint.name)' ($($_.Exception.Message))."
    }
}

# Tests Cucumber do projeto, com as stories a que estao ligados
function Get-CucumberTests([string]$Token) {
    $tests = @()
    $start = 0
    do {
        $query = "{ getTests(jql: ""project = $ProjectKey AND issuetype = Test"", limit: 100, start: $start) " +
            "{ total limit results { testType { name } jira(fields: [""key"", ""summary"", ""issuelinks""]) } } }"
        $resp = Invoke-RestMethod -Method Post -Uri "$XrayBaseUrl/graphql" -ContentType "application/json" `
            -Headers @{ Authorization = "Bearer $Token" } -Body (@{ query = $query } | ConvertTo-Json -Compress)
        if ($resp.errors) { throw "Erro na consulta GraphQL: $($resp.errors | ConvertTo-Json -Depth 5 -Compress)" }
        $page = $resp.data.getTests
        $tests += @($page.results | Where-Object { $_.testType.name -eq "Cucumber" })
        $start += $page.limit
    } while ($start -lt $page.total)
    Write-Host "Encontrei $($tests.Count) Tests Cucumber em $ProjectKey."
    return $tests
}

# Le o cucumber.json e acrescenta @TEST_<chave> a cada cenario (os resultados ficam iguais)
function Add-TestKeyTags([string]$Path, $Tests) {
    $json = [System.IO.File]::ReadAllText((Resolve-Path $Path).ProviderPath, $utf8)
    # pwsh 7.5+: mantem as datas (start_timestamp) como texto, sem as reformatar
    if ((Get-Command ConvertFrom-Json).Parameters.ContainsKey("DateKind")) {
        $report = ConvertFrom-Json -InputObject $json -DateKind String
    } else {
        $report = ConvertFrom-Json -InputObject $json
    }
    $storyTag = "^@$([regex]::Escape($ProjectKey))-\d+$"
    $missing = @()
    $tagged = 0
    foreach ($feature in $report) {
        foreach ($scenario in $feature.elements) {
            if ($scenario.type -eq "background") { continue }
            $tagNames = @($scenario.tags | ForEach-Object { $_.name })
            if ($tagNames -match "^@TEST_") { continue }
            $stories = @($tagNames -match $storyTag | ForEach-Object { $_.Substring(1) })
            $found = @($Tests | Where-Object {
                    $t = $_
                    $linked = @($t.jira.issuelinks | ForEach-Object { if ($_.outwardIssue) { $_.outwardIssue.key } else { $_.inwardIssue.key } })
                    $t.jira.summary -eq $scenario.name -and @($linked | Where-Object { $stories -contains $_ }).Count -gt 0
                })
            if ($found.Count -ne 1) {
                $missing += "$($feature.uri):$($scenario.line) '$($scenario.name)' ($($found.Count) Tests)"
                continue
            }
            $scenario.tags = @($scenario.tags) + [pscustomobject]@{ name = "@TEST_$($found[0].jira.key)"; line = $scenario.line - 1 }
            $tagged++
        }
    }
    if ($missing) {
        throw "Cenarios sem um Test unico no Xray (importa primeiro as features):`n  $($missing -join "`n  ")"
    }
    Write-Host "$tagged resultados de cenarios ligados aos seus Tests."
    return ,@($report)
}

# 1) Importar os .feature (cria/atualiza Tests no Xray)
if (-not $OnlyResults) {
    $features = Get-ChildItem -Path $FeaturesDir -Filter *.feature -Recurse
    if (-not $features) { throw "Nao encontrei .feature em $FeaturesDir" }
    if ($DryRun) {
        Write-Host "[dry-run] Importaria $($features.Count) ficheiros .feature: $(($features | ForEach-Object { $_.Name }) -join ', ')"
    } else {
        $token = Get-XrayToken
        foreach ($f in $features) {
            Write-Host "A importar $($f.Name) ..."
            $r = Invoke-CurlPost $token "$XrayBaseUrl/import/feature?projectKey=$ProjectKey" @("-F", "file=@$($f.FullName)")
            Write-Host "  -> HTTP $($r.Status) $($r.Body)"
        }
    }
}

# 2) Importar os resultados (cria uma Test Execution com os resultados por cenario)
if (-not $OnlyFeatures) {
    if (-not (Test-Path $CucumberJson)) { throw "Nao encontrei $CucumberJson (corre 'mvn verify' primeiro)." }

    $jiraHeaders = Get-JiraAuthHeader
    $sprint = Get-ActiveSprint $jiraHeaders
    $summary = $SummaryPrefix
    if ($sprint) { $summary = "$SummaryPrefix - $($sprint.name)" }
    Write-Host "Nome da Test Execution: '$summary'"

    $info = @{
        fields = @{
            project   = @{ key = $ProjectKey }
            summary   = $summary
            issuetype = @{ name = "Test Execution" }
        }
    } | ConvertTo-Json -Depth 5

    if ($DryRun -and (-not $env:XRAY_CLIENT_ID -or -not $env:XRAY_CLIENT_SECRET)) {
        Write-Warn "[dry-run] Sem XRAY_CLIENT_ID e XRAY_CLIENT_SECRET: nao verifico a ligacao dos cenarios aos Tests."
    } else {
        $token = Get-XrayToken
        $report = Add-TestKeyTags $CucumberJson (Get-CucumberTests $token)
    }

    if ($DryRun) {
        Write-Host "[dry-run] info.json que seria enviado:`n$info"
        if ($sprint) { Write-Host "[dry-run] A Test Execution seria movida para o sprint '$($sprint.name)' (id $($sprint.id))." }
        if ($jiraHeaders) { Test-BoardShowsTestExecutions $jiraHeaders }
        if ($env:GITHUB_STEP_SUMMARY) {
            Add-Content -Path $env:GITHUB_STEP_SUMMARY -Value "Xray (dry-run): criaria a Test Execution '$summary'; nada foi criado."
        }
        Write-Host "[dry-run] Nada foi criado nem alterado no Xray ou no Jira." -ForegroundColor Green
        return
    }

    $tmp = [System.IO.Path]::GetTempPath()
    $infoFile = Join-Path $tmp "xray-info.json"
    $taggedFile = Join-Path $tmp "xray-cucumber-tagged.json"
    # UTF-8 SEM BOM (o Set-Content -Encoding UTF8 do Windows PowerShell poe BOM e o Xray rejeita)
    [System.IO.File]::WriteAllText($infoFile, $info, $utf8)
    [System.IO.File]::WriteAllText($taggedFile, (ConvertTo-Json -InputObject $report -Depth 100 -Compress), $utf8)
    try {
        Write-Host "A importar resultados de $CucumberJson ..."
        $r = Invoke-CurlPost $token "$XrayBaseUrl/import/execution/cucumber/multipart" `
            @("-F", "results=@$taggedFile", "-F", "info=@$infoFile")
        Write-Host "  -> HTTP $($r.Status) $($r.Body)"
    } finally {
        Remove-Item $infoFile, $taggedFile -ErrorAction SilentlyContinue
    }
    if ($r.Status -lt 200 -or $r.Status -ge 300) { throw "O Xray recusou os resultados (HTTP $($r.Status))." }
    $executionKey = ($r.Body | ConvertFrom-Json).key
    Write-Host "Test Execution criada: $executionKey ($JiraBaseUrl/browse/$executionKey)" -ForegroundColor Green
    if ($env:GITHUB_STEP_SUMMARY) {
        Add-Content -Path $env:GITHUB_STEP_SUMMARY -Value "Xray: Test Execution [$executionKey]($JiraBaseUrl/browse/$executionKey) - $summary"
    }

    if ($sprint) { Move-IssueToSprint $jiraHeaders $sprint $executionKey }
}

Write-Host "Concluido. Verifica no Jira: Xray -> Test Repository e Test Executions." -ForegroundColor Green

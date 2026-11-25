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
        powershell -ExecutionPolicy Bypass -File .\import-to-xray.ps1 -OnlyResults -ImportNewFeatures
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
    Um cenario sem um Test unico (nenhum ou varios) fica fora da Test Execution, com um aviso;
    os outros resultados sao importados na mesma.

    -ImportNewFeatures (usado pelo CI): antes dos resultados, cria os Tests das features NOVAS,
    aquelas em que nenhum cenario tem Test no Xray (importa so esse .feature). Uma feature que
    ja tem Tests nunca e reimportada (duplicaria os Tests): um cenario novo numa feature antiga
    fica fora, com aviso, ate alguem importar a mao uma copia do .feature so com esse cenario.

    Sprint: com JIRA_EMAIL e JIRA_API_TOKEN, le o sprint ativo do board (API Agile do Jira),
    chama a Test Execution "<SummaryPrefix> - <sprint>" e move-a para esse sprint. Sem sprint
    ativo, ou se o Jira falhar, avisa e deixa a Test Execution sem sprint (nao falha).
#>
param(
    [string]$ProjectKey = "SCRUM",
    [string]$FeaturesDir = (Join-Path $PSScriptRoot "backend/src/test/resources/features"),
    [string]$CucumberJson = "./backend/target/cucumber-reports/cucumber.json",
    [string]$SummaryPrefix = "Execucao local (Cucumber)",
    [Alias("BaseUrl")]
    [string]$XrayBaseUrl = "https://xray.cloud.getxray.app/api/v2",
    [string]$JiraBaseUrl = "https://joyride-tqs.atlassian.net",
    [int]$BoardId = 1,
    [switch]$OnlyFeatures,
    [switch]$OnlyResults,
    [switch]$ImportNewFeatures,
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

function Read-CucumberReport([string]$Path) {
    $json = [System.IO.File]::ReadAllText((Resolve-Path $Path).ProviderPath, $utf8)
    # pwsh 7.5+: mantem as datas (start_timestamp) como texto, sem as reformatar
    if ((Get-Command ConvertFrom-Json).Parameters.ContainsKey("DateKind")) {
        $parsed = ConvertFrom-Json -InputObject $json -DateKind String
    } else {
        $parsed = ConvertFrom-Json -InputObject $json
    }
    # o Windows PowerShell 5.1 devolve a lista inteira como um so objeto: o pipe desenrola-a
    return ,@($parsed | ForEach-Object { $_ })
}

# Liga cada cenario do relatorio aos Tests com o mesmo nome e ligados a story da sua tag.
# Devolve um objeto por cenario: Feature, Scenario, Label e Matches (Tests encontrados).
function Get-ScenarioLinks($Report, $Tests) {
    $storyTag = "^@$([regex]::Escape($ProjectKey))-\d+$"
    $links = @()
    foreach ($feature in $Report) {
        foreach ($scenario in $feature.elements) {
            if ($scenario.type -eq "background") { continue }
            $tagNames = @($scenario.tags | ForEach-Object { $_.name })
            $keyTag = @($tagNames -match "^@TEST_")
            if ($keyTag.Count -gt 0) {
                # o cenario ja diz qual e o seu Test
                $found = @([pscustomobject]@{ jira = @{ key = $keyTag[0].Substring(6) } })
            } else {
                $stories = @($tagNames -match $storyTag | ForEach-Object { $_.Substring(1) })
                $found = @($Tests | Where-Object {
                        $t = $_
                        $linked = @($t.jira.issuelinks | ForEach-Object { if ($_.outwardIssue) { $_.outwardIssue.key } else { $_.inwardIssue.key } })
                        $t.jira.summary -eq $scenario.name -and @($linked | Where-Object { $stories -contains $_ }).Count -gt 0
                    })
            }
            $links += [pscustomobject]@{
                Feature  = $feature
                Scenario = $scenario
                Label    = "$($feature.uri):$($scenario.line) '$($scenario.name)' ($($found.Count) Tests)"
                Matches  = $found
                HasKey   = $keyTag.Count -gt 0
            }
        }
    }
    return ,$links
}

# Ficheiro .feature de um uri do relatorio (classpath:features/x.feature -> <FeaturesDir>/x.feature)
function Get-FeatureFile([string]$Uri) {
    $relative = ($Uri -replace '^classpath:', '') -replace '^features/', ''
    return Join-Path $FeaturesDir $relative
}

# Features novas: nenhum dos seus cenarios tem Test no Xray. So estas sao importadas
# automaticamente; importar uma feature que ja tem Tests criaria Tests duplicados.
function Get-NewFeatureUris($Links) {
    $uris = @()
    foreach ($group in ($Links | Group-Object { $_.Feature.uri })) {
        if (@($group.Group | Where-Object { $_.Matches.Count -gt 0 }).Count -eq 0) { $uris += $group.Name }
    }
    return ,$uris
}

# Importa os .feature novos (cria os seus Tests); devolve os uris importados com sucesso
function Import-NewFeatures([string]$Token, [string[]]$Uris) {
    $imported = @()
    foreach ($uri in $Uris) {
        $file = Get-FeatureFile $uri
        if (-not (Test-Path $file)) {
            Write-Warn "Nao encontrei $file (de $uri): os seus Tests nao foram criados."
            continue
        }
        Write-Host "Feature nova, a importar $file ..."
        $r = Invoke-CurlPost $Token "$XrayBaseUrl/import/feature?projectKey=$ProjectKey" @("-F", "file=@$((Resolve-Path $file).ProviderPath)")
        Write-Host "  -> HTTP $($r.Status) $($r.Body)"
        if ($r.Status -ge 200 -and $r.Status -lt 300) {
            $imported += $uri
        } else {
            Write-Warn "O Xray recusou $file (HTTP $($r.Status)): os seus Tests nao foram criados."
        }
    }
    return ,$imported
}

# Acrescenta @TEST_<chave> aos cenarios com um Test unico e tira do relatorio os restantes
# (com o seu Background). Os resultados dos cenarios que ficam nao sao alterados.
function Select-LinkedScenarios($Report, $Links) {
    $kept = 0
    $skipped = @()
    foreach ($link in $Links) {
        if ($link.Matches.Count -eq 1) {
            if (-not $link.HasKey) {
                $link.Scenario.tags = @($link.Scenario.tags) + [pscustomobject]@{ name = "@TEST_$($link.Matches[0].jira.key)"; line = $link.Scenario.line - 1 }
            }
            $kept++
        } else {
            $skipped += $link
        }
    }
    $drop = @($skipped | ForEach-Object { $_.Scenario })
    $features = @()
    foreach ($feature in $Report) {
        $elements = @()
        $background = $null
        foreach ($element in $feature.elements) {
            if ($element.type -eq "background") { $background = $element; continue }
            if (@($drop | Where-Object { [object]::ReferenceEquals($_, $element) }).Count -eq 0) {
                if ($background) { $elements += $background }
                $elements += $element
            }
            $background = $null
        }
        if ($elements.Count -gt 0) {
            $feature.elements = $elements
            $features += $feature
        }
    }
    Write-Host "$kept resultados de cenarios ligados aos seus Tests."
    return [pscustomobject]@{ Report = $features; Kept = $kept; Skipped = $skipped }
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
        $report = Read-CucumberReport $CucumberJson
        $links = Get-ScenarioLinks $report (Get-CucumberTests $token)

        $wouldCreate = @()
        if ($ImportNewFeatures) {
            $newUris = Get-NewFeatureUris $links
            if ($newUris.Count -gt 0 -and $DryRun) {
                Write-Host "[dry-run] Criaria os Tests das features novas: $($newUris -join ', ')"
                # numa corrida a serio estes cenarios ficariam ligados aos Tests criados: nao sao "de fora"
                $wouldCreate = @($links | Where-Object { $newUris -contains $_.Feature.uri })
                $links = @($links | Where-Object { $newUris -notcontains $_.Feature.uri })
                Write-Host "[dry-run] $($wouldCreate.Count) resultados de cenarios dessas features entrariam na Test Execution."
            } elseif ($newUris.Count -gt 0) {
                $imported = Import-NewFeatures $token $newUris
                # o Jira pode demorar uns segundos a indexar os Tests acabados de criar
                for ($attempt = 1; $imported.Count -gt 0 -and $attempt -le 6; $attempt++) {
                    if ($attempt -gt 1) { Start-Sleep -Seconds 5 }
                    $links = Get-ScenarioLinks $report (Get-CucumberTests $token)
                    $stillNew = @($links | Where-Object { $imported -contains $_.Feature.uri -and $_.Matches.Count -eq 0 })
                    if ($stillNew.Count -eq 0) { break }
                }
            }
        }

        $selection = Select-LinkedScenarios $report $links
        $report = $selection.Report
        if ($selection.Skipped.Count -gt 0) {
            $skippedList = ($selection.Skipped | ForEach-Object { $_.Label }) -join "`n  "
            Write-Warn ("$($selection.Skipped.Count) cenarios sem um Test unico no Xray ficam fora desta Test Execution " +
                "(cria os seus Tests importando uma copia do .feature so com esses cenarios; ver AGENTS.md):`n  $skippedList")
            if ($env:GITHUB_STEP_SUMMARY) {
                $rows = ($selection.Skipped | ForEach-Object { "- ``$($_.Label)``" }) -join "`n"
                Add-Content -Path $env:GITHUB_STEP_SUMMARY -Value "Xray: cenarios sem um Test unico, fora da Test Execution:`n$rows`n"
            }
        }
        if ($selection.Kept -eq 0 -and -not $DryRun) {
            Write-Warn "Nenhum cenario tem Test no Xray: nao criei nenhuma Test Execution."
            return
        }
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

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
        powershell -ExecutionPolicy Bypass -File .\import-to-xray.ps1 -OnlyResults -CreateMissingTests -DryRun
        powershell -ExecutionPolicy Bypass -File .\import-to-xray.ps1 -OnlyResults -CreateMissingTests
        powershell -ExecutionPolicy Bypass -File .\import-to-xray.ps1 -OnlyFeatures
    Sem -OnlyResults nem -OnlyFeatures faz os dois passos. ATENCAO: -OnlyFeatures importa os
    .feature inteiros e cria Tests duplicados dos que ja existem; usa -CreateMissingTests.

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

    -CreateMissingTests (usado pelo CI; antigo -ImportNewFeatures): antes dos resultados, cria
    os Tests dos cenarios que ainda nao tem nenhum ("0 Tests"). Para cada .feature com cenarios
    assim, importa (/import/feature) uma COPIA temporaria so com esses cenarios, o cabecalho
    (tags da story, que ligam os Tests a story) e o Background. Contra duplicados:
    - um cenario com Test (ou com varios) nunca e enviado; um Scenario Outline e um so Test;
    - o Background de uma feature que ja tem Tests refere a Pre-Condition deles
    (#@PRECOND_<chave>), para o Xray a reutilizar em vez de criar outra; se nao houver
    exatamente uma, os cenarios dessa feature ficam fora, com aviso;
    - no maximo -MaxNewTests (50) Tests por execucao; acima disso nao cria nenhum;
    - depois volta a ler os Tests: um cenario que ficou com 2 ou mais Tests fica fora,
    com aviso (os outros resultados sao importados na mesma).
    Com -DryRun so mostra o que criaria. Uma falha a criar Tests so deixa um aviso.
    Tambem lista os Tests sem cenario (cenario renomeado ou apagado), sem os alterar.

    Falhas: o script termina com erro (e o job do CI fica vermelho) quando os resultados nao chegam
    ao Xray: autenticacao ou consulta falhada, nenhum cenario com Test, importacao recusada, ou a
    Test Execution criada sem um resultado por cada Test enviado (confirmado por GraphQL depois da
    importacao, ate 6 tentativas com -VerifyDelaySeconds entre elas). O que fica de fora com aviso
    (Tests em falta que nao foram criados, cenarios sem um Test unico, sprint) nao e erro.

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
    [Alias("ImportNewFeatures")]
    [switch]$CreateMissingTests,
    [int]$MaxNewTests = 50,
    [int]$VerifyDelaySeconds = 5,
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
        return $true
    } catch {
        Write-Warn "A Test Execution $IssueKey foi criada, mas nao consegui move-la para o sprint '$($Sprint.name)' ($($_.Exception.Message))."
        return $false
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

# Numero de Tests da Test Execution no Xray (GraphQL); o Xray pode demorar uns segundos a indexar
# os resultados, por isso tenta de novo enquanto houver menos do que os esperados
function Get-TestExecutionTestCount([string]$Token, [string]$ExecutionKey, [int]$Expected) {
    $query = "{ getTestExecutions(jql: ""key = $ExecutionKey"", limit: 1) { total results { tests(limit: 1) { total } } } }"
    $found = 0
    for ($attempt = 1; $attempt -le 6; $attempt++) {
        if ($attempt -gt 1) { Start-Sleep -Seconds $VerifyDelaySeconds }
        $resp = Invoke-RestMethod -Method Post -Uri "$XrayBaseUrl/graphql" -ContentType "application/json" `
            -Headers @{ Authorization = "Bearer $Token" } -Body (@{ query = $query } | ConvertTo-Json -Compress)
        if ($resp.errors) { throw "Erro na consulta GraphQL: $($resp.errors | ConvertTo-Json -Depth 5 -Compress)" }
        $execution = @($resp.data.getTestExecutions.results | Where-Object { $_ })
        $found = $(if ($execution.Count -gt 0) { [int]$execution[0].tests.total } else { 0 })
        if ($found -ge $Expected) { break }
    }
    return $found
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

function Get-LinkedIssueKeys($Test) {
    return @($Test.jira.issuelinks | ForEach-Object { if ($_.outwardIssue) { $_.outwardIssue.key } else { $_.inwardIssue.key } })
}

# Ficheiro .feature de um uri do relatorio (classpath:features/x.feature -> <FeaturesDir>/x.feature)
function Get-FeatureFile([string]$Uri) {
    $relative = ($Uri -replace '^classpath:', '') -replace '^features/', ''
    return Join-Path $FeaturesDir $relative
}

# Le um .feature e divide-o em cabecalho (tags da feature, Feature:, descricao), Background e
# um bloco por cenario, com as tags e os comentarios logo acima dele. Linhas contadas de 0.
# Devolve $null se o ficheiro nao existir. Cada ficheiro e lido uma vez.
$featureCache = @{}
function Get-FeatureBlocks([string]$Uri) {
    if ($featureCache.ContainsKey($Uri)) { return $featureCache[$Uri] }
    $file = Get-FeatureFile $Uri
    $parsed = $null
    if (Test-Path $file) {
        $lines = [System.IO.File]::ReadAllLines((Resolve-Path $file).ProviderPath, $utf8)
        $keyword = '^\s*(Background|Scenario Outline|Scenario Template|Scenario|Example|Rule)\s*:\s*(.*)$'
        $blocks = @()
        for ($i = 0; $i -lt $lines.Count; $i++) {
            if ($lines[$i] -notmatch $keyword) { continue }
            $kind = $Matches[1]
            $name = $Matches[2].Trim()
            $start = $i
            while ($start -gt 0 -and $lines[$start - 1] -match '^\s*[@#]') { $start-- }
            $blocks += [pscustomobject]@{ Kind = $kind; Name = $name; Line = $i; Start = $start; End = $lines.Count - 1 }
        }
        for ($b = 0; $b -lt $blocks.Count - 1; $b++) { $blocks[$b].End = $blocks[$b + 1].Start - 1 }
        $parsed = [pscustomobject]@{
            Lines      = $lines
            HeaderEnd  = $(if ($blocks.Count -gt 0) { $blocks[0].Start - 1 } else { $lines.Count - 1 })
            Background = @($blocks | Where-Object { $_.Kind -eq "Background" })[0]
            Scenarios  = @($blocks | Where-Object { $_.Kind -ne "Background" -and $_.Kind -ne "Rule" })
            HasRule    = @($blocks | Where-Object { $_.Kind -eq "Rule" }).Count -gt 0
        }
    }
    $featureCache[$Uri] = $parsed
    return $parsed
}

# Bloco do .feature de um cenario do relatorio: o do cenario, ou o do Scenario Outline em cujos
# Examples fica a linha (o relatorio da a linha da linha dos Examples). $null se nao houver.
function Find-ScenarioBlock($Parsed, [int]$ReportLine) {
    if (-not $Parsed) { return $null }
    return @($Parsed.Scenarios | Where-Object { $_.Line + 1 -le $ReportLine -and $ReportLine -le $_.End + 1 })[0]
}

# Liga cada cenario do relatorio aos Tests com o mesmo nome e ligados a story da sua tag.
# O nome e o do .feature: num Scenario Outline o Cucumber troca os <parametros> do nome pelos
# valores de cada linha, mas o Test (um so por Outline) tem o nome original.
# Devolve um objeto por cenario: Feature, Scenario, Block, Summary, Stories, Label e Matches.
function Get-ScenarioLinks($Report, $Tests) {
    $storyTag = "^@$([regex]::Escape($ProjectKey))-\d+$"
    $links = @()
    foreach ($feature in $Report) {
        $parsed = Get-FeatureBlocks $feature.uri
        foreach ($scenario in $feature.elements) {
            if ($scenario.type -eq "background") { continue }
            $block = Find-ScenarioBlock $parsed ([int]$scenario.line)
            $name = $(if ($block) { $block.Name } else { $scenario.name })
            $tagNames = @($scenario.tags | ForEach-Object { $_.name })
            $stories = @($tagNames -match $storyTag | ForEach-Object { $_.Substring(1) })
            $keyTag = @($tagNames -match "^@TEST_")
            if ($keyTag.Count -gt 0) {
                # o cenario ja diz qual e o seu Test
                $found = @([pscustomobject]@{ jira = @{ key = $keyTag[0].Substring(6) } })
            } else {
                $found = @($Tests | Where-Object {
                        $_.jira.summary -eq $name -and @(Get-LinkedIssueKeys $_ | Where-Object { $stories -contains $_ }).Count -gt 0
                    })
            }
            $links += [pscustomobject]@{
                Feature  = $feature
                Scenario = $scenario
                Block    = $block
                Summary  = $name
                Stories  = $stories
                Label    = "$($feature.uri):$($scenario.line) '$($scenario.name)' ($($found.Count) Tests)"
                Matches  = $found
                HasKey   = $keyTag.Count -gt 0
            }
        }
    }
    return ,$links
}

# Chaves das Pre-Conditions dos Tests dados (o Background de uma feature e uma Pre-Condition)
function Get-PreconditionKeys([string]$Token, [string[]]$TestKeys) {
    $keys = @()
    for ($i = 0; $i -lt $TestKeys.Count; $i += 100) {
        $chunk = $TestKeys[$i..([Math]::Min($i + 99, $TestKeys.Count - 1))] -join ","
        $query = "{ getTests(jql: ""key in ($chunk)"", limit: 100) " +
            "{ results { preconditions(limit: 10) { results { jira(fields: [""key""]) } } } } }"
        $resp = Invoke-RestMethod -Method Post -Uri "$XrayBaseUrl/graphql" -ContentType "application/json" `
            -Headers @{ Authorization = "Bearer $Token" } -Body (@{ query = $query } | ConvertTo-Json -Compress)
        if ($resp.errors) { throw "Erro na consulta GraphQL: $($resp.errors | ConvertTo-Json -Depth 5 -Compress)" }
        $keys += @($resp.data.getTests.results | ForEach-Object { $_.preconditions.results } | ForEach-Object { $_.jira.key })
    }
    return ,@($keys | Where-Object { $_ } | Sort-Object -Unique)
}

# Plano dos Tests a criar: so os cenarios sem nenhum Test ("0 Tests"); um cenario com Test, ou
# com varios (ambiguo), nunca e enviado. Um Scenario Outline e um so Test (um bloco).
# Uma feature que ja tem Tests e tem Background so entra se os seus Tests tiverem exatamente uma
# Pre-Condition: a copia refere-a (#@PRECOND_<chave>) e o Xray reutiliza-a em vez de criar outra.
function Get-MissingTestsPlan($Links, [string]$Token) {
    $items = @()
    $blocked = @()
    foreach ($group in ($Links | Group-Object { $_.Feature.uri })) {
        $missing = @($group.Group | Where-Object { $_.Matches.Count -eq 0 })
        if ($missing.Count -eq 0) { continue }
        $uri = $group.Name
        $parsed = Get-FeatureBlocks $uri
        $reason = $null
        $precondition = $null
        if (-not $parsed) {
            $reason = "nao encontrei $(Get-FeatureFile $uri)"
        } elseif ($parsed.HasRule) {
            $reason = "usa Rule:, que este script nao sabe dividir"
        } elseif (@($missing | Where-Object { -not $_.Block }).Count -gt 0) {
            $reason = "ha cenarios do relatorio que nao estao no .feature (o .feature mudou depois dos testes?)"
        } else {
            $existing = @($group.Group | Where-Object { $_.Matches.Count -ge 1 })
            if ($parsed.Background -and $existing.Count -gt 0) {
                $testKeys = @($existing | ForEach-Object { $_.Matches } | ForEach-Object { $_.jira.key } | Sort-Object -Unique)
                try {
                    $preKeys = Get-PreconditionKeys $Token $testKeys
                    if ($preKeys.Count -eq 1) {
                        $precondition = $preKeys[0]
                    } else {
                        $reason = "tem Background e os seus Tests tem $($preKeys.Count) Pre-Conditions ($($preKeys -join ', ')); " +
                            "so com exatamente uma sei qual reutilizar sem criar outra"
                    }
                } catch {
                    $reason = "nao consegui ler a Pre-Condition do seu Background ($($_.Exception.Message))"
                }
            }
        }
        if ($reason) {
            $blocked += [pscustomobject]@{ Uri = $uri; Reason = $reason; Links = $missing }
            continue
        }
        $blocks = @($missing | ForEach-Object { $_.Block } | Sort-Object Line -Unique)
        $items += [pscustomobject]@{ Uri = $uri; Parsed = $parsed; Blocks = $blocks; Precondition = $precondition; Links = $missing }
    }
    $count = 0
    foreach ($item in $items) { $count += $item.Blocks.Count }
    return [pscustomobject]@{ Items = $items; Blocked = $blocked; TestCount = $count }
}

# Copia do .feature so com os cenarios do plano: o cabecalho (com as tags da story), o
# Background (a referir a Pre-Condition que ja existe, se houver) e os blocos desses cenarios.
function New-PartialFeature($Item) {
    $p = $Item.Parsed
    $out = New-Object System.Collections.Generic.List[string]
    for ($i = 0; $i -le $p.HeaderEnd; $i++) { $out.Add($p.Lines[$i]) }
    if ($p.Background) {
        for ($i = $p.Background.Start; $i -le $p.Background.End; $i++) {
            $out.Add($p.Lines[$i])
            if ($i -eq $p.Background.Line -and $Item.Precondition) {
                $indent = [regex]::Match($p.Lines[$i], '^\s*').Value
                $out.Add("$indent    #@PRECOND_$($Item.Precondition)")
            }
        }
    }
    foreach ($block in $Item.Blocks) {
        if ($out.Count -gt 0 -and $out[$out.Count - 1].Trim() -ne "") { $out.Add("") }
        for ($i = $block.Start; $i -le $block.End; $i++) { $out.Add($p.Lines[$i]) }
    }
    return ($out -join "`n") + "`n"
}

# Dry-run: a Pre-Condition que seria reutilizada por cada feature com Background que ja tem Tests
# (so leituras). Mostra antes de ser preciso se a consulta funciona e se ha uma so por feature.
function Show-BackgroundPreconditions($Links, [string]$Token) {
    foreach ($group in ($Links | Group-Object { $_.Feature.uri })) {
        $parsed = Get-FeatureBlocks $group.Name
        if (-not $parsed -or -not $parsed.Background) { continue }
        $testKeys = @($group.Group | Where-Object { $_.Matches.Count -eq 1 } | ForEach-Object { $_.Matches[0].jira.key } | Sort-Object -Unique)
        if ($testKeys.Count -eq 0) { continue }
        try {
            $preKeys = Get-PreconditionKeys $Token $testKeys
            $note = $(if ($preKeys.Count -eq 1) { "reutilizavel" } else { "NAO reutilizavel: preciso de exatamente uma" })
            Write-Host "[dry-run] Background de $($group.Name): Pre-Conditions $(if ($preKeys.Count) { $preKeys -join ', ' } else { 'nenhuma' }) ($note)"
        } catch {
            Write-Warn "[dry-run] Nao consegui ler as Pre-Conditions de $($group.Name): $($_.Exception.Message)"
        }
    }
}

function Write-PlanSummary($Plan, [string]$Prefix) {
    foreach ($item in $Plan.Items) {
        $names = ($item.Blocks | ForEach-Object { "'$($_.Name)'" }) -join ", "
        $pre = $(if ($item.Precondition) { " (Background = Pre-Condition $($item.Precondition), reutilizada)" } else { "" })
        Write-Host "$Prefix  $($item.Uri): $($item.Blocks.Count) Tests: $names$pre"
    }
}

# Importa as copias parciais (/import/feature). Devolve as chaves criadas e os uris importados.
# Uma falha deixa um aviso e passa a feature seguinte; nunca para o script.
function Invoke-CreateMissingTests([string]$Token, $Plan) {
    $created = @()
    $imported = @()
    $dir = Join-Path ([System.IO.Path]::GetTempPath()) ("xray-new-tests-" + [guid]::NewGuid().ToString("N"))
    try {
        foreach ($item in $Plan.Items) {
            $relative = ($item.Uri -replace '^classpath:', '') -replace '^features/', ''
            $file = Join-Path $dir $relative
            New-Item -ItemType Directory -Force -Path (Split-Path $file) | Out-Null
            [System.IO.File]::WriteAllText($file, (New-PartialFeature $item), $utf8)
            Write-Host "A criar $($item.Blocks.Count) Tests de $($item.Uri) ..."
            try {
                $r = Invoke-CurlPost $Token "$XrayBaseUrl/import/feature?projectKey=$ProjectKey" @("-F", "file=@$file")
            } catch {
                $r = [pscustomobject]@{ Status = 0; Body = $_.Exception.Message }
            }
            Write-Host "  -> HTTP $($r.Status) $($r.Body)"
            $resp = $null
            try { $resp = $r.Body | ConvertFrom-Json } catch { $resp = $null }
            $keys = @($resp.updatedOrCreatedTests | ForEach-Object { $_.key } | Where-Object { $_ })
            $created += $keys
            $errors = @($resp.errors | Where-Object { $_ })
            if ($r.Status -lt 200 -or $r.Status -ge 300 -or $errors.Count -gt 0 -or -not $resp) {
                Write-Warn "O Xray nao criou os Tests de $($item.Uri) (HTTP $($r.Status) $($errors -join '; ')): esses cenarios ficam fora."
                continue
            }
            $imported += $item.Uri
            $otherPre = @($resp.updatedOrCreatedPreconditions | ForEach-Object { $_.key } | Where-Object { $_ -and $_ -ne $item.Precondition })
            if ($item.Precondition -and $otherPre.Count -gt 0) {
                Write-Warn "Ao criar os Tests de $($item.Uri) o Xray criou a Pre-Condition $($otherPre -join ', ') em vez de reutilizar $($item.Precondition): confirma no Jira e apaga a duplicada."
            }
        }
    } finally {
        Remove-Item -Recurse -Force $dir -ErrorAction SilentlyContinue
    }
    return [pscustomobject]@{ Created = $created; Imported = $imported }
}

# Tests Cucumber ligados a uma story dos .feature mas cujo nome ja nao e o de nenhum cenario
# dessa story: cenario renomeado ou apagado. So sao listados, nunca alterados.
function Get-OrphanTests($Links, $Tests) {
    $expected = @{}
    foreach ($link in $Links) {
        foreach ($story in $link.Stories) {
            if (-not $expected.ContainsKey($story)) { $expected[$story] = New-Object 'System.Collections.Generic.HashSet[string]' }
            [void]$expected[$story].Add($link.Summary)
        }
    }
    $orphans = @()
    foreach ($test in $Tests) {
        $stories = @(Get-LinkedIssueKeys $test | Where-Object { $expected.ContainsKey($_) })
        if ($stories.Count -eq 0) { continue }
        if (@($stories | Where-Object { $expected[$_].Contains($test.jira.summary) }).Count -eq 0) { $orphans += $test }
    }
    return ,$orphans
}

# Resumo do job no GitHub (GITHUB_STEP_SUMMARY); fora do CI nao faz nada
function Add-JobSummary([string]$Text) {
    if ($env:GITHUB_STEP_SUMMARY) { Add-Content -Path $env:GITHUB_STEP_SUMMARY -Value $Text }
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
        $tests = Get-CucumberTests $token
        $links = Get-ScenarioLinks $report $tests

        $created = @()
        $wouldCreate = @()
        $wouldCreateTests = 0
        if ($CreateMissingTests) {
            $plan = $null
            try {
                $plan = Get-MissingTestsPlan $links $token
            } catch {
                Write-Warn "Nao consegui preparar a criacao dos Tests em falta ($($_.Exception.Message)); sigo so com os Tests que ja existem."
            }
            if ($DryRun) { Show-BackgroundPreconditions $links $token }
            if ($plan) {
                foreach ($b in $plan.Blocked) {
                    Write-Warn "Nao crio os Tests em falta de $($b.Uri): $($b.Reason)."
                }
                if ($plan.TestCount -gt $MaxNewTests) {
                    Write-Warn ("Seriam criados $($plan.TestCount) Tests, mais do que o limite de $MaxNewTests por execucao: " +
                        "nao criei nenhum. Confirma que nao e um erro e corre o script com -MaxNewTests maior.")
                } elseif ($plan.TestCount -gt 0 -and $DryRun) {
                    Write-Host "[dry-run] Criaria $($plan.TestCount) Tests (so os cenarios sem Test):"
                    Write-PlanSummary $plan "[dry-run]"
                    $wouldCreateTests = $plan.TestCount
                    # numa corrida a serio estes cenarios ficariam ligados aos Tests criados: nao sao "de fora"
                    $wouldCreate = @($plan.Items | ForEach-Object { $_.Links })
                    $links = @($links | Where-Object { $wouldCreate -notcontains $_ })
                    Write-Host "[dry-run] $($wouldCreate.Count) resultados desses cenarios entrariam na Test Execution."
                } elseif ($plan.TestCount -gt 0) {
                    Write-Host "A criar $($plan.TestCount) Tests (so os cenarios sem Test):"
                    Write-PlanSummary $plan ""
                    $creation = Invoke-CreateMissingTests $token $plan
                    $created = $creation.Created
                    $planned = @($plan.Items | Where-Object { $creation.Imported -contains $_.Uri } |
                            ForEach-Object { $_.Links } | ForEach-Object { "$($_.Feature.uri)#$($_.Block.Line)" } | Sort-Object -Unique)
                    # o Jira pode demorar uns segundos a indexar os Tests acabados de criar
                    for ($attempt = 1; $planned.Count -gt 0 -and $attempt -le 6; $attempt++) {
                        if ($attempt -gt 1) { Start-Sleep -Seconds 5 }
                        $tests = Get-CucumberTests $token
                        $links = Get-ScenarioLinks $report $tests
                        $stillMissing = @($links | Where-Object { $_.Block -and $planned -contains "$($_.Feature.uri)#$($_.Block.Line)" -and $_.Matches.Count -eq 0 })
                        if ($stillMissing.Count -eq 0) { break }
                    }
                    # confirmacao: cada cenario criado tem de ter exatamente um Test
                    $duplicated = @($links | Where-Object { $_.Block -and $planned -contains "$($_.Feature.uri)#$($_.Block.Line)" -and $_.Matches.Count -ge 2 })
                    if ($duplicated.Count -gt 0) {
                        $dupList = ($duplicated | ForEach-Object { "$($_.Label): $(($_.Matches | ForEach-Object { $_.jira.key }) -join ', ')" } | Sort-Object -Unique) -join "`n  "
                        Write-Warn "Depois de criar os Tests, ha cenarios com mais de um Test (duplicados): ficam fora da Test Execution. Apaga os Tests a mais no Jira:`n  $dupList"
                    }
                }
            }
        }

        $selection = Select-LinkedScenarios $report $links
        $report = $selection.Report
        $orphans = Get-OrphanTests @($links + $wouldCreate) $tests

        $summaryLines = @("### Xray")
        if ($DryRun) {
            $summaryLines += "- Tests que seriam criados: $wouldCreateTests (dry-run, nada foi criado)"
        } else {
            $summaryLines += "- Tests criados: $(if ($created.Count) { ($created | ForEach-Object { "[$_]($JiraBaseUrl/browse/$_)" }) -join ', ' } else { 'nenhum' })"
        }
        $summaryLines += "- Cenarios ligados aos seus Tests: $($selection.Kept + $wouldCreate.Count)"
        $summaryLines += "- Cenarios ainda sem um Test unico (fora da Test Execution): $($selection.Skipped.Count)"
        $summaryLines += @($selection.Skipped | ForEach-Object { "  - ``$($_.Label)``" })
        if ($orphans.Count -gt 0) {
            $summaryLines += "- Tests sem cenario (cenario renomeado ou apagado? so listados, nada foi alterado): $($orphans.Count)"
            $summaryLines += @($orphans | ForEach-Object { "  - [$($_.jira.key)]($JiraBaseUrl/browse/$($_.jira.key)) '$($_.jira.summary)'" })
            Write-Host "Tests sem cenario (cenario renomeado ou apagado?): $(($orphans | ForEach-Object { "$($_.jira.key) '$($_.jira.summary)'" }) -join ', ')"
        }
        Add-JobSummary ($summaryLines -join "`n")

        if ($selection.Skipped.Count -gt 0) {
            $skippedList = ($selection.Skipped | ForEach-Object { $_.Label }) -join "`n  "
            Write-Warn "$($selection.Skipped.Count) cenarios sem um Test unico no Xray ficam fora desta Test Execution (ver o resumo do job e AGENTS.md):`n  $skippedList"
        }
        if ($selection.Kept -eq 0 -and -not $DryRun) {
            throw "Nenhum cenario tem Test no Xray: nao criei nenhuma Test Execution, os resultados nao chegaram ao Xray."
        }
    }

    if ($DryRun) {
        Write-Host "[dry-run] info.json que seria enviado:`n$info"
        if ($sprint) { Write-Host "[dry-run] A Test Execution seria movida para o sprint '$($sprint.name)' (id $($sprint.id))." }
        if ($jiraHeaders) { Test-BoardShowsTestExecutions $jiraHeaders }
        $sprintText = $(if ($sprint) { "e move-la-ia para o sprint '$($sprint.name)'" } else { "sem sprint" })
        Add-JobSummary "- Test Execution (dry-run): criaria '$summary' $sprintText; nada foi criado."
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
    $executionKey = $null
    try { $executionKey = ($r.Body | ConvertFrom-Json).key } catch { $executionKey = $null }
    if (-not $executionKey) { throw "O Xray respondeu HTTP $($r.Status) mas sem a chave da Test Execution: nao sei se os resultados chegaram." }
    Write-Host "Test Execution criada: $executionKey ($JiraBaseUrl/browse/$executionKey)" -ForegroundColor Green
    Add-JobSummary "- Test Execution: [$executionKey]($JiraBaseUrl/browse/$executionKey) - $summary"

    # Confirmacao: a Test Execution tem de ter um resultado por cada Test enviado
    $sentTests = @($report | ForEach-Object { $_.elements } | ForEach-Object { $_.tags } |
            ForEach-Object { $_.name } | Where-Object { $_ -like "@TEST_*" } | Sort-Object -Unique).Count
    $found = Get-TestExecutionTestCount $token $executionKey $sentTests
    if ($found -ne $sentTests) {
        throw "A Test Execution $executionKey tem $found Tests no Xray, mas foram enviados resultados de ${sentTests}: os resultados nao chegaram todos."
    }
    Write-Host "Confirmado no Xray: $executionKey tem os $sentTests Tests enviados." -ForegroundColor Green
    Add-JobSummary "- Confirmado no Xray: $sentTests Tests na Test Execution"

    if ($sprint -and (Move-IssueToSprint $jiraHeaders $sprint $executionKey)) {
        Add-JobSummary "- Sprint: $($sprint.name)"
    } elseif ($sprint) {
        Add-JobSummary "- Sprint: nao consegui mover a Test Execution para '$($sprint.name)' (ver o log)"
    } else {
        Add-JobSummary "- Sprint: nenhum (sem sprint ativo ou sem acesso ao Jira)"
    }
}

Write-Host "Concluido. Verifica no Jira: Xray -> Test Repository e Test Executions." -ForegroundColor Green

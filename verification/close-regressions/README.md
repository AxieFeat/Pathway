# Проверка закрытия соединений Pathway

Запускайте из чистой рабочей копии кандидата `5b1db300a56a097101f13b2f46f88e7b04af6e1b`.
Скрипт остаётся в отдельной ветке проверки. Нужен Python 3.9+.
Сначала сверьте исходники с закреплённой квитанцией прежней приёмки.

```powershell
$workspace = 'E:\Projects\Aurora-workspace'
$gate = "$workspace\worktrees\Pathway-close-qa-gate\verification\close-regressions\verify.py"
$receipt = "$workspace\evidence\Pathway-project-layout-qualification-01\qualification.json"
$qa = New-Item -ItemType Directory -Path (Join-Path "$workspace\evidence" ("Pathway-close-" + [guid]::NewGuid()))
python -B $gate --candidate . --receipt $receipt --source-only
if ($LASTEXITCODE) { throw 'Проверка исходников не прошла' }
$marker = New-Item -ItemType File -Path (Join-Path $qa.FullName 'before-check')
.\gradlew.bat --offline --no-daemon --no-build-cache --rerun-tasks -Pkotlin.js.yarn=false clean check
if ($LASTEXITCODE) { throw 'Сбой Gradle' }
$proof = python -B $gate --candidate . --receipt $receipt --reports-after $marker.FullName
if ($LASTEXITCODE) { throw 'Неполные или ошибочные отчёты' }
$proof | Set-Content -Encoding utf8 (Join-Path $qa.FullName 'xml-check.json')
```

Запуск Gradle предназначен для отдельного окна QA с разрешённым локальным транспортом.
Сохраните команду, код возврата, журнал и XML вместе. Метка проверяет время изменения
файлов. Сама по себе она не удостоверяет происхождение отчётов.

Ожидаются 45 XML и 155 успешных результатов. У session по 44 на JVM и Wasm/Node,
у testkit по 3, у websocket-jvm 47, у websocket-testkit-jvm 14. Режим
`--source-only` перечисляет методы без проверки исполнения. В режиме `xml-verified`
сверяются имена методов, классы, задачи, счётчики и отсутствие пропусков и дублей.

Для диагностики отдельно, до полного прогона, можно выполнить следующие команды.

```powershell
.\gradlew.bat --offline :pathway-websocket-jvm:test --tests pathway.websocket.DisconnectFailureTest --tests pathway.websocket.CloseAcknowledgementTest
.\gradlew.bat --offline :pathway-websocket-jvm:test --tests pathway.websocket.LoopbackTransportTest --tests pathway.websocket.VerifiedTlsTest --tests pathway.websocket.TrackedSecureWriterTest --tests pathway.websocket.reconnect.ReconnectLoopbackTest
.\gradlew.bat --offline :pathway-websocket-testkit-jvm:test --tests pathway.testkit.network.SecureRelayFlowTest --tests pathway.testkit.network.SecureRelayRecoveryTest
```

Первая команда проверяет обработку внедрённых ошибок через прокси Session. Остальные
используют реальные локальные сокеты. Выборочный запуск заменяет XML соответствующей
задачи. После него повторите полный прогон. Для новой публикации используйте отдельное
хранилище Maven, сохраните старые 44 файла без изменений и отдельно проверьте потребителей.

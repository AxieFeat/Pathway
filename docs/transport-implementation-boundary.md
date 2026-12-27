# Граница JVM-адаптера

**Статус:** кандидат `4654b20` проверен локальной штатной сборкой JVM/Wasm и независимым бинарным потребителем. Артефакты собраны только в отдельный локальный staging `0.1.0-transport.4654b20`; внешней публикации нет. База сравнения — `267b74498d59fb5df512fa7023f29c49957b7824`. Подробности и границы доказательства — [аудит](../audit/023-qualify-transport-implementation-namespace.md).

## Пакеты и ответственность

- `pathway.session` — переносимые каналы, аренда буферов и квоты. `pathway.session.schedule` — политика владельца, приоритеты, замена ещё не переданного значения и кредит. `pathway.session.reconnect` — ограниченная переносимая политика повторов. Они не зависят от backend или формата прикладного сообщения.
- `pathway.websocket` — поддерживаемые публичные контракты JVM: JvmWebSocketClient, JvmWebSocketServer, SocketOptions, SocketPeer, SocketUsage, TerminationOrigin, TrackedOffer, TrackedSocketPeer, TrackedWebSocketClient, TrackedWebSocketServer, TrackedWriteLimits, TrackedWriteState, TrackedWriteTicket, TrackedWriterUsage, TransportTermination. Ни одно их полное имя не меняется. Фабрики внутри модуля выбирают конкретную реализацию.
- `pathway.websocket.jetty` — внутренняя реализация. BinaryAssembler, EngineAction, JettyClient, JettyConfiguration, JettyPeer, JettyReadEvents, JettyServer, NativeBinaryWriter, NativeWriteLedger, PeerState, PendingUpgrade, SocketHub, TrackedDelivery, TrackedJettyPeer, TrackedPeerState, TrackedWrite, DialFailureClassifier. `SocketHub` владеет допуском и сериализацией состояния, поэтому формальная разбивка связанных типов на read/write/lock-пакеты сейчас разрезала бы один жизненный цикл. Перенос целиком сохраняет блокировку, порядок вызовов, выдачу и возврат кредитов.
- `pathway.websocket.reconnect` — публичный контроллер, результат и исключение, внутренние ReconnectRun/таймеры. Только классификатор, зависящий от Jetty, переносится внутрь адаптера. Ни один публичный reconnect-контракт не меняется.
- Testkit остаётся отдельным модулем. Не превращать локальное управление задержкой TCP в production proxy.

## ABI и ограничения

Поддерживаемые Kotlin/JVM и Java API сохраняют исходные полные имена и декларации. Старые бинарники, использующие **внутренние** Kotlin-типы через Java/reflection, не получают прежние имена этих классов: Kotlin internal на JVM не равен скрытому пакетному классу. Это намеренный разрыв неподдерживаемой поверхности. Не добавлять публичные compatibility aliases и не объявлять полную бинарную совместимость на основании перемещения файлов. Старую координату артефакта не переиздавать.

Jetty остаётся implementation dependency JVM-адаптера, без изменения версии или конфигурации. Это не решение о смене транспорта или о поддержке UDP/QUIC/browser. Выбор Netty или другого backend требует самостоятельного решения с сопоставимыми измерениями, реальными TLS/fragmentation/cancel/backpressure тестами и соблюдением portable API. Больше пакетов само по себе не даёт производительности.

## Приёмка

| Проверка | Доказательство |
|---|---|
| Точное изменение исходников | `python -B verification/transport-packages/verify_namespace.py` из полного checkout с историей базы. Сравнение тела **всех** 58 Kotlin-исходников JVM-адаптера, точные импорты, пакетная карта, отрицательные пробы пропавшего импорта, перемещения публичного типа, изменения тела, утечки engine-типа и пропавшего контракта. `python -B verification/preflight.py` отдельно проверяет ограниченную часть правил исходников. |
| Сборка | Чистый `check`: 59 из 59 задач, 141 тест JVM/Wasm и сетевых loopback/TLS/reconnect без ошибок и пропусков. Настроенный Detekt: 125 файлов, положительный и отрицательный контрпримеры прошли. |
| JVM ABI | Для старого проверенного JAR и свежего локального stage `javap -public -s` дал точное совпадение 18 поддерживаемых публичных корней и их 28 class-файлов (включая nested/companion), всех 55 class-файлов session и одного testkit. 36 бинарных имён меняются исключительно внутри 17 перемещённых внутренних семейств. Jetty и конкретные типы реализации отсутствуют в поддерживаемых сигнатурах. |
| Внешний потребитель | Отдельный consumer без project dependencies выбрал новые staged JVM и Wasm варианты; оба common-теста прошли. Старые Java/Kotlin бинарники, скомпилированные один раз против прежних JAR, успешно запущены на старом и новом артефакте. Jetty отсутствует в фактическом compile graph потребителя. Отдельная отрицательная проба отсутствующего/подменённого stage пока не выполнена. |
| Жизненный цикл | Выполнить реальные проверки отмены незавершённого upgrade, удержанной native записи, просроченного lease, последующего reconnect. Дополнить управляемой задержкой фактического native disconnect после отмены и замером независимого числа действительных сокетов при capacity=1; отдельная проверка блокирующего inline callback таймера. До воспроизведения это риски, не доказанные дефекты. |

Дальнейшие задачи по стилю (полные KDoc исключений, именованные limits/error constants, AST/Detekt negative fixtures для local function, Unit-expression и скобок) должны выполняться предметными коммитами. Нельзя отключать правила, сокращать KDoc ради ограничения 199 строк или считать механический grep доказательством всех требований.

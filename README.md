# Pathway

Переносимая библиотека для передачи ограниченных по размеру бинарных сообщений. Компонент session отвечает за владение кадрами, очереди, backpressure и закрытие; testkit проверяет контракты с изолированным endpoint. Содержимое сообщений и правила приложения библиотеке неизвестны.

Начальный build increment даёт JVM и wasmJs-артефакты, а не готовый WebSocket engine. JDK 25, Gradle Wrapper 9.9.4, Kotlin 2.4.21. Публикация по умолчанию локальна: `./gradlew publishAllPublicationsToStagingRepository` или `-PstagingRepository=<абсолютный каталог>`. Координаты: `pathway.messaging:pathway-session` и `pathway.messaging:pathway-testkit`. См. [правила](AGENTS.md). Доступ к внешним системам для release не требуется и не разрешается самим этим шагом.

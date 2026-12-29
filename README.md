# HibernateHabr: пирамида тестирования

Приложение по расписанию разбирает статьи с Habr (jsoup) и сохраняет их через Hibernate в PostgreSQL: публикации, авторов, категории и комментарии первого уровня.

Стек: Java 17, Maven, Hibernate ORM 7.4, PostgreSQL 16, jsoup, Lombok, Logback. Тесты: JUnit 5, Mockito, AssertJ, H2, JaCoCo.

## Структура проекта

```
src/main/java/ru/habr/hibernate/example/
├── Main.java, Application.java   точка входа и сборка зависимостей
├── HabrSyncTask.java             одна итерация: парсинг и сохранение
├── SyncScheduler.java            запуск задачи по расписанию
├── dto/                          данные, полученные парсером
├── entity/                       Publication, Info, Author, Category, Comment
├── mapper/                       преобразование DTO в сущности и их обновление
├── parser/                       HabrParser, JsoupHabrParser, DocumentLoader
├── repository/                   доступ к БД
└── service/                      синхронизация и управление транзакциями
src/test/
├── java/ru/habr/hibernate/example/
│   ├── mapper/        модульные тесты маппера
│   ├── service/       модульные тесты сервисов
│   ├── integration/   интеграционные тесты с H2
│   ├── parser/        тесты парсера на сохранённом HTML
│   └── scheduler/     тесты планировщика
└── resources/         hibernate.cfg.xml для H2, parser/*.html
```

## Что выполнено

| Уровень | Что проверяется | Тестов | Описание |
|---|---|---|---|
| Модульные: маппер | поля, двусторонние связи, сохранение первичных ключей | 23 | [mapper](src/test/java/ru/habr/hibernate/example/mapper/README.md) |
| Модульные: сервисы | вставка, обновление без дубликатов, commit и rollback | 59 | [service](src/test/java/ru/habr/hibernate/example/service/README.md) |
| Интеграционные (H2) | вставка, повторная синхронизация, откат | 20 | [integration](src/test/java/ru/habr/hibernate/example/integration/README.md) |
| Парсер | разбор HTML без обращения к сети | 24 | [parser](src/test/java/ru/habr/hibernate/example/parser/README.md) |
| Планировщик | периодичность и устойчивость к сбоям | 4 | [scheduler](src/test/java/ru/habr/hibernate/example/scheduler/README.md) |
| **Всего** | | **130** | |

Отличия от формулировок задания:

- Роль `ArticleMapper` выполняет `PublicationMapper` (тест называется `ArticleMapperTest`).
- Управление транзакцией вынесено из `HabrSyncService` в `TransactionRunner`. Поэтому моки `SessionFactory`, `Session`, `Transaction` используются в `TransactionRunnerTest`.
- Каждая статья сохраняется в отдельной транзакции: ошибка в одной не отменяет остальные.
- Дополнительный тест (*) на `equals`/`hashCode` в `HashSet` не реализован.

## Запуск приложения

1. Запустить базу: `docker compose up -d`. PostgreSQL будет доступен на порту 5433.
2. Запустить класс `ru.habr.hibernate.example.Main` из IDE.
3. Остановить приложение (Ctrl+C или кнопка Stop), затем базу: `docker compose down`.

Синхронизация запускается сразу, следующие запуски идут через 1 минуту после завершения предыдущего. Параметры подключения заданы в `src/main/resources/hibernate.cfg.xml` и должны совпадать с `docker-compose.yml`. Логи пишутся в папку `logs/`.

## Запуск тестов

```
mvn clean test
```

PostgreSQL, Docker и доступ к Habr для тестов не нужны. Отчёт JaCoCo: `target/site/jacoco/index.html`.

## Покрытие кода

Данные отчёта JaCoCo от 28.12.2026.

| Пакет | Строки | Инструкции | Ветви |
|---|---|---|---|
| service | 100% | 100% | 87,5% |
| mapper | 100% | 100% | 50% (1 из 2) |
| dto | 100% | 100% | нет ветвей |
| parser | 79,0% | 83,0% | 63,6% |
| repository | 62,8% | 54,5% | 0% (0 из 2) |
| корневой пакет | 55,2% | 42,0% | 40,0% |
| entity | 37,2% | 32,9% | 14,3% |
| **Весь проект** | **76,5%** | **74,4%** | **48,7%** |

`Application` и `Main` тестами не покрыты. В `entity` не покрыта значительная часть `equals`/`hashCode` и вспомогательных методов связей.

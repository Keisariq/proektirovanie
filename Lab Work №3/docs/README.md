# Лабораторная работа №3. Принципы проектирования на уровне методов и классов

## Титульный блок

| Поле | Значение |
|---|---|
| **Учащийся** | Суворов Егор Андреевич |
| **Группа** | РИС-23-4 |
| **Вариант** | 14 - Система стандартизированного тестирования школ округа |
| **Ссылка на работу №1** | [<ссылка>](https://github.com/Keisariq/proektirovanie/tree/main/Lab%20Work%20%E2%84%961) |
| **Ссылка на работу №2** | [<ссылка>](https://github.com/Keisariq/proektirovanie/tree/main/Lab%20Work%20%E2%84%962) |
| **Хранилище** | [<ссылка на GitHub>](https://github.com/Keisariq/proektirovanie) |
| **Выбранный вариант использования** | UC-01 [FR-01, FR-02] Отправить тест на проверку |

**Тема:** Использование принципов проектирования на уровне методов и классов.

**Цель:** Получить опыт проектирования и реализации модулей с использованием принципов KISS, YAGNI, DRY, SOLID и других.

---

## Краткое описание выбранного варианта использования

Учащийся завершает тест в центре тестирования, и клиент отправляет ответы на сервер. Это самый насыщенный деловой логикой сценарий среди тех, что обслуживает контейнер Test Delivery Service: проверка допуска устройства (FR-02), поиск сессии, правила времени (допуск 30 секунд, после него берутся только автосохранённые черновики), слияние черновиков и ответов запроса, проверка ответов по типам вопросов, защита от повторной отправки, сохранение и публикация события для Scoring Worker. В сценарии участвуют компоненты TestSessionController, CenterDeviceValidator, SubmissionService, TestSession, четыре репозитория и SubmissionEventPublisher.

---

## Оглавление

1. [Диаграмма контейнеров](#1-диаграмма-контейнеров)
2. [Диаграмма компонентов](#2-диаграмма-компонентов)
3. [Диаграмма последовательностей](#3-диаграмма-последовательности)
4. [Модель базы данных](#4-модель-базы-данных)
5. [Применение основных принципов разработки](#5-применение-основных-принципов-разработки)
6. [Дополнительные принципы разработки](#6-дополнительные-принципы-разработки)
7. [Запуск и проверка](#7-запуск-и-проверка)

---

## 1. Диаграмма контейнеров

Диаграмма из работы №2 (C4-L2). Красной рамкой выделен контейнер **Test Delivery Service**, для которого далее показан код.

![Диаграмма контейнеров](./02-containers-lab3.png)

Исходник: [`02-containers.puml`](./02-containers.puml). Детализируется контейнер Test Delivery Service (Java 21 / Spring Boot 3 в архитектуре; в срезе реализован на чистой Java 21, см. п. 5.2).

---

## 2. Диаграмма компонентов

Диаграмма из работы №2 (C4-L3). Красной рамкой выделены компоненты, реализованные в коде. Не выделен только TestSessionService (автосохранение, FR-03): он не нужен для выбранного варианта использования.

![Диаграмма компонентов](./03-components-lab3.png)

Исходник: [`03-components-test-delivery.puml`](./03-components-test-delivery.puml). Пути ниже даны относительно `src/main/java/ru/district/testing/delivery/`.

| № | Компонент | Роль | Функциональное требование | Файл с кодом |
|---|---|---|---|---|
| [1] | `TestSessionController` | Контроллер | FR-01 | `api/TestSessionController.java` |
| [2] | `CenterDeviceValidator` | Предметная область (доменная служба) | FR-02 | `domain/CenterDeviceValidator.java` |
| [4] | `SubmissionService` | Служба приложения | FR-01 | `application/SubmissionService.java` |
| [5] | `TestSession` | Предметная область (агрегат) | FR-01, FR-03 | `domain/TestSession.java` |
| [6] | `TestDefinitionRepository` | Хранилище (PostgreSQL) | FR-01 | `domain/TestDefinitionRepository.java`, `infrastructure/InMemoryTestDefinitionRepository.java` |
| [7] | `RegisteredDeviceRepository` | Хранилище (PostgreSQL) | FR-02 | `domain/RegisteredDeviceRepository.java`, `infrastructure/InMemoryRegisteredDeviceRepository.java` |
| [8] | `AnswerDraftRepository` | Хранилище (Redis) | FR-03 | `domain/SessionReader.java`, `domain/SessionWriter.java`, `infrastructure/InMemoryAnswerDraftRepository.java` |
| [9] | `SubmissionRepository` | Хранилище (PostgreSQL) | FR-01 | `domain/SubmissionRepository.java`, `infrastructure/InMemorySubmissionRepository.java` |
| [10] | `SubmissionEventPublisher` | События (RabbitMQ) | FR-01, FR-04 | `application/SubmissionEventPublisher.java`, `infrastructure/ConsoleEventPublisher.java` |

Уточнение к работе №2: компонент `AnswerDraftRepository` хранит в Redis состояние сессии вместе с черновиками, поэтому через него сервис читает сессию и записывает её итоговый статус.

---

## 3. Диаграмма последовательности

Показан вариант использования UC-01 [FR-01, FR-02]: клиент → API Gateway → контроллер → служба → предметная область → хранилища → базы данных и брокер → ответ. Для каждого вызова указан метод с параметрами, участники — компоненты из работы №2 и контейнеры хранилищ.

![Диаграмма последовательности](./sequence.png)

Исходник: [`sequence.mmd`](./sequence.mmd) (Mermaid).

**Пояснения к сценарию:**

Клиент отправляет `POST /sessions/:sessionId/submit`, шлюз передаёт запрос контроллеру. Первая точка ветвления (`alt`) — допуск устройства: если оно не зарегистрировано в центре тестирования, клиент получает 403, и дальше ничего не вызывается. Вторая — поиск сессии в Redis: нет сессии — 404. Затем служба загружает определение теста и вызывает `TestSession.submit`: внутри блока `opt` показано правило таймаута (после окончания времени и 30 секунд допуска берутся только автосохранённые черновики). Третья ветвь `alt` — отказ предметной области (повторная отправка → 409, неизвестный вопрос или некорректный ответ → 422). В успешной ветви служба сохраняет отправку в PostgreSQL, фиксирует статус сессии в Redis, публикует событие `TestSubmitted` в RabbitMQ и возвращает клиенту 201 с квитанцией.

---

## 4. Модель базы данных

В работе №2 основным хранилищем выбран PostgreSQL 16, поэтому схема спроектирована для него. Модель содержит 14 сущностей; нотация Crow's Foot, у атрибутов указаны тип, обязательность (`NOT NULL` / `NULL`), уникальность (`UK`) и ключи (`PK`, `FK`).

![Модель базы данных](./db-erd.png)

Исходник: [`db-erd.mmd`](./db-erd.mmd) (Mermaid `erDiagram`).

**Пояснения:**

Ядро модели — цепочка `TEST → TEST_SESSION → SUBMISSION → ANSWER → GRADING_ASSIGNMENT` и `SUBMISSION → RESULT`: сессия порождает не более одной отправки (связь `0..1`, `UNIQUE(session_id)` защищает от повторной отправки на уровне БД), в отправке один и более ответов (`1..*`), а ручная проверка существует только для ответов на короткие вопросы и эссе (`0..1`). Связь «родитель — учащийся» многие-ко-многим (`*..*`) разложена через таблицу `PARENT_STUDENT`. Все роли (оценщик, администратор, учитель, родитель, координатор) хранятся в одной таблице `APP_USER`, что упрощает блокировку учётных записей (FR-13) и журнал аудита изменений оценок (`AUDIT_LOG`, FR-14). Школа у центра тестирования необязательна (`0..1`), потому что часть центров находится вне школ.

---

## 5. Применение основных принципов разработки

Код: `src/main/java/ru/district/testing/delivery/`, тесты: `src/test/java/ru/district/testing/delivery/SelfTests.java`. Язык — Java 21, внешних библиотек нет.

### 5.1 KISS — «делай проще»

**Где:** `domain/TestSession.java`, `api/TestSessionController.java`.

```java
public ApiResponse submit(SubmitRequest request) {
    try {
        deviceValidator.ensureAllowed(request.deviceId());
        SubmissionReceipt receipt = submissionService.submit(
                new SubmitTestCommand(request.sessionId(), request.answers()));
        return new ApiResponse(201, receipt);
    } catch (SubmissionRejectedException e) {
        return new ApiResponse(e.reason().httpStatus(),
                Map.of("error", e.reason().name(), "message", e.getMessage()));
    }
}
```

**Что даёт:** Контроллер состоит из одного `try/catch`: все бизнес-отказы — это одно исключение с причиной, поэтому не нужна иерархия исключений и отдельная обработка каждого случая. Правила в `TestSession.submit` записаны линейно, защитными проверками, без паттерна «Состояние» или библиотек конечных автоматов, хотя у сессии всего два статуса.

### 5.2 YAGNI — «не понадобится — не делай»

**Где:** `infrastructure/` и состав среза: сознательно не реализовано то, что не нужно для UC-01.

```java
/** Замена Redis 7 на время реализации среза (YAGNI). */
public final class InMemoryAnswerDraftRepository implements SessionReader, SessionWriter {
    private final Map<String, TestSession> store = new ConcurrentHashMap<>();
    ...
}
```

**Что даёт:** Нет адаптеров JPA, Redis и RabbitMQ, нет Spring Boot, обобщённого `Repository<T>`, повторных попыток публикации и паттерна Transactional Outbox, а также автосохранения (FR-03) и оценки (FR-04 – FR-08): всё это относится к другим сценариям или к следующей итерации. В срез не добавлены лимит попыток, пауза теста и подсчёт баллов. Срез собирается без зависимостей, и доменную логику можно проверить тестами за секунды. Известное ограничение: если публикация события упадёт после сохранения отправки, событие потеряется; это решается Outbox, когда понадобится.

### 5.3 DRY — «не повторяйся»

**Где:** `domain/RejectionReason.java`, `domain/TextLengthValidator.java`, `domain/QuestionType.java`.

```java
public enum RejectionReason {
    DEVICE_NOT_ALLOWED(403), SESSION_NOT_FOUND(404), ALREADY_SUBMITTED(409),
    UNKNOWN_QUESTION(422), INVALID_ANSWER(422);
    private final int httpStatus;
    ...
}

// Один класс на два типа вопросов, различается только лимит:
new TextLengthValidator(QuestionType.SHORT_TEXT, 500),
new TextLengthValidator(QuestionType.ESSAY, 20_000)
```

**Что даёт:** Соответствие «причина отказа → HTTP-статус» записано один раз, контроллер не содержит цепочки `if` по статусам. Проверка длины для короткого ответа и эссе — один класс. Признак «нужна ручная проверка» хранится в `QuestionType.requiresManualGrading()` и больше нигде не дублируется.

### 5.4 SRP — принцип единственной ответственности

**Где:** `api/TestSessionController.java`, `domain/CenterDeviceValidator.java`, `application/SubmissionService.java`, `domain/TestSession.java`, `application/SubmissionEventPublisher.java`.

```java
Submission submission = session.submit(command.answers(), definition, validation,
        clock.instant(), ids.get());      // правила — в TestSession
submissions.save(submission);              // хранение — в репозитории
sessionWriter.save(session);
events.publish(TestSubmittedEvent.from(submission));  // сообщения — в публикаторе
```

**Что даёт:** У каждого класса одна причина для изменения: контроллер меняется при изменении протокола API, `CenterDeviceValidator` — при изменении правил допуска устройств, `TestSession` — при изменении правил отправки, `SubmissionService` — при изменении порядка шагов сценария, публикатор — при смене брокера. `SubmissionService` не содержит ни одного бизнес-правила, только вызовы по порядку.

### 5.5 OCP — принцип открытости/закрытости

**Где:** `domain/AnswerValidation.java`, `domain/AnswerValidator.java`.

```java
public AnswerValidation(List<AnswerValidator> validators) {
    for (AnswerValidator validator : validators) {
        byType.put(validator.supports(), validator);
    }
}

public void validate(Question question, Answer answer) {
    AnswerValidator validator = byType.get(question.type());
    ...
    validator.validate(answer);
}
```

**Что даёт:** Чтобы добавить новый тип вопроса (например, числовой ответ), достаточно новой константы в `QuestionType`, нового класса-валидатора и одной строки в списке в composition root. `AnswerValidation`, `TestSession` и `SubmissionService` не меняются.

### 5.6 LSP — принцип подстановки Барбары Лисков

**Где:** `domain/AnswerValidator.java` (контракт), `infrastructure/AuditingSubmissionRepository.java`, тесты `validatorsHonorContract` и `decoratedRepositoryIsSubstitutable`.

```java
/** Контракт: для корректного ответа возвращает управление молча,
    для некорректного бросает только SubmissionRejectedException(INVALID_ANSWER). */
public interface AnswerValidator { ... }

// Декоратор подставляется вместо любого SubmissionRepository:
AuditingSubmissionRepository audited =
        new AuditingSubmissionRepository(new InMemorySubmissionRepository());
check(f.controller.submit(req(...)).status() == 201, "работает с декоратором");
check(f.controller.submit(req(...)).status() == 409, "и контракт ALREADY_SUBMITTED сохраняется");
```

**Что даёт:** Все валидаторы выполняют один контракт и не бросают неожиданных исключений на «плохих» входных данных (проверено тестом для каждой реализации). Декоратор `AuditingSubmissionRepository` не усиливает предусловия и сохраняет контракт «повторная отправка → ALREADY_SUBMITTED», поэтому служба работает с ним так же, как с обычным репозиторием.

### 5.7 ISP — принцип разделения интерфейсов

**Где:** `domain/SessionReader.java`, `domain/SessionWriter.java`, `domain/RegisteredDeviceRepository.java`.

```java
public interface SessionReader { Optional<TestSession> findSession(String sessionId); }
public interface SessionWriter { void save(TestSession session); }
public interface RegisteredDeviceRepository { boolean isActive(String deviceId); }
```

**Что даёт:** Чтение и запись сессии разделены: компонент, которому нужно только читать (например, будущий мониторинг), не получает права записи. `CenterDeviceValidator` зависит от одного метода `isActive` и не видит административных операций над реестром устройств (они принадлежат Admin & Reporting Service). Одна реализация (`InMemoryAnswerDraftRepository`) при этом может реализовать оба узких интерфейса.

### 5.8 DIP — принцип инверсии зависимостей

**Где:** конструктор `application/SubmissionService.java`, composition root `Main.java`.

```java
public SubmissionService(SessionReader sessionReader, SessionWriter sessionWriter,
                         TestDefinitionRepository definitions, SubmissionRepository submissions,
                         SubmissionEventPublisher events, AnswerValidation validation,
                         Clock clock, Supplier<String> ids) { ... }

// Main.java — единственное место, где выбираются реализации:
SubmissionService service = new SubmissionService(
        sessions, sessions,
        new InMemoryTestDefinitionRepository(Map.of("T-7A", test)),
        new InMemorySubmissionRepository(),
        new ConsoleEventPublisher(), ...
```

**Что даёт:** Служба зависит только от интерфейсов (включая `Clock` и генератор идентификаторов), а реализации подставляются снаружи. Переход на PostgreSQL, Redis и RabbitMQ означает написание новых адаптеров и замену строк в `Main`, а тесты работают с реализациями в памяти и фиксированными часами.

---

## 6. Дополнительные принципы разработки

### 6.1 BDUF — масштабное проектирование прежде всего

**Что это:** Подход, при котором вся архитектура и все требования подробно проектируются до начала разработки.
**Применимость в проекте:** Требования к безопасному хранению оценок согласуют три госоргана, а изменение способа хранения требует их утверждения (FR-15), поэтому поменять схему хранения оценок «на ходу» дорого. Остальные части (интерфейсы, отчёты) заранее подробно описать невозможно: форма отчётов уточняется пользователями.
**Заключение:** отклоняем как общий подход, применяем точечно: модель хранения оценок и журнал аудита (ERD, п. 4, и FR-14 – FR-15) проектируем заранее и полностью, всё остальное — итерациями.

### 6.2 SoC — разделение ответственности

**Что это:** Разделение системы на части, каждая из которых отвечает за свой круг задач.
**Применимость в проекте:** Уже заложено на всех уровнях: контейнеры (приём теста, проверка, отчёты, фоновая оценка), слои внутри сервиса (контроллер → служба → предметная область → репозитории). Это позволяет масштабировать приём ответов отдельно от проверки (NFR-01) и контролировать доступ к оценкам (NFR-02).
**Заключение:** применяем, потому что это основа выбранного service-based стиля и принципов SRP и DIP из п. 5.

### 6.3 MVP — минимально жизнеспособный продукт

**Что это:** Первая версия с минимальным набором функций, достаточным для решения ключевой задачи пользователей.
**Применимость в проекте:** Бюджет проекта защищается каждый финансовый год, поэтому важно быстро показать работающий результат. В первую версию войдут требования Must из ЛР №1: прохождение теста, автооценка, ручная проверка, сводка результатов, отчёты, аудит и утверждение изменений (FR-01 – FR-06, FR-08, FR-09, FR-12, FR-14, FR-15). Should и Could (доступ родителей, явка, блокировка учётных записей, отчёт о расходах) переносятся на следующие итерации.
**Заключение:** применяем: пилот в нескольких школах округа с набором Must даёт обратную связь и аргументы для следующего бюджетного года.

### 6.4 PoC — доказательство концепции

**Что это:** Небольшая реализация для проверки, что рискованная идея технически осуществима.
**Применимость в проекте:** Главные технические риски — одновременная работа 10 000 учащихся (NFR-01) с автосохранением каждые 30 секунд (FR-03), работа на стороннем хостинге и устойчивость брокера. Если они не подтвердятся, придётся менять архитектуру и бюджет.
**Заключение:** применяем для нагрузочного прототипа Test Delivery Service с Redis и RabbitMQ на инфраструктуре провайдера до закупки ресурсов; рабочий срез из этой лабораторной — основа для такого прототипа. Для остальных частей PoC не нужен: технологии стандартные.

---

## 7. Запуск и проверка

Требуется Java 21 (JDK). Сборка и запуск без внешних зависимостей:

```bash
bash scripts/run.sh          # демонстрация: 6 сценариев через контроллер
bash scripts/run-tests.sh    # 30 проверок
```

Результат запуска сохранён в [`docs/run-output.txt`](./docs/run-output.txt):

```text
1. Успешная отправка (Q1 берётся из черновика)
  [AMQP publish] TestSubmitted TestSubmittedEvent[submissionId=df932758, sessionId=S-1, ...]
  -> HTTP 201 SubmissionReceipt[submissionId=df932758, ..., answeredCount=3, totalQuestions=3]
2. Повторная отправка той же сессии
  -> HTTP 409 {error=ALREADY_SUBMITTED, message=Сессия S-1 уже отправлена}
3. Устройство не из центра тестирования
  -> HTTP 403 {error=DEVICE_NOT_ALLOWED, ...}
4. Неизвестная сессия
  -> HTTP 404 {error=SESSION_NOT_FOUND, ...}
5. Ответ на вопрос не из этого теста
  -> HTTP 422 {error=UNKNOWN_QUESTION, ...}
6. Некорректный ответ (два варианта сразу)
  -> HTTP 422 {error=INVALID_ANSWER, ...}
Все тесты пройдены: 30
```

---

## Чек-лист самопроверки

- [x] Диаграммы модели C4 из работы №2 присутствуют, детализируемый контейнер обозначен
- [x] Диаграмма последовательностей: действительные контейнеры и компоненты модели C4, ветви alt и opt
- [x] Модель базы данных: 14 сущностей, атрибуты с типами и обязательностью, связи с кратностями в нотации Crow's Foot, первичные и внешние ключи
- [x] Код: сквозной срез одного варианта использования через все слои
- [x] Таблица «принцип → где → фрагмент → что даёт» заполнена для восьми принципов
- [x] По каждому дополнительному принципу — заключение с привязкой к проекту
- [x] Исходные тексты диаграмм зафиксированы в репозитории (`docs/*.mmd`, `docs/c4/*.puml`)
- [x] Код собирается и запускается (результат в `docs/run-output.txt`)
- [x] Заполнены ссылки на работы №1, №2 и репозиторий


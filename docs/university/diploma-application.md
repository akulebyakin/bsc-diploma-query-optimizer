# Diploma project application (Заявление о теме дипломного проекта)

> Faithful Markdown transcription of the student's application to the Director of the EHU branch "School of Digital Competences" (original DOCX, Russian with English parts). Text and table are unchanged except for the redactions marked `[REDACTED: ...]`. The original DOCX is **not** committed because it contains personal contact data (see `README.md`, "Redactions"). The application carries no date.

СТУДЕНТА 5 КУРСА
ПРОГРАММЫ “ИНФОРМАТИКА”
ПОСТОЯННОЙ СЕССИОННОЙ ФОРМЫ ОБУЧЕНИЯ
Кулебякина Андрея Михайловича
e-mail: [REDACTED: university e-mail address; its local part is the student ID number]

Директору филиала ЕГУ "Школа цифровых компетенций"

## ЗАЯВЛЕНИЕ О ТЕМЕ ДИПЛОМНОГО ПРОЕКТА

Прошу утвердить следующую тему в качестве дипломного проекта:

**Тема на английском языке:** Web Platform for Automated Detection and Empirically Verified Optimization of Inefficient Database Queries in Java Applications

**Тема на русском языке:** Веб-платформа для автоматического выявления и экспериментально верифицированной оптимизации неэффективных запросов к базе данных в Java-приложениях

### Описание проекта

**English:**

For Java backend applications that are built with Spring and Hibernate, inefficient database queries (N+1 queries, full table scans, or missing indexes) are a common cause of poor performance. Such problems are hard to see in source code and usually appear only under load. Existing tools either detect issues at the application level or recommend creating indexes based on query planner, cost estimates; and such recommendations may be inaccurate. The project develops a web platform that connects to a running Java application, collects executed SQL queries with links to source code, detects inefficient queries; The platform generates optimization recommendations (indexes, ORM changes, query rewrites) and verifies the actual effect of each recommendation by replaying the workload on a local copy of a database. The research part experimentally compares the proposed verification-based approach with baseline approaches (manual selection of the slowest queries, static optimization recommendations, LLM generated recommendations) using detection accuracy, measured speedup and the share of recommendations that degrade performance as metrics.

**Русский:**

Неэффективные запросы к базе данных (N+1, полные сканирования таблиц, отсутствующие индексы) — это распространённая причина низкой производительности backend-приложений на Java, построенных на Spring и Hibernate. Такие проблемы трудно заметить в исходном коде, и, как правило, они проявляются только под нагрузкой. Существующие инструменты либо выявляют проблемы на уровне приложения, либо рекомендуют создание индексов на основе оценок стоимости планировщика запросов, а такие рекомендации могут быть неточными. В рамках проекта разрабатывается веб-платформа, которая подключается к работающему Java-приложению, собирает выполняемые SQL-запросы с привязкой к исходному коду и выявляет неэффективные запросы. Платформа формирует рекомендации по оптимизации (индексы, изменения ORM, изменения запросов) и проверяет фактический эффект каждой рекомендации воспроизведением нагрузки на локальной копии базы данных. Исследовательская часть — экспериментальное сравнение предложенного подхода, основанного на верификации, с базовыми подходами (ручной отбор самых медленных запросов, статические рекомендации по оптимизации, рекомендации, сгенерированные LLM) по точности обнаружения, измеренному ускорению и доле рекомендаций, ухудшающих производительность.

### Руководитель

- Руководитель дипломного проекта – Юрій Валентинович Міщеряков
- Место работы руководителя дипломного проекта – Харьковский Национальный Университет Радиоэлектроники
- Должность руководителя дипломного проекта – профессор
- Образование/ученая степень руководителя дипломного проекта, специальность – к.т.н., Системы автоматизации проектных работ

### Критерии сложности и составные компоненты проекта

| № | Критерий | Описание |
|---|---|---|
| 1 | Business Analysis | Анализ проблемы производительности БД в Java-приложениях: vision, стейкхолдеры (backend-разработчики, тимлиды, DBA, DevOps), scope, функциональные требования |
|  | Back-end | Java-агент для перехвата JDBC-вызовов и логов, сервис сбора данных, анализатор запросов, генератор рекомендаций, сервис верификации рекомендаций (Java, Spring Boot) |
|  | Front-end | Веб-интерфейс: список проблемных запросов с привязкой к коду, визуализация планов выполнения, сравнение показателей до и после оптимизации, отчёты |
| 2 | Refined UX | Пользовательские сценарии (расследование медленного эндпоинта, проверка рекомендации), юзабилити-тестирование с разработчиками |
|  | AI Assistant | LLM-модуль: объяснение причин неэффективности запроса и предложение переписанных запросов на основе контекста (SQL, план выполнения, схема БД, код) с последующей автоматической проверкой |
| 3 | Database | Собственная БД метаданных (PostgreSQL): запросы, планы выполнения, рекомендации, результаты прогонов; ER-диаграмма, нормализация, индексы |
|  | Real-time Analytics | Сбор и отображение в реальном времени метрик запросов: время выполнения, частота, p95-задержка по эндпоинтам |
| 4 | Containerization | Docker Compose для развёртывания платформы; изолированные копии БД в контейнерах для верификации рекомендаций |
|  | CI/CD pipeline | Автоматические тесты и развёртывание |
| 5 | API documentation | Спецификация OpenAPI для API сбора и анализа данных |
|  | Automated tests | Модульные и интеграционные тесты, контроль покрытия |
|  | Quantitative testing | Экспериментальная оценка на открытых Java-приложениях с внесёнными проблемами, отчёт со сравнением с базовыми подходами |

(In the original table the group number in the first column is given only on the first row of each group; empty cells are kept as in the original.)

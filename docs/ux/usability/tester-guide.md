# Инструкция для тестировщика

<!-- Participant-facing guide of the usability test (UX specification, section 9), in Russian. It shows where things
are and which buttons start what; it never gives the answers of the tasks (which code is slow, what a verdict means).
Answers for the moderator: petclinic-demo-answers.md, never shown to the participant. Screenshots: img/guide-*.png,
taken on petclinic-qopt-demo. -->

Вы проверяете **Query Optimizer**. Он находит медленные запросы к базе данных в Java-приложении и проверяет,
помогает ли исправление. Тестовое приложение — **Spring PetClinic**, оно уже подключено к платформе.

> **Задания — в [разделе 4](#4-задания), ответы — в форме [Тест Query Optimizer: отчёт](https://docs.google.com/forms/d/e/1FAIpQLSdZfHZ5pdsLtkMYSIiubn1yLA6Yi_H6gjFH5zGmB6OpHqPY_A/viewform).**
> Откройте форму сразу и держите рядом.

> Мы проверяем интерфейс, а не вас. Если что-то непонятно, это ошибка интерфейса, и именно её мы ищем.

```mermaid
flowchart LR
    A[0. Доступ<br/>к GitHub] --> B[1. Запустить демо<br/>5–15 мин] --> C[2. Войти] --> D[3. Где что находится] --> E[4. Задания<br/>в форме]
```

## 0. Доступ

Репозитории закрытые. Вам придёт письмо-приглашение от GitHub на репозиторий `petclinic-qopt-demo`: нажмите
**Accept invitation**. Эту инструкцию тоже видно только после входа в GitHub.

## 1. Запустить демо

Нужен Docker: 6 ГБ памяти, 10 ГБ на диске.

```bash
cd ~
gh auth login                                     # один раз: вход в GitHub
gh repo clone akulebyakin/petclinic-qopt-demo -- -b usability-test
cd petclinic-qopt-demo
docker compose up -d
docker compose logs -f setup                      # ждите строку Ready
```

Нет `gh`? Скачайте [ZIP ветки usability-test](https://github.com/akulebyakin/petclinic-qopt-demo/archive/refs/heads/usability-test.zip)
(после входа в GitHub), распакуйте в домашнюю папку, переименуйте папку `petclinic-qopt-demo-usability-test` в
`petclinic-qopt-demo` и выполните команды с `cd petclinic-qopt-demo`.

## 2. Войти

| Что | Адрес |
|---|---|
| Query Optimizer | http://localhost:8088 |
| PetClinic | http://localhost:8080 |

| Логин | Пароль |
|---|---|
| `tester@example.org` | `petclinic-demo` |

При первом входе откроется короткий тур. Его можно пройти или пропустить.

## 3. Где что находится

**Меню слева.** Проект `petclinic` уже выбран.

![Меню и список проблем](img/guide-1-problems.png)

| № | Что |
|---|---|
| 1 | Problems: что нашла платформа |
| 2 | Вкладки: **To do**, **In plan**, **Rejected** |
| 3 | Fix plan: решения, которые вы выбрали · **Fixed**: что уже исправлено и работает |
| 4 | Project settings: подключение приложения |
| 5 | Поиск и **Filters**: адрес страницы, тип, период |
| 6 | Группа: проблемы одного адреса, нажмите, чтобы свернуть |

Группа «Too many queries per request»: внутри проблемы, которые вызывают лишние запросы.

**Проблема.** Нажмите на строку: справа откроется проблема.

![Проблема и выбор решения](img/guide-2-problem.png)

| № | Что |
|---|---|
| 1 | Что происходит |
| 2 | Шаги: Choose a fix → Test (advised) → Change the code → Check live |
| 3 | **Fix**: предложенное решение |
| 4 | **Test now**: проверить решение на копии базы (советуем, но можно и без теста). Уже проверено — вместо него **Details** |
| 5 | **Add to plan** или **Reject**: ваше решение |
| 6 | Где это в коде |

**Тест.** После **Test now** видно, что идёт сейчас и сколько запусков из скольких.

![Тест идёт](img/guide-3-test.png)

Платформа повторяет записанные запросы приложения на копии базы: сначала без решения, потом с ним. Рабочая база не
меняется. Само изменение в код вносите вы, после решения.

**Результат.**

![Результат теста](img/guide-4-result.png)

| № | Что |
|---|---|
| 1 | Во сколько раз быстрее или медленнее |
| 2 | Время до (Before) и после (After) |
| 3 | **Add to plan** / **Reject** |
| 4 | Замечания об измерении, если есть |
| 5 | Подробности: Numbers, What changed, Conditions, History |

```mermaid
flowchart LR
    P[Problems:<br/>проблема] --> F[Choose a fix:<br/>Test now] --> R[Результат] --> D{Add to plan / Reject} -->|Add to plan| C[Fix plan:<br/>вы меняете код] --> L[Check live]
```

## 4. Задания

Задания ниже, ответы — в форме: **[Тест Query Optimizer: отчёт](https://docs.google.com/forms/d/e/1FAIpQLSdZfHZ5pdsLtkMYSIiubn1yLA6Yi_H6gjFH5zGmB6OpHqPY_A/viewform)**.

| Правило | |
|---|---|
| Порядок | задания по порядку, 1 → 7; 8 — по желанию |
| Вслух | говорите, что ищете и чего ожидаете |
| Застряли больше 2 минут | попросите подсказку |
| После задания | ответьте на его вопросы в форме |
| Второй раз | номер участника `P1-повтор` |

Всё делается в Query Optimizer (http://localhost:8088, проект `petclinic`) и в PetClinic (http://localhost:8080).

### Задание 1. Проверить подключение
Убедитесь, что PetClinic подключён к Query Optimizer. Найдите настройки, которые нужно передать приложению для
подключения.

### Задание 2. Найти медленный код
Пользователи жалуются, что поиск владельцев (**Find Owners** в PetClinic) работает медленно. Найдите в Query
Optimizer код, который больше всего нагружает базу данных.

### Задание 3. Проверить решение
Проверьте, помогает ли загрузка визитов пакетами.

### Задание 4. Понять результат
Помогает ли изменение? Насколько можно доверять результату? Ответьте для своей проверки из задания 3, потом для
проверки «индекс на visits.visit_date».

### Задание 5. Принять решение
Вы техлид. Примите решение по двум предложениям: индекс на owners.telephone и индекс на visits.visit_date. Для
каждого: **Add to plan** или **Reject**.

### Задание 6. Посмотреть остальное
Откройте в PetClinic страницы **Find Owners**, **Veterinarians** и **Reports**. Платформа уже нашла их проблемы при
запуске демо: найдите их в Query Optimizer. Что бы вы исправили первым и почему?

### Задание 7. Исправить код и убедиться
Возьмите решение, которое вы добавили в план в задании 5, и внесите его в код PetClinic: сами или через Claude Code.
Потом убедитесь в Query Optimizer, что стало быстрее.

1. Откройте **Fix plan** и отметьте это решение.
2. Внесите и примените изменение (таблица ниже): **Copy prompt for AI agent** копирует текст для Claude Code или другого
   агента, а **Show the change** показывает код, если меняете сами.
3. Только после этого нажмите **Check live** и ответьте **Yes, check live**.
4. Нажимайте **Open page**, пока счётчик не дойдёт до конца (например, «5 of 5 seen»). Сработавшее решение уходит в **Fixed**.

| Что меняете | Куда | Применить |
|---|---|---|
| Индекс, SQL | новый файл `demo/migrations/V8__что_меняете.sql` в папке `petclinic-qopt-demo` | `docker compose up -d petclinic-migrate` |
| Java-код | файлы в `src/main/java` | `docker compose up -d --build petclinic` |

Для индекса перезапускать PetClinic не нужно, хотя окно **Check live** просит перезапустить приложение.

![Fix plan: Change the code](img/guide-5-change-code.png)

| № | Что |
|---|---|
| 1 | Отмеченное решение |
| 2 | **Show the change**: код изменения, его можно скопировать |
| 3 | **Copy prompt for AI agent**: текст для агента, который изменит код |
| 4 | **Check live**: нажать, когда новый код уже работает |

![Fix plan: Check live](img/guide-6-check-live.png)

| № | Что |
|---|---|
| 1 | **Not in the code yet**: нажали **Check live** раньше времени — вернуться назад |
| 2 | **Open page**: открыть страницу PetClinic |
| 3 | Счётчик: сколько раз страница уже открыта |
| 4 | Время до и после в работающем приложении |

![Fixed](img/guide-7-fixed.png)

| № | Что |
|---|---|
| 1 | **Fixed**: исправленные проблемы |
| 2 | Проблема, время до и после, каким решением исправлена |

### Задание 8 (по желанию). Pull request с сайта
Делается не на локальном демо, а на сайте https://qopt.kulebiakin.com, проект `petclinic-live`. Нужны свой вход на
сайте и участие в проекте: их даёт организатор.

1. Выберите проблему, нажмите **Add to plan**, откройте **Fix plan** и отметьте решение.
2. Нажмите **Create pull request in GitHub**.
3. Claude Code меняет код, через несколько минут появится **Pull request #N**: откройте его в GitHub.
   **Не сливайте его**: демо должно остаться прежним для следующих участников.

![Готовый pull request](img/guide-8-pull-request.png)

| № | Что |
|---|---|
| 1 | Pull request создан, на GitHub идут проверки |
| 2 | **Open in GitHub**: посмотреть изменения |

## 5. Если что-то не так

| Проблема | Что сделать |
|---|---|
| `port is already allocated` | Порт занят другой программой. Задайте свободный порт в файле `.env` в папке демо и снова `docker compose up -d`, см. таблицу ниже |
| Сервис падает или перезапускается | дайте Docker больше памяти (Docker Desktop → Settings → Resources) |
| При подключении GitHub не видно `petclinic-qopt-demo` | GitHub показывает только ваши репозитории. Pull request делайте на сайте, см. задание 8 |
| Список проблем пуст | `docker compose up -d` ещё раз |
| Демо уже запускали раньше | `docker compose down -v`, `git fetch`, `git checkout usability-test`, `git pull`, `docker compose up -d --build` |
| После теста | `docker compose down -v` удалит всё |

**Занят порт.** Добавьте строку в файл `.env` в папке `petclinic-qopt-demo`, например
`echo PETCLINIC_PORT=9080 >> .env`, и снова `docker compose up -d`:

| Порт | Что | Строка в `.env` | Потом открывать |
|---|---|---|---|
| 8080 | PetClinic | `PETCLINIC_PORT=9080` | http://localhost:9080 |
| 8088 | Query Optimizer | `QOPT_PORT=9088` | http://localhost:9088 |
| 8180 | вход (Keycloak) | `KEYCLOAK_PORT=9180` | - |
| 5433 | база PetClinic | `PETCLINIC_DB_PORT=5434` | - |

Если меняете `QOPT_PORT` или `KEYCLOAK_PORT` после первого запуска: сначала `docker compose down -v`, иначе вход не
сработает.

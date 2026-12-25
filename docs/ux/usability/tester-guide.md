# Инструкция для тестировщика

<!-- Participant-facing guide of the usability test (UX specification, section 9), in Russian. Answers for the
moderator: petclinic-demo-answers.md, never shown to the participant. -->

Вы проверяете **Query Optimizer**: он находит медленные запросы к базе данных в Java-приложении и проверяет,
помогает ли исправление. Приложение для теста — **Spring PetClinic**, уже подключённое к платформе.

> Мы проверяем интерфейс, а не вас. Если что-то непонятно — это ошибка интерфейса, и именно её мы ищем.

```mermaid
flowchart LR
    A[1. Запустить демо<br/>5–15 мин] --> B[2. Войти<br/>в Query Optimizer] --> C[3. Шесть заданий<br/>~40 мин] --> D[4. Заполнить форму]
```

## 1. Запустить демо

Нужен Docker: 6 ГБ памяти, 10 ГБ на диске.

```bash
cd ~
git clone https://github.com/akulebyakin/petclinic-qopt-demo.git
cd petclinic-qopt-demo
docker compose up -d
docker compose logs -f setup      # ждите строку Ready
```

## 2. Войти

| Что | Адрес |
|---|---|
| Query Optimizer | http://localhost:8088 |
| PetClinic | http://localhost:8080 |

| Логин | Пароль |
|---|---|
| `tester@example.org` | `petclinic-demo` |

При первом входе откроется короткий тур. Пройти его или пропустить — на ваш выбор.

![Первый вход: тур по Query Optimizer](img/first-sign-in.png)

## 3. Задания

Задания и ответы — в форме: **[Тест Query Optimizer: отчёт](https://docs.google.com/forms/d/e/1FAIpQLSdZfHZ5pdsLtkMYSIiubn1yLA6Yi_H6gjFH5zGmB6OpHqPY_A/viewform)**.

| Правило | |
|---|---|
| Порядок | задания по порядку, 1 → 6 |
| Вслух | говорите, что ищете и чего ожидаете |
| Застряли больше 2 минут | попросите подсказку |
| После задания | ответьте на его вопросы в форме |

## 4. Если что-то не так

| Проблема | Что сделать |
|---|---|
| `port is already allocated` | `PETCLINIC_PORT=9080 QOPT_PORT=9088 KEYCLOAK_PORT=9180 PETCLINIC_DB_PORT=5434 docker compose up -d` |
| Сервис падает или перезапускается | дайте Docker больше памяти (Docker Desktop → Settings → Resources) |
| Список проблем пуст | `docker compose up -d` ещё раз |
| После теста | `docker compose down -v` удалит всё |

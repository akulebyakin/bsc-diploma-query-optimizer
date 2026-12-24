/**
 * Creates the participant report of the usability test as a Google Form with a response spreadsheet.
 * Not used: the owner chose not to grant the script access; the form was built by hand in Google Forms.
 * Kept as the exact specification of the form. Run once at https://script.google.com to rebuild it.
 * Tasks and wording: tester-guide.md and session-kit.md. Answers stay in petclinic-demo-answers.md.
 */
function createUsabilityForm() {
  var GUIDE = 'https://github.com/akulebyakin/bsc-diploma-query-optimizer/blob/main/docs/ux/usability/tester-guide.md';
  var form = FormApp.create('Тест Query Optimizer: отчёт');
  form.setDescription(
    'Сначала запустите демо по инструкции: ' + GUIDE + '\n\n' +
    'Мы проверяем интерфейс, а не вас. Если что-то непонятно, это ошибка интерфейса, и именно её мы ищем.\n' +
    'Делайте задания по порядку и говорите вслух. Застряли больше 2 минут? Попросите подсказку. Имя не записываем.');
  form.setProgressBar(true);

  form.addTextItem().setTitle('Номер участника (P1, P2, ...)').setRequired(true);
  form.addMultipleChoiceItem().setTitle('Ваша роль')
    .setChoiceValues(['Backend-разработчик', 'Техлид или senior']).showOtherOption(true).setRequired(true);
  form.addTextItem().setTitle('Опыт с Java/Spring, лет').setRequired(true)
    .setValidation(FormApp.createTextValidation().requireNumber().build());

  var tasks = [
    ['Задание 1. Проверить подключение',
     'Убедитесь, что PetClinic подключён к Query Optimizer. Найдите настройки, которые нужно передать приложению для подключения.', null],
    ['Задание 2. Найти медленный код',
     'Пользователи жалуются, что поиск владельцев (Find Owners) работает медленно. Найдите код, который больше всего нагружает базу данных.', 'Какой это код'],
    ['Задание 3. Запустить проверку',
     'Проверьте, помогает ли загрузка визитов пакетами. Используйте 20 запусков.', null],
    ['Задание 4. Понять результат',
     'Помогает ли изменение? Насколько можно доверять результату? Ответьте для своей проверки из задания 3, потом для проверки «индекс на visits.visit_date».', 'Ваш ответ: своя проверка / visits.visit_date'],
    ['Задание 5. Принять решение',
     'Вы техлид. Примите решение по двум проверенным предложениям: индекс на owners.telephone и индекс на visits.visit_date.', 'Что решили и почему']
  ];
  tasks.forEach(function (t) {
    form.addPageBreakItem().setTitle(t[0]).setHelpText(t[1]);
    form.addMultipleChoiceItem().setTitle('Получилось?')
      .setChoiceValues(['Да, сам(а)', 'С подсказкой', 'Нет']).setRequired(true);
    form.addTextItem().setTitle('Сколько минут, примерно')
      .setValidation(FormApp.createTextValidation().requireNumber().build());
    if (t[2]) form.addParagraphTextItem().setTitle(t[2]);
    form.addParagraphTextItem().setTitle('Что было непонятно');
  });

  form.addPageBreakItem().setTitle('Задание 6. Посмотреть остальное')
    .setHelpText('Пооткрывайте страницы PetClinic: Find Owners, Veterinarians, Reports. Через пару минут посмотрите, что нашла платформа.');
  form.addParagraphTextItem().setTitle('Что бы вы исправили первым и почему');
  form.addParagraphTextItem().setTitle('Что показано неверно или непонятно');

  form.addPageBreakItem().setTitle('Анкета').setHelpText('1 = совсем не согласен, 5 = полностью согласен.');
  form.addGridItem().setTitle('Оцените каждое утверждение').setRequired(true)
    .setRows([
      'Я бы хотел(а) часто пользоваться этой системой.',
      'Система излишне сложная.',
      'Системой легко пользоваться.',
      'Без помощи технического специалиста я бы не справился(ась).',
      'Функции системы хорошо связаны между собой.',
      'В системе много несогласованности.',
      'Большинство людей освоят систему очень быстро.',
      'Пользоваться системой неудобно.',
      'Я чувствовал(а) себя уверенно.',
      'Пришлось многое узнать, прежде чем начать работать.'])
    .setColumns(['1', '2', '3', '4', '5']);

  form.addPageBreakItem().setTitle('В конце');
  form.addParagraphTextItem().setTitle('Что было сложнее всего');
  form.addParagraphTextItem().setTitle('Что изменить первым');
  form.setConfirmationMessage('Спасибо!');

  var sheet = SpreadsheetApp.create('Тест Query Optimizer: ответы');
  form.setDestination(FormApp.DestinationType.SPREADSHEET, sheet.getId());

  Logger.log('Форма для тестировщика: ' + form.getPublishedUrl());
  Logger.log('Редактировать форму: ' + form.getEditUrl());
  Logger.log('Ответы: ' + sheet.getUrl());
}

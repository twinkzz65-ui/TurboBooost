/**
 * Gifts Marketplace Bot
 * - /start, /number — номер + код для регистрации (как SMS)
 * - /app — открыть Mini App (тот же WEBAPP_URL, что и хостинг)
 * - Админ-панель: вход по паролю (ADMIN_PASSWORD)
 */
require('dotenv').config();
const fs = require('fs');
const path = require('path');
const TelegramBot = require('node-telegram-bot-api');

const TOKEN = process.env.BOT_TOKEN;
const API = (process.env.API_URL || process.env.WEBAPP_URL || 'http://localhost:3000').replace(/\/$/, '');
const WEBAPP = (process.env.WEBAPP_URL || API).replace(/\/$/, '');
const ADMIN_PASSWORD = process.env.ADMIN_PASSWORD || 'admin123';
const ADMIN_IDS = String(process.env.ADMIN_TELEGRAM_IDS || '')
  .split(',')
  .map((s) => s.trim())
  .filter(Boolean);

if (!TOKEN) {
  console.error('BOT_TOKEN is required');
  process.exit(1);
}

const bot = new TelegramBot(TOKEN, { polling: true });

const RES = path.join(__dirname, '..', '..', 'assets', 'res');
const STICKERS = path.join(RES, 'stickers');
const ICONS = path.join(RES, 'icons');

const adminSessions = new Map();

const COUNTRIES = [
  { code: 'RU', name: 'Россия', dial: '+7' },
  { code: 'KZ', name: 'Казахстан', dial: '+7' },
  { code: 'UA', name: 'Украина', dial: '+380' },
  { code: 'BY', name: 'Беларусь', dial: '+375' },
  { code: 'US', name: 'USA', dial: '+1' }
];

function isAdminId(id) {
  if (!ADMIN_IDS.length) return true;
  return ADMIN_IDS.includes(String(id));
}

function adminOk(id) {
  return adminSessions.get(String(id))?.authed === true;
}

function listFiles(dir) {
  try {
    if (!fs.existsSync(dir)) return [];
    return fs.readdirSync(dir).filter((f) => !f.startsWith('.'));
  } catch {
    return [];
  }
}

async function sendResSticker(chatId, nameHint) {
  const files = listFiles(STICKERS);
  if (!files.length) return false;
  const pick =
    files.find((f) => nameHint && f.toLowerCase().includes(String(nameHint).toLowerCase())) ||
    files[0];
  const full = path.join(STICKERS, pick);
  try {
    if (pick.endsWith('.tgs') || pick.endsWith('.webp')) {
      await bot.sendSticker(chatId, full);
    } else {
      await bot.sendDocument(chatId, full);
    }
    return true;
  } catch (e) {
    console.warn('sticker send failed', e.message);
    return false;
  }
}

bot.onText(/\/start/, async (msg) => {
  const chatId = msg.chat.id;
  await sendResSticker(chatId, 'hello').catch(() => {});
  await bot.sendMessage(
    chatId,
    '🎁 *Gifts Marketplace*\n\n' +
      'Я выдаю *номер* и *код* для входа в приложение.\n' +
      'Ссылка приложения = хостинг:\n' +
      '`' + WEBAPP + '`\n\n' +
      '/number — номер + код\n' +
      '/app — открыть приложение\n' +
      '/admin — админ-панель',
    {
      parse_mode: 'Markdown',
      reply_markup: {
        inline_keyboard: [
          [{ text: '📱 Получить номер + код', callback_data: 'issue_RU' }],
          [{ text: '🎁 Открыть приложение', web_app: { url: WEBAPP } }],
          [{ text: '🔗 Открыть в браузере', url: WEBAPP }]
        ]
      }
    }
  );
});

bot.onText(/\/help/, (msg) => {
  bot.sendMessage(
    msg.chat.id,
    '1. /number — получить номер и код\n' +
      '2. В приложении введи номер и код\n' +
      '3. Укажи имя\n\n' +
      'Приложение: ' + WEBAPP
  );
});

bot.onText(/\/app/, (msg) => {
  bot.sendMessage(msg.chat.id, 'Приложение:\n' + WEBAPP, {
    reply_markup: {
      inline_keyboard: [
        [{ text: 'Открыть Mini App', web_app: { url: WEBAPP } }],
        [{ text: 'В браузере', url: WEBAPP }]
      ]
    }
  });
});

bot.onText(/\/number(?:\s+(\w+))?/, async (msg, match) => {
  const country = (match[1] || 'RU').toUpperCase();
  await issueNumber(msg.chat.id, msg.from.id, country);
});

bot.onText(/\/admin/, async (msg) => {
  const id = String(msg.from.id);
  if (!isAdminId(id)) {
    return bot.sendMessage(msg.chat.id, 'Нет доступа.');
  }
  if (adminOk(id)) {
    return sendAdminMenu(msg.chat.id);
  }
  adminSessions.set(id, { authed: false, waitingPassword: true });
  await bot.sendMessage(
    msg.chat.id,
    '🔐 *Админ-панель*\n\nВведи пароль одним сообщением:',
    { parse_mode: 'Markdown' }
  );
});

bot.onText(/\/logout_admin/, (msg) => {
  adminSessions.delete(String(msg.from.id));
  bot.sendMessage(msg.chat.id, 'Вы вышли из админ-панели.');
});

bot.on('message', async (msg) => {
  if (!msg.text || msg.text.startsWith('/')) return;
  const id = String(msg.from.id);
  const sess = adminSessions.get(id);
  if (!sess || !sess.waitingPassword) return;

  if (msg.text === ADMIN_PASSWORD) {
    adminSessions.set(id, { authed: true, waitingPassword: false });
    await bot.sendMessage(msg.chat.id, '✅ Вход выполнен.');
    await sendAdminMenu(msg.chat.id);
  } else {
    sess.waitingPassword = false;
    await bot.sendMessage(msg.chat.id, '❌ Неверный пароль.');
  }
});

async function sendAdminMenu(chatId) {
  const stickers = listFiles(STICKERS);
  const icons = listFiles(ICONS);
  await bot.sendMessage(
    chatId,
    '🛠 *Админ-панель*\n\n' +
      'WEBAPP: `' + WEBAPP + '`\n' +
      'Стикеров в res/stickers: *' + stickers.length + '*\n' +
      'Иконок в res/icons: *' + icons.length + '*',
    {
      parse_mode: 'Markdown',
      reply_markup: {
        inline_keyboard: [
          [{ text: '📊 Статус API', callback_data: 'adm_status' }],
          [{ text: '📱 Выдать тестовый номер', callback_data: 'issue_RU' }],
          [{ text: '🎨 Список стикеров res/', callback_data: 'adm_stickers' }],
          [{ text: '🖼 Список иконок res/', callback_data: 'adm_icons' }],
          [{ text: '🎁 Открыть приложение', web_app: { url: WEBAPP } }],
          [{ text: '🚪 Выйти', callback_data: 'adm_logout' }]
        ]
      }
    }
  );
}

bot.on('callback_query', async (q) => {
  const data = q.data || '';
  const chatId = q.message.chat.id;
  const uid = String(q.from.id);

  await bot.answerCallbackQuery(q.id).catch(() => {});

  if (data.startsWith('issue_')) {
    await issueNumber(chatId, q.from.id, data.slice(6));
    return;
  }
  if (data === 'pick_country') {
    await bot.sendMessage(chatId, 'Страна номера:', {
      reply_markup: {
        inline_keyboard: COUNTRIES.map((c) => [
          { text: c.name + ' (' + c.dial + ')', callback_data: 'issue_' + c.code }
        ])
      }
    });
    return;
  }

  if (data.startsWith('adm_')) {
    if (!adminOk(uid)) {
      await bot.sendMessage(chatId, 'Сначала /admin и пароль.');
      return;
    }
    if (data === 'adm_logout') {
      adminSessions.delete(uid);
      await bot.sendMessage(chatId, 'Выход из админки.');
      return;
    }
    if (data === 'adm_status') {
      try {
        const r = await fetch(API + '/api/gifts');
        await bot.sendMessage(
          chatId,
          r.ok
            ? '✅ API отвечает\n' + API + '\nПриложение: ' + WEBAPP
            : '⚠️ API status ' + r.status + '\n' + API
        );
      } catch (e) {
        await bot.sendMessage(chatId, '❌ API недоступен: ' + e.message + '\n' + API);
      }
      return;
    }
    if (data === 'adm_stickers') {
      const files = listFiles(STICKERS);
      if (!files.length) {
        await bot.sendMessage(chatId, 'Папка assets/res/stickers пуста. Залей .tgs/.webp из vexiss.');
        return;
      }
      await bot.sendMessage(chatId, 'Стикеры:\n' + files.slice(0, 40).map((f) => '• ' + f).join('\n'));
      await sendResSticker(chatId, files[0]);
      return;
    }
    if (data === 'adm_icons') {
      const files = listFiles(ICONS);
      if (!files.length) {
        await bot.sendMessage(chatId, 'Папка assets/res/icons пуста.');
        return;
      }
      await bot.sendMessage(chatId, 'Иконки:\n' + files.slice(0, 50).map((f) => '• ' + f).join('\n'));
      const first = path.join(ICONS, files[0]);
      try {
        await bot.sendPhoto(chatId, first);
      } catch (_) {
        try { await bot.sendDocument(chatId, first); } catch (e2) {}
      }
    }
  }
});

async function issueNumber(chatId, telegramId, country) {
  try {
    const r = await fetch(API + '/api/auth/issue-number', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ telegramId, country })
    });
    const data = await r.json();
    if (!r.ok) throw new Error(data.error || 'api_error');

    await bot.sendMessage(
      chatId,
      '✅ *Номер для регистрации*\n\n' +
        'Страна: *' + country + '*\n' +
        'Номер: `' + data.phone + '`\n' +
        'Код: `' + data.code + '`\n\n' +
        '⏱ 5 минут\n' +
        'Приложение: ' + WEBAPP,
      {
        parse_mode: 'Markdown',
        reply_markup: {
          inline_keyboard: [
            [{ text: '🎁 Открыть приложение', web_app: { url: WEBAPP } }],
            [{ text: 'В браузере', url: WEBAPP }],
            [{ text: '🔄 Другая страна', callback_data: 'pick_country' }]
          ]
        }
      }
    );
  } catch (e) {
    console.error(e);
    await bot.sendMessage(chatId, 'Ошибка выдачи номера.\nAPI: ' + API + '\n' + e.message);
  }
}

console.log('Bot started. WEBAPP=', WEBAPP, 'API=', API);

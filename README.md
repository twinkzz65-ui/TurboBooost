# Gifts Marketplace — Telegram Mini App + Bot + Android APK

Маркетплейс коллекционных Telegram-подарков.

## Структура

```
gifts-marketplace/
├── assets/
│   ├── gift/          # .tgs подарки (NFT + обычные)
│   ├── uzor/          # узоры: jpg / png / svg
│   └── fon/           # фоны: jpg / png / svg
├── web/               # Mini App + APK WebView (регистрация как в TG iOS)
├── bot/               # Telegram-бот (выдаёт номер + код)
├── server/            # API (Express) — хостинг на Render Web Service
├── android-wrapper/   # Capacitor-конфиг для APK
└── .github/workflows/ # сборка APK в GitHub Actions
```

## Быстрый старт

### 1. Переменные окружения

Скопируй `server/.env.example` → `server/.env` и `bot/.env.example` → `bot/.env`:

```
BOT_TOKEN=123456:ABC...
WEBAPP_URL=https://your-app.onrender.com
PORT=3000
JWT_SECRET=change-me
```

### 2. Локально

```bash
cd server && npm i && npm run dev
cd bot && npm i && npm start
# web открывается с server: static + API
```

### 3. Render (Web Service)

- Root Directory: `server`
- Build: `npm install`
- Start: `npm start`
- Env: `BOT_TOKEN`, `JWT_SECRET`, `WEBAPP_URL`

Бот можно поднять тем же сервисом (один процесс: API + polling) или отдельным Background Worker.

### 4. APK (GitHub Actions)

1. Запушь репозиторий на GitHub
2. Actions → **Build APK** → Run workflow
3. Скачай артефакт `app-debug.apk`

## Регистрация (как в Telegram iOS)

1. Welcome → **Start Messaging**
2. Страна + номер телефона
3. Подтверждение номера
4. Ввод 5-значного кода (бот присылает номер и код)
5. Имя + аватар

## Ассеты

Клади файлы в:
- `assets/gift/*.tgs` — анимации подарков
- `assets/uzor/*` — узоры
- `assets/fon/*` — фоны

Сервер раздаёт их как статику `/assets/...`.

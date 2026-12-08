# Telegram resources (icons / stickers)

Положи сюда ресурсы из референс-проекта (vexiss `res/`):

```
res/
  icons/      # png/svg иконки UI Telegram (settings, back, check, …)
  stickers/   # .tgs / .webp стикеры
  emoji/      # emoji-ассеты при необходимости
```

Сервер раздаёт: `https://YOUR_APP.onrender.com/assets/res/...`

Бот может отправлять файлы из `stickers/` через `sendSticker` / `sendDocument`.

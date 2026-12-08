/**
 * Optional single process: API + Bot (for Render one Web Service).
 * Start: node src/combined.js
 * Requires BOT_TOKEN.
 */
require('./index.js');

if (process.env.BOT_TOKEN) {
  try {
    require('../../bot/src/bot.js');
  } catch (e) {
    console.warn('Bot not started:', e.message);
  }
}

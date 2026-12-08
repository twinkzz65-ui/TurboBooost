require('dotenv').config();
const path = require('path');
const express = require('express');
const cors = require('cors');
const jwt = require('jsonwebtoken');
const { v4: uuidv4 } = require('uuid');

const app = express();
const PORT = process.env.PORT || 3000;
const JWT_SECRET = process.env.JWT_SECRET || 'dev-secret-change-me';

app.use(cors());
app.use(express.json());

// Static: Mini App + assets
const root = path.join(__dirname, '..', '..');
app.use('/assets', express.static(path.join(root, 'assets')));
app.use(express.static(path.join(root, 'web')));

// In-memory store (replace with Postgres on production)
const db = {
  users: new Map(),          // phone -> user
  codes: new Map(),          // phone -> { code, expires, telegramId? }
  sessions: new Map(),
  numbersPool: []            // virtual numbers issued by bot
};

function issueCode(phone) {
  const code = String(Math.floor(10000 + Math.random() * 90000)); // 5 digits like TG
  db.codes.set(phone, { code, expires: Date.now() + 5 * 60 * 1000 });
  return code;
}

// ——— Auth API (registration like Telegram) ———

/** Bot registers a virtual number for a user and gets SMS code */
app.post('/api/auth/issue-number', (req, res) => {
  const { telegramId, country = 'RU' } = req.body || {};
  if (!telegramId) return res.status(400).json({ error: 'telegramId required' });

  // Demo virtual numbers by country
  const prefixes = { RU: '79', US: '1202', KZ: '77', UA: '380', BY: '375' };
  const pref = prefixes[country] || '79';
  const rest = String(Math.floor(1000000 + Math.random() * 8999999)).slice(0, 10 - pref.length);
  const phone = pref + rest;
  const code = issueCode(phone);

  db.numbersPool.push({ phone, code, telegramId, country, at: Date.now() });
  res.json({ phone, code, country, expiresIn: 300 });
});

/** App requests code for entered phone (also used when user types number manually) */
app.post('/api/auth/send-code', (req, res) => {
  const { phone } = req.body || {};
  if (!phone || String(phone).replace(/\D/g, '').length < 8) {
    return res.status(400).json({ error: 'invalid_phone' });
  }
  const normalized = String(phone).replace(/\D/g, '');
  const code = issueCode(normalized);
  // In production: send SMS. Here bot already has the code if issued via bot.
  res.json({ ok: true, phone: normalized, // code returned only in demo/dev
    ...(process.env.NODE_ENV !== 'production' ? { debugCode: code } : {})
  });
});

/** Verify 5-digit code */
app.post('/api/auth/verify-code', (req, res) => {
  const { phone, code } = req.body || {};
  const normalized = String(phone || '').replace(/\D/g, '');
  const entry = db.codes.get(normalized);
  if (!entry || entry.expires < Date.now()) {
    return res.status(400).json({ error: 'code_expired' });
  }
  if (String(code) !== String(entry.code)) {
    return res.status(400).json({ error: 'code_invalid' });
  }
  db.codes.delete(normalized);

  let user = db.users.get(normalized);
  const isNew = !user;
  if (!user) {
    user = {
      id: uuidv4(),
      phone: normalized,
      firstName: '',
      lastName: '',
      photoUrl: null,
      createdAt: new Date().toISOString()
    };
    db.users.set(normalized, user);
  }

  const token = jwt.sign({ sub: user.id, phone: normalized }, JWT_SECRET, { expiresIn: '30d' });
  res.json({ token, isNew, user });
});

/** Complete profile (name + optional photo) — last step like TG */
app.post('/api/auth/profile', auth, (req, res) => {
  const user = [...db.users.values()].find(u => u.id === req.user.sub);
  if (!user) return res.status(404).json({ error: 'not_found' });
  const { firstName, lastName, photoUrl } = req.body || {};
  if (!firstName || !String(firstName).trim()) {
    return res.status(400).json({ error: 'first_name_required' });
  }
  user.firstName = String(firstName).trim();
  user.lastName = String(lastName || '').trim();
  if (photoUrl) user.photoUrl = photoUrl;
  res.json({ user });
});

app.get('/api/me', auth, (req, res) => {
  const user = [...db.users.values()].find(u => u.id === req.user.sub);
  if (!user) return res.status(404).json({ error: 'not_found' });
  res.json({ user });
});

/** Bot polls last issued number+code for a telegram user */
app.get('/api/auth/bot-codes/:telegramId', (req, res) => {
  const list = db.numbersPool
    .filter(n => String(n.telegramId) === String(req.params.telegramId))
    .slice(-5)
    .reverse();
  res.json({ items: list });
});

// ——— Gifts catalog (minimal) ———
app.get('/api/gifts', (_req, res) => {
  res.json({
    items: [
      { id: '1', model: 'Pepe Classic', serial: 1234, price: 12.5, currency: 'TON', emoji: '🐸' },
      { id: '2', model: 'Star Blue', serial: 88, price: 3.2, currency: 'TON', emoji: '⭐' },
      { id: '3', model: 'Deluxe Box', serial: 7, price: 45, currency: 'TON', emoji: '🎁' }
    ]
  });
});

function auth(req, res, next) {
  const h = req.headers.authorization || '';
  const token = h.startsWith('Bearer ') ? h.slice(7) : null;
  if (!token) return res.status(401).json({ error: 'unauthorized' });
  try {
    req.user = jwt.verify(token, JWT_SECRET);
    next();
  } catch {
    return res.status(401).json({ error: 'unauthorized' });
  }
}

// SPA fallback
app.get('*', (req, res) => {
  if (req.path.startsWith('/api')) return res.status(404).json({ error: 'not_found' });
  res.sendFile(path.join(root, 'web', 'index.html'));
});

app.listen(PORT, () => {
  console.log(`Server on :${PORT}`);
});

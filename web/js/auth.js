import { COUNTRIES, STORAGE_TOKEN_KEY } from './config.js';
import * as api from './api.js';

const $ = (id) => document.getElementById(id);

export function initTelegramTheme() {
  try {
    const tg = window.Telegram?.WebApp;
    if (!tg) return;
    tg.ready();
    tg.expand();
    if (tg.colorScheme === 'dark') {
      document.documentElement.style.colorScheme = 'dark';
    }
  } catch {
    /* ignore */
  }
}

export function createAuthController({ onAuthenticated }) {
  let country = COUNTRIES[0];
  let phoneDigits = '';
  let token = localStorage.getItem(STORAGE_TOKEN_KEY) || '';
  const stack = ['sc-welcome'];

  const screens = {
    welcome: $('sc-welcome'),
    phone: $('sc-phone'),
    countries: $('sc-countries'),
    code: $('sc-code'),
    profile: $('sc-profile'),
  };

  function show(id) {
    Object.values(screens).forEach((s) => s?.classList.remove('on'));
    const el = document.getElementById(id);
    if (el) el.classList.add('on');
    if (stack[stack.length - 1] !== id) stack.push(id);
  }

  function back() {
    if (stack.length < 2) return;
    stack.pop();
    const prev = stack[stack.length - 1];
    Object.values(screens).forEach((s) => s?.classList.remove('on'));
    document.getElementById(prev)?.classList.add('on');
  }

  function fullPhone() {
    return country.dial.replace('+', '') + phoneDigits;
  }

  function prettyPhone() {
    return `${country.dial} ${phoneDigits}`;
  }

  function validatePhone() {
    const ok = phoneDigits.length >= 8 && phoneDigits.length <= 12;
    $('btn-phone-next')?.classList.toggle('disabled', !ok);
  }

  function renderCountries(query = '') {
    const list = $('country-list');
    if (!list) return;
    const q = query.toLowerCase();
    list.innerHTML = COUNTRIES.filter(
      (c) =>
        !q ||
        c.name.toLowerCase().includes(q) ||
        c.dial.includes(q) ||
        c.code.toLowerCase().includes(q)
    )
      .map(
        (c) =>
          `<div class="country-item" role="option" data-code="${c.code}">` +
          `<span>${c.flag} ${c.name}</span><span class="code">${c.dial}</span></div>`
      )
      .join('');
  }

  async function verifyCode(code) {
    const status = $('code-status');
    if (status) status.textContent = 'Checking…';
    try {
      const data = await api.verifyCode(fullPhone(), code);
      token = data.token;
      localStorage.setItem(STORAGE_TOKEN_KEY, token);
      if (data.isNew || !data.user?.firstName) {
        show('sc-profile');
      } else {
        enterApp(data.user);
      }
    } catch (e) {
      if (status) {
        status.textContent =
          e.data?.error === 'code_invalid' ? 'Invalid code' : 'Code expired or error';
      }
      document.querySelectorAll('#code-boxes .cb').forEach((b) => {
        b.value = '';
      });
      document.querySelector('#code-boxes .cb')?.focus();
    }
  }

  function enterApp(user) {
    $('auth').hidden = true;
    $('app').hidden = false;
    onAuthenticated?.(user, token);
  }

  function bindCodeBoxes() {
    const boxes = [...document.querySelectorAll('#code-boxes .cb')];
    boxes.forEach((box, i) => {
      box.addEventListener('input', () => {
        box.value = box.value.replace(/\D/g, '').slice(0, 1);
        if (box.value && i < boxes.length - 1) boxes[i + 1].focus();
        const code = boxes.map((b) => b.value).join('');
        if (code.length === 5) verifyCode(code);
      });
      box.addEventListener('keydown', (e) => {
        if (e.key === 'Backspace' && !box.value && i > 0) boxes[i - 1].focus();
      });
      box.addEventListener('paste', (e) => {
        e.preventDefault();
        const t = (e.clipboardData.getData('text') || '').replace(/\D/g, '').slice(0, 5);
        t.split('').forEach((ch, j) => {
          if (boxes[j]) boxes[j].value = ch;
        });
        if (t.length === 5) verifyCode(t);
      });
    });
  }

  function bind() {
    document.querySelectorAll('[data-back]').forEach((b) => b.addEventListener('click', back));
    $('btn-start')?.addEventListener('click', () => show('sc-phone'));
    $('btn-country')?.addEventListener('click', () => show('sc-countries'));
    $('country-q')?.addEventListener('input', (e) => renderCountries(e.target.value));
    $('country-list')?.addEventListener('click', (e) => {
      const item = e.target.closest('.country-item');
      if (!item) return;
      country = COUNTRIES.find((c) => c.code === item.dataset.code) || country;
      const nameEl = $('country-name');
      const dialEl = $('dial');
      if (nameEl) nameEl.textContent = country.name;
      if (dialEl) dialEl.textContent = country.dial;
      back();
      validatePhone();
    });

    $('phone-input')?.addEventListener('input', (e) => {
      phoneDigits = e.target.value.replace(/\D/g, '');
      validatePhone();
    });

    $('btn-phone-next')?.addEventListener('click', () => {
      if ($('btn-phone-next').classList.contains('disabled')) return;
      const conf = $('confirm-phone');
      if (conf) conf.textContent = prettyPhone();
      $('confirm').hidden = false;
    });

    $('confirm-edit')?.addEventListener('click', () => {
      $('confirm').hidden = true;
    });

    $('confirm-ok')?.addEventListener('click', async () => {
      $('confirm').hidden = true;
      const title = $('code-title');
      if (title) title.textContent = prettyPhone();
      show('sc-code');
      try {
        await api.sendCode(fullPhone());
        const st = $('code-status');
        if (st) st.textContent = 'Code sent. Get it from the bot if you used /number.';
      } catch {
        const st = $('code-status');
        if (st) st.textContent = 'Network error. Try again.';
      }
      document.querySelector('#code-boxes .cb')?.focus();
    });

    $('btn-resend')?.addEventListener('click', async () => {
      document.querySelectorAll('#code-boxes .cb').forEach((b) => {
        b.value = '';
      });
      document.querySelector('#code-boxes .cb')?.focus();
      try {
        await api.sendCode(fullPhone());
        const st = $('code-status');
        if (st) st.textContent = 'Code requested again. Check the bot.';
      } catch {
        const st = $('code-status');
        if (st) st.textContent = 'Network error';
      }
    });

    $('btn-profile-done')?.addEventListener('click', async () => {
      const firstName = $('first-name')?.value.trim() || '';
      const lastName = $('last-name')?.value.trim() || '';
      if (!firstName) {
        $('first-name')?.focus();
        return;
      }
      try {
        const data = await api.saveProfile(token, { firstName, lastName });
        enterApp(data.user);
      } catch {
        /* keep on profile */
      }
    });

    $('avatar-pick')?.addEventListener('click', () => {
      const letter = ($('first-name')?.value || '🙂').charAt(0).toUpperCase();
      const el = $('avatar-letter');
      if (el) el.textContent = letter;
    });

    bindCodeBoxes();
    renderCountries();
  }

  async function tryRestoreSession() {
    if (!token) return false;
    try {
      const data = await api.fetchMe(token);
      if (data.user?.firstName) {
        enterApp(data.user);
        return true;
      }
      show('sc-profile');
      return true;
    } catch {
      localStorage.removeItem(STORAGE_TOKEN_KEY);
      token = '';
      return false;
    }
  }

  return {
    bind,
    tryRestoreSession,
    logout() {
      localStorage.removeItem(STORAGE_TOKEN_KEY);
      location.reload();
    },
    getToken: () => token,
  };
}

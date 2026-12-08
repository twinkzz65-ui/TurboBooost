import * as api from './api.js';

function escapeHtml(s) {
  return String(s)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

export async function renderCatalog(token) {
  const catalog = document.getElementById('catalog');
  if (!catalog) return;

  try {
    const data = await api.fetchGifts(token);
    const items = data.items || [];
    if (!items.length) {
      catalog.innerHTML = '<p class="catalog-empty">Каталог пуст</p>';
      return;
    }
    catalog.innerHTML = items
      .map(
        (g) =>
          `<article class="card">` +
          `<div class="em">${escapeHtml(g.emoji || '🎁')}</div>` +
          `<div class="nm">${escapeHtml(g.model)}</div>` +
          `<div class="pr">${escapeHtml(String(g.price))} ${escapeHtml(g.currency)}</div>` +
          `<div class="serial">#${escapeHtml(String(g.serial))}</div>` +
          `</article>`
      )
      .join('');
  } catch {
    catalog.innerHTML = '<p class="catalog-empty">Не удалось загрузить каталог</p>';
  }
}

export function bindAppShell({ logout }) {
  document.getElementById('btn-logout')?.addEventListener('click', () => logout());
}

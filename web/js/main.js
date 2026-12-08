import { initTelegramTheme, createAuthController } from './auth.js';
import { renderCatalog, bindAppShell } from './app.js';

initTelegramTheme();

const auth = createAuthController({
  async onAuthenticated(user, token) {
    bindAppShell({ logout: () => auth.logout() });
    await renderCatalog(token);
  },
});

auth.bind();
auth.tryRestoreSession();

import { platformBrowserDynamic } from '@angular/platform-browser-dynamic';
import { AppModule } from './app/app.module';

let preference: string | null = null;
try { preference = localStorage.getItem('ui-theme'); }
catch { /* El tema del sistema sigue disponible. */ }
document.documentElement.classList.toggle('dark', preference === 'dark'
  || (preference !== 'light' && matchMedia('(prefers-color-scheme: dark)').matches));

platformBrowserDynamic().bootstrapModule(AppModule).catch((error) => console.error(error));

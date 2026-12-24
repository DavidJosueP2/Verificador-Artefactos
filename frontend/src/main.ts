import { platformBrowserDynamic } from '@angular/platform-browser-dynamic';
import { AppModule } from './app/app.module';
import { aplicarTemaInicial } from './app/ui/tema.service';

aplicarTemaInicial(document);

platformBrowserDynamic().bootstrapModule(AppModule).catch((error) => console.error(error));

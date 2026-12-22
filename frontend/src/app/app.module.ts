import { HttpClientModule } from '@angular/common/http';
import { NgModule } from '@angular/core';
import { BrowserModule } from '@angular/platform-browser';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { Check, FileArchive, Layers3, LucideAngularModule, Upload, X } from 'lucide-angular';
import { AppRoutingModule } from './app-routing.module';
import { AppComponent } from './app.component';
import { UiThemeToggle } from './ui/disclosure';
import { UiToaster } from './ui/toast';
import { UiButton } from './ui/primitives';

@NgModule({
  declarations: [AppComponent],
  imports: [
    BrowserModule, NoopAnimationsModule, HttpClientModule, AppRoutingModule,
    LucideAngularModule.pick({ Check, FileArchive, Layers3, Upload, X }), UiThemeToggle, UiToaster, UiButton,
  ],
  bootstrap: [AppComponent],
})
export class AppModule {}

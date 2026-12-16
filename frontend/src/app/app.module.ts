import { HttpClientModule } from '@angular/common/http';
import { NgModule } from '@angular/core';
import { BrowserModule } from '@angular/platform-browser';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { Layers3, LucideAngularModule } from 'lucide-angular';
import { AppRoutingModule } from './app-routing.module';
import { AppComponent } from './app.component';
import { UiThemeToggle } from './ui/disclosure';
import { UiToaster } from './ui/toast';

@NgModule({
  declarations: [AppComponent],
  imports: [
    BrowserModule, NoopAnimationsModule, HttpClientModule, AppRoutingModule,
    LucideAngularModule.pick({ Layers3 }), UiThemeToggle, UiToaster,
  ],
  bootstrap: [AppComponent],
})
export class AppModule {}

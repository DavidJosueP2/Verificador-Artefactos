import { A11yModule } from '@angular/cdk/a11y';
import { OverlayModule } from '@angular/cdk/overlay';
import { HttpClientModule } from '@angular/common/http';
import { NgModule } from '@angular/core';
import { BrowserModule } from '@angular/platform-browser';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { Check, FileArchive, Layers3, LogOut, LucideAngularModule, Monitor, Moon, Sun, Upload, UserRound, X } from 'lucide-angular';
import { AppRoutingModule } from './app-routing.module';
import { AppComponent } from './app.component';
import { UiToaster } from './ui/toast';
import { UiButton } from './ui/primitives';

@NgModule({
  declarations: [AppComponent],
  imports: [
    BrowserModule, NoopAnimationsModule, HttpClientModule, AppRoutingModule, OverlayModule, A11yModule,
    LucideAngularModule.pick({ Check, FileArchive, Layers3, LogOut, Monitor, Moon, Sun, Upload, UserRound, X }), UiToaster, UiButton,
  ],
  bootstrap: [AppComponent],
})
export class AppModule {}

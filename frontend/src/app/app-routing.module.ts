import { NgModule } from '@angular/core';
import { RouterModule, Routes } from '@angular/router';

const routes: Routes = [
  { path: '', redirectTo: 'revisiones/nueva', pathMatch: 'full' },
  {
    path: 'revisiones/nueva',
    loadComponent: () => import('./revision-manual/revision-manual.component').then((module) => module.RevisionManualComponent),
  },
  { path: 'diagnostico', loadComponent: () => import('./home.component').then((module) => module.HomeComponent) },
  { path: 'componentes', loadComponent: () => import('./catalog.component').then((module) => module.CatalogComponent) },
  { path: '**', redirectTo: '' },
];

@NgModule({
  imports: [RouterModule.forRoot(routes, { scrollPositionRestoration: 'top' })],
  exports: [RouterModule],
})
export class AppRoutingModule {}

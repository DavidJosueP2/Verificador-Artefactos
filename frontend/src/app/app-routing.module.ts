import { NgModule } from '@angular/core';
import { RouterModule, Routes } from '@angular/router';

const routes: Routes = [
  { path: '', redirectTo: 'github', pathMatch: 'full' },
  { path: 'acceso', loadComponent: () => import('./acceso/acceso.component').then(module => module.AccesoComponent) },
  {
    path: 'verificaciones',
    loadComponent: () => import('./verificaciones/verificacion.component').then((module) => module.VerificacionComponent),
  },
  {
    path: 'revisiones/nueva',
    loadComponent: () => import('./revision-manual/revision-manual.component').then((module) => module.RevisionManualComponent),
  },
  { path: 'diagnostico', loadComponent: () => import('./home.component').then((module) => module.HomeComponent) },
  { path: 'github', loadComponent: () => import('./github/github.component').then((module) => module.GithubComponent) },
  { path: 'componentes', loadComponent: () => import('./catalog.component').then((module) => module.CatalogComponent) },
  { path: '**', redirectTo: '' },
];

@NgModule({
  imports: [RouterModule.forRoot(routes, { scrollPositionRestoration: 'top' })],
  exports: [RouterModule],
})
export class AppRoutingModule {}

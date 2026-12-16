import { NgModule } from '@angular/core';
import { RouterModule, Routes } from '@angular/router';

const routes: Routes = [
  { path: '', loadComponent: () => import('./home.component').then((module) => module.HomeComponent), pathMatch: 'full' },
  { path: 'componentes', loadComponent: () => import('./catalog.component').then((module) => module.CatalogComponent) },
  { path: '**', redirectTo: '' },
];

@NgModule({
  imports: [RouterModule.forRoot(routes, { scrollPositionRestoration: 'top' })],
  exports: [RouterModule],
})
export class AppRoutingModule {}

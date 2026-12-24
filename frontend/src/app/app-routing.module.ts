import { NgModule } from '@angular/core';
import { RouterModule, Routes } from '@angular/router';
import { requiereSesion } from './acceso/sesion.guard';

const routes: Routes = [
  { path: '', redirectTo: 'proyectos', pathMatch: 'full' },
  { path: 'acceso', loadComponent: () => import('./acceso/acceso.component').then(module => module.AccesoComponent) },
  { path: 'perfil', canActivate: [requiereSesion], loadComponent: () => import('./acceso/perfil.component').then(module => module.PerfilComponent) },
  { path: 'entornos', canActivate: [requiereSesion], loadComponent: () => import('./github/catalogo-entornos.component').then(module => module.CatalogoEntornosComponent) },
  { path: 'inventario', canActivate: [requiereSesion], loadComponent: () => import('./inventario/inventario.component').then(module => module.InventarioComponent) },
  { path: 'proyectos', canActivate: [requiereSesion], loadChildren: () => import('./github/proyectos.routes').then(module => module.proyectosRutas) },
  { path: 'diagnostico', loadComponent: () => import('./home.component').then((module) => module.HomeComponent) },
  { path: 'github', redirectTo: 'proyectos', pathMatch: 'full' },
  { path: 'componentes', loadComponent: () => import('./catalog.component').then((module) => module.CatalogComponent) },
  { path: '**', redirectTo: 'proyectos' },
];

@NgModule({
  imports: [RouterModule.forRoot(routes, { scrollPositionRestoration: 'top' })],
  exports: [RouterModule],
})
export class AppRoutingModule {}

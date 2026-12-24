import { Routes } from '@angular/router';
import { cargarProyecto } from './proyectos.api';

const actividad = () => import('./proyecto-actividad.component').then(x => x.ProyectoActividadComponent);
const formulario = () => import('./proyecto-formulario.component').then(x => x.ProyectoFormularioComponent);
const revision = () => import('./proyecto-revision.component').then(x => x.ProyectoRevisionComponent);

export const proyectosRutas: Routes = [
  { path: '', pathMatch: 'full', loadComponent: () => import('./proyectos.component').then(x => x.ProyectosComponent) },
  { path: 'nuevo', loadComponent: formulario },
  {
    path: ':proyectoId',
    loadComponent: () => import('./proyecto.component').then(x => x.ProyectoComponent),
    resolve: { proyecto: cargarProyecto },
    runGuardsAndResolvers: 'always',
    children: [
      { path: '', pathMatch: 'full', loadComponent: actividad, data: { vista: 'resumen' } },
      { path: 'autorizacion', loadComponent: () => import('./autorizacion.component').then(x => x.AutorizacionComponent) },
      { path: 'configuracion', loadComponent: formulario },
      { path: 'historial', loadComponent: () => import('./proyecto-historial.component').then(x => x.ProyectoHistorialComponent) },
      { path: 'pull-requests', pathMatch: 'full', loadComponent: actividad, data: { vista: 'prs' } },
      { path: 'pull-requests/:numero', loadComponent: actividad, data: { vista: 'pr' } },
      { path: 'revisiones/:revisionId/controles/:controlId', loadComponent: revision, data: { vista: 'control' } },
      { path: 'revisiones/:revisionId/evidencias', loadComponent: revision, data: { vista: 'evidencias' } },
      { path: 'revisiones/:revisionId/sbom', loadComponent: revision, data: { vista: 'sbom' } },
      { path: 'revisiones/:revisionId/bitacora', loadComponent: revision, data: { vista: 'bitacora' } },
      { path: 'revisiones/:revisionId', loadComponent: revision, data: { vista: 'resultado' } },
    ],
  },
];

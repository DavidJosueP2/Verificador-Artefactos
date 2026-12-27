import { detectarCompilacion, validarRutasComponentes } from './deteccion-compilacion';

describe('Detección previa de compilación', () => {
  it('configura un backend Maven y un frontend Angular independientes', () => {
    const partes = detectarCompilacion({ presentes: ['frontend/package-lock.json'], archivos: [
      { ruta: 'backend/pom.xml', herramienta: 'Maven', java: '21', tipoBuild: 'jar', salida: 'target/Backend-0.0.1-SNAPSHOT.jar', certezaSalida: 'declarada' },
      { ruta: 'frontend/package.json', angular: '^22', script: 'build', tipoBuild: 'angular' },
      { ruta: 'frontend/angular.json', proyectosAngular: [{ nombre: 'frontend', salida: 'dist/frontend/browser' }] },
    ] });
    expect(partes.length).toBe(2);
    const backend = partes.find(p => p.nombre === 'backend')!;
    const frontend = partes.find(p => p.nombre === 'frontend')!;
    expect(backend.directorio).toBe('backend');
    expect(backend.comando).toBe('mvn -B -o -DskipTests package');
    expect(backend.salidas).toBe('target/Backend-0.0.1-SNAPSHOT.jar');
    expect(frontend.directorio).toBe('frontend');
    expect(frontend.comando).toContain('npm run build');
    expect(frontend.salidas).toBe('dist/frontend/browser');
  });

  it('conserva la raíz y el lockfile de un workspace npm', () => {
    const partes = detectarCompilacion({ presentes: ['package-lock.json'], archivos: [
      { ruta: 'package.json', script: 'build', workspaces: ['apps/*', 'packages/*'] },
      { ruta: 'apps/api/package.json', script: 'build', tipoBuild: 'nest' },
      { ruta: 'apps/api/tsconfig.build.json', config: 'tsconfig.json' },
      { ruta: 'apps/api/tsconfig.json', salida: 'dist', certezaSalida: 'declarada' },
      { ruta: 'apps/web/package.json', script: 'build', tipoBuild: 'vite' },
      { ruta: 'packages/shared/package.json' },
    ] });
    expect(partes.map(p => p.nombre)).toEqual(['api','web']);
    expect(partes.every(p => p.directorio === '')).toBeTrue();
    expect(partes[0].comando).toContain('--workspace apps/api');
    expect(partes[0].salidas).toBe('apps/api/dist');
    expect(partes[1].salidas).toBe('apps/web/dist');
  });

  it('mantiene editable una configuración no detectada y reconoce Gradle', () => {
    const partes = detectarCompilacion({ presentes: ['web/pnpm-lock.yaml'], archivos: [
      { ruta: 'web/package.json', script: 'build', tipoBuild: 'vite', gestor: 'pnpm' },
      { ruta: 'backend/build.gradle', herramienta: 'Gradle', salida: 'build/libs', certezaSalida: 'convencion' },
    ] });
    expect(partes.find(p => p.nombre === 'web')?.comando).toBe('');
    expect(partes.find(p => p.nombre === 'backend')?.comando).toBe('gradle --offline build');
    expect(partes.find(p => p.nombre === 'backend')?.salidas).toBe('build/libs');
  });

  it('detecta rutas inválidas y solapamientos en la configuración manual', () => {
    const c = { nombre: 'api', directorio: '', comando: 'npm run build', entorno: 'node22', salidas: 'apps/api/dist' };
    expect(validarRutasComponentes([c])).toBeUndefined();
    expect(validarRutasComponentes([{ ...c, salidas: '../ajeno' }])).toContain('inválida');
    expect(validarRutasComponentes([c, { ...c, nombre: 'web', salidas: 'apps/api/dist/sub' }])).toContain('superponen');
  });
});

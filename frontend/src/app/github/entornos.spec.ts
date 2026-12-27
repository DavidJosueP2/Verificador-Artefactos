import { Entorno, ecosistemasConfigurados, recomendar } from './entornos';

describe('Selección de entorno', () => {
  const disponibles = [
    {id:'node18',nodo:'18.20.8',jdk:0}, {id:'node20',nodo:'20.19.5',jdk:0},
    {id:'node22',nodo:'22.22.3',jdk:0,activo:true}, {id:'node24',nodo:'24.11.0',jdk:0},
    {id:'java17-node18',nodo:'18.20.8',jdk:17,gradle:'8.3.0'},
    {id:'java21-node22',nodo:'22.22.3',jdk:21,activo:true},
    {id:'gradle21-node22',nodo:'22.22.3',jdk:21,gradle:'8.14.3'},
  ] as Entorno[];

  it('combina los manifiestos Java y Angular del monorepositorio', () => {
    const seleccion = recomendar(disponibles,{archivos:[
      {ruta:'backend/pom.xml',java:'21',herramienta:'Maven'},
      {ruta:'frontend/package.json',angular:'^22.2.6'},
    ]},'');
    expect(seleccion.id).toBe('java21-node22');
    expect(seleccion.resumen).toContain('Java 21');
  });

  it('elige Java y Node por separado para directorios independientes', () => {
    const simples = [...disponibles.filter(e => !e.jdk),
      {id:'maven21',jdk:21,nodo:''} as Entorno, {id:'gradle17',jdk:17,gradle:'8.3.0',nodo:''} as Entorno];
    expect(recomendar(simples,{archivos:[{ruta:'backend/pom.xml',java:'21'}]},'mvn package').id).toBe('maven21');
    expect(recomendar(simples,{archivos:[{ruta:'frontend/package.json',angular:'^22'}]},'npm ci').id).toBe('node22');
    expect(recomendar(simples,{archivos:[]},'gradle build').id).toBe('gradle17');
  });

  it('respeta rangos, versiones exactas y herramientas aunque el entorno esté inactivo', () => {
    expect(recomendar(disponibles,{archivos:[{ruta:'package.json',node:'>=20 <21'}]},'').id).toBe('node20');
    expect(recomendar(disponibles,{archivos:[{ruta:'.nvmrc',node:'v18.20.8'}]},'').id).toBe('node18');
    expect(recomendar(disponibles,{archivos:[{ruta:'build.gradle.kts',java:'21',herramienta:'Gradle'}]},'').id).toBe('gradle21-node22');
    expect(recomendar(disponibles,{archivos:[]},'npm ci').id).toBe('node22');
  });

  it('deja la selección vacía si los módulos se contradicen o falta la versión', () => {
    const r = recomendar(disponibles,{archivos:[{ruta:'.nvmrc',node:'18'}, {ruta:'web/package.json',angular:'22'}]},'');
    expect(r.id).toBe('');
    expect(r.aviso).toContain('Ningún entorno');
    expect(recomendar(disponibles,{archivos:[{ruta:'pom.xml',java:'25'}]},'mvn').id).toBe('');
  });

  it('identifica las herramientas de los proyectos anteriores al catálogo', () => {
    expect(ecosistemasConfigurados({ comando:'npm ci --offline && npm run build', entorno:null, componentes:null })).toEqual(['npm']);
    expect(ecosistemasConfigurados({ comando:'(cd backend && mvn -o package) && (cd frontend && npm run build)', entorno:null })).toEqual(['npm','maven']);
    expect(ecosistemasConfigurados({ comando:'./gradlew --offline build', entorno:null })).toEqual(['gradle']);
    expect(ecosistemasConfigurados({ comando:null })).toEqual([]);
  });

  it('reutiliza los entornos configurados y evita duplicar sus logotipos', () => {
    expect(ecosistemasConfigurados({ comando:'compilación por componentes', componentes:[
      { entorno:'node22', comando:'npm run build' }, { entorno:'node20', comando:'npm run build' },
      { entorno:'maven21', comando:'mvn package' }, { entorno:'gradle17', comando:'gradle build' },
    ] })).toEqual(['npm','maven','gradle']);
    expect(ecosistemasConfigurados({ comando:'npm run build && mvn package', entorno:'java21-node22' })).toEqual(['npm','maven']);
  });
});

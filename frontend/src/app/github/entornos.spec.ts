import { Entorno, recomendar } from './entornos';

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
});

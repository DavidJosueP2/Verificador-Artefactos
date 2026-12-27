package ec.edu.uta.verificador.entornos;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RequisitosTest {
    @Test
    void reconoceVersionesSinTransferirContenidoDelProyecto() {
        Requisitos r = new Requisitos(new ObjectMapper());
        assertTrue(r.admite("backend/pom.xml"));
        assertTrue(r.admite("frontend/package.json"));
        assertFalse(r.admite("node_modules/ajeno/package.json"));
        assertFalse(r.admite("../otro/package.json"));
        r.leer("backend/pom.xml","<java.version>21</java.version>");
        r.leer("frontend/package.json","{\"engines\":{\"node\":\">=22\"},\"dependencies\":{\"@angular/core\":\"^22.2.6\"},\"name\":\"reservado\"}");
        r.leer("otro/build.gradle.kts","java { languageVersion.set(JavaLanguageVersion.of(17)) }");
        assertEquals("21",r.datos.at("/archivos/0/java").asText());
        assertEquals(">=22",r.datos.at("/archivos/1/node").asText());
        assertEquals("^22.2.6",r.datos.at("/archivos/1/angular").asText());
        assertEquals("17",r.datos.at("/archivos/2/java").asText());
        assertFalse(r.datos.toString().contains("reservado"));
        r.leer("package.json","{");
        assertTrue(r.datos.path("parcial").asBoolean());
    }

    @Test
    void detectaComandosYSalidasSinEjecutarManifiestos() {
        Requisitos r = new Requisitos(new ObjectMapper());
        r.registrar("frontend",true);
        r.registrar("frontend/package-lock.json",false);
        r.leer("frontend/package.json","{\"scripts\":{\"build\":\"ng build\"},\"dependencies\":{\"@angular/core\":\"^22\"}}");
        r.leer("frontend/angular.json","{\"projects\":{\"frontend\":{\"projectType\":\"application\",\"architect\":{\"build\":{\"builder\":\"@angular-devkit/build-angular:application\",\"options\":{\"outputPath\":\"dist/frontend\"}}}}}}");
        r.leer("backend/pom.xml","<project><artifactId>Backend</artifactId><version>0.0.1-SNAPSHOT</version><properties><java.version>21</java.version></properties></project>");
        r.leer("web/package.json","{\"scripts\":{\"build\":\"vite build\"}}");
        r.leer("web/vite.config.ts","export default {build: {outDir: 'public-build'}}");
        r.leer("api/tsconfig.build.json","{/* comentario */\"extends\":\"./tsconfig.json\",}");
        r.leer("api/tsconfig.json","{\"compilerOptions\":{\"outDir\":\"./dist\"}}");
        assertEquals("frontend",r.datos.at("/directorios/0").asText());
        assertEquals("frontend/package-lock.json",r.datos.at("/presentes/0").asText());
        assertEquals("build",r.datos.at("/archivos/0/script").asText());
        assertEquals("dist/frontend/browser",r.datos.at("/archivos/1/proyectosAngular/0/salida").asText());
        assertEquals("target/Backend-0.0.1-SNAPSHOT.jar",r.datos.at("/archivos/2/salida").asText());
        assertEquals("vite",r.datos.at("/archivos/3/tipoBuild").asText());
        assertEquals("public-build",r.datos.at("/archivos/4/salida").asText());
        assertEquals("tsconfig.json",r.datos.at("/archivos/5/config").asText());
        assertEquals("dist",r.datos.at("/archivos/6/salida").asText());
        assertFalse(r.datos.path("parcial").asBoolean());
        assertFalse(r.admite("frontend/package-lock.json"));
        assertFalse(r.admite("frontend/.npmrc"));
    }

    @Test
    void evitaResolverEntidadesXmlYSalidasFueraDelProyecto() {
        Requisitos r = new Requisitos(new ObjectMapper());
        r.leer("pom.xml","<!DOCTYPE project [<!ENTITY xxe SYSTEM 'file:///etc/passwd'>]><project><artifactId>&xxe;</artifactId><version>1</version></project>");
        r.leer("vite.config.js","export default { build: { outDir: '../fuera' } }");
        assertTrue(r.datos.path("parcial").asBoolean());
        assertTrue(r.datos.at("/archivos/0/salida").isMissingNode());
        assertTrue(r.datos.at("/archivos/1/salida").isMissingNode());
    }
}

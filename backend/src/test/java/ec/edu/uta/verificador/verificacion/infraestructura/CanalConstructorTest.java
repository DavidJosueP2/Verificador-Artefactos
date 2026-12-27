package ec.edu.uta.verificador.verificacion.infraestructura;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import ec.edu.uta.verificador.cuentas.dominio.Cuenta;
import ec.edu.uta.verificador.cuentas.interfaces.SesionCuenta;
import ec.edu.uta.verificador.github.aplicacion.ConstruirEnServidor;
import ec.edu.uta.verificador.github.aplicacion.GithubRemoto;
import ec.edu.uta.verificador.github.aplicacion.RepositorioConstrucciones;
import ec.edu.uta.verificador.github.aplicacion.RepositorioGithub;
import ec.edu.uta.verificador.github.dominio.Construccion;
import ec.edu.uta.verificador.github.dominio.ProyectoGithub;
import ec.edu.uta.verificador.verificacion.aplicacion.RepositorioRevisiones;
import ec.edu.uta.verificador.verificacion.aplicacion.RevisarEntrega;
import ec.edu.uta.verificador.verificacion.aplicacion.VistaRevision;
import ec.edu.uta.verificador.verificacion.dominio.Estado;
import ec.edu.uta.verificador.verificacion.dominio.Informe;
import ec.edu.uta.verificador.verificacion.dominio.Resultado;
import org.flywaydb.core.Flyway;
import ec.edu.uta.verificador.autorizaciones.PoliticasFirma;
import ec.edu.uta.verificador.autorizaciones.ClavesFirma;
import ec.edu.uta.verificador.entornos.CatalogoEntornos;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// src/test/python/integracion_constructor.py crea la base desechable y la clave de prueba.
@EnabledIfEnvironmentVariable(named = "CONSTA_PRUEBA_JDBC", matches = "jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/postgres")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "verificador.evidencias.directorio=build/integracion-constructor", "verificador.sca.automatico=false"
})
@AutoConfigureMockMvc
class CanalConstructorTest {
    private static final String SHA = "1234567890abcdef1234567890abcdef12345678";
    @LocalServerPort int puerto;
    @Autowired ConstruirEnServidor constructor;
    @Autowired PoliticasFirma politicas;
    @Autowired ClavesFirma clavesFirma;
    @Autowired CatalogoEntornos catalogo;
    @Autowired RepositorioGithub proyectos;
    @Autowired RevisarEntrega revisiones;
    @Autowired RepositorioRevisiones expedientes;
    @Autowired ObjectMapper json;
    @Autowired MockMvc mvc;
    @Autowired DiscoEvidencias disco;
    @MockBean GithubRemoto github;
    @Autowired RepositorioConstrucciones cola;
    @Autowired JdbcTemplate jdbc;
    @Autowired TrabajoInventario inventario;
    @MockBean MotorGrype grype;
    private static Path autoridadPrueba;
    private static final UUID ANTERIOR = UUID.randomUUID();
    private static final UUID ANTERIOR_QUINCE = UUID.randomUUID();
    private static final UUID ANTERIOR_VEINTE = UUID.randomUUID();
    private static final UUID PARCIAL = UUID.randomUUID();
    private static final UUID PENDIENTE = UUID.randomUUID();

    @DynamicPropertySource
    static void prepararVersionAnterior(DynamicPropertyRegistry propiedades) throws Exception {
        Path directorio = autoridadPrueba = Files.createTempDirectory("consta-prueba-");
        Files.write(directorio.resolve("operadores"), "75".getBytes(StandardCharsets.UTF_8));
        propiedades.add("verificador.autoridad.directorio", directorio::toString);
        propiedades.add("spring.datasource.url", () -> System.getenv("CONSTA_PRUEBA_JDBC"));
        Flyway anterior = Flyway.configure().dataSource(System.getenv("CONSTA_PRUEBA_JDBC"), "postgres",
            System.getenv("SPRING_DATASOURCE_PASSWORD")).target("8").load();
        anterior.migrate();
        ObjectMapper mapper = new ObjectMapper();
        ObjectNode informe = mapper.createObjectNode()
            .put("perfil", PerfilVerificacion.VERSION_INTERNA).put("decision", "SATISFACE_PERFIL");
        ArrayNode controles = informe.putArray("controles");
        for (Resultado.Control c : Informe.obligatorios(PerfilVerificacion.VERSION_INTERNA)) {
            controles.addObject().put("id", c.id).put("estado", "ACREDITADO");
        }
        try (Connection db = anterior.getConfiguration().getDataSource().getConnection();
             PreparedStatement insertar = db.prepareStatement("INSERT INTO verificacion_entrega " +
                "(id,nombre,bytes,estado,informe,evaluaciones_controles) VALUES (?,'entrega.zip',3,'COMPLETADA',?::jsonb,?::jsonb)")) {
            insertar.setObject(1, ANTERIOR);
            insertar.setString(2, informe.toString());
            insertar.setString(3, "[{\"id\":\"CV-B14.2\",\"version\":\"2.0.0\",\"estado\":\"ACREDITADO\"}]");
            insertar.executeUpdate();
            ObjectNode informeQuince = mapper.createObjectNode()
                .put("perfil", Informe.INTERNO_V2).put("decision", "SATISFACE_PERFIL");
            ArrayNode controlesQuince = informeQuince.putArray("controles");
            for (Resultado.Control c : Informe.obligatorios(Informe.INTERNO_V2)) {
                controlesQuince.addObject().put("id",c.id).put("estado","ACREDITADO");
            }
            insertar.setObject(1, ANTERIOR_QUINCE);
            insertar.setString(2, informeQuince.toString());
            insertar.setString(3, "[{\"id\":\"CV-B19.1\",\"version\":\"1.0.0\",\"estado\":\"ACREDITADO\"}]");
            insertar.executeUpdate();
            ObjectNode informeVeinte = mapper.createObjectNode()
                .put("perfil", Informe.INTERNO_V3).put("decision", "SATISFACE_PERFIL");
            ArrayNode controlesVeinte = informeVeinte.putArray("controles");
            for (Resultado.Control c : Informe.obligatorios(Informe.INTERNO_V3)) {
                controlesVeinte.addObject().put("id",c.id).put("estado","ACREDITADO");
            }
            insertar.setObject(1, ANTERIOR_VEINTE);
            insertar.setString(2, informeVeinte.toString());
            insertar.setString(3, "[{\"id\":\"CV-B11.1\",\"version\":\"1.0.0\",\"estado\":\"ACREDITADO\"}]");
            insertar.executeUpdate();
            insertar.setObject(1, PARCIAL);
            insertar.setString(2, "{\"controles\":[{\"id\":\"CV-B14.2\",\"estado\":\"INDETERMINADO\"}]}");
            insertar.setString(3, null);
            insertar.executeUpdate();
            db.createStatement().executeUpdate("INSERT INTO github_proyecto " +
                "(id,usuario_github,instalacion,repositorio,nombre_repositorio,nombre_proyecto,workflow,patron_artefacto,comando,salidas) " +
                "VALUES ('" + ANTERIOR + "',75,2,123,'prueba/previa','Previa',0,'zip-{intento}','build','dist')");
            db.createStatement().executeUpdate("INSERT INTO github_construccion " +
                "(id,proyecto,clave,revision,referencia,comando,salidas,estado,entrega) VALUES " +
                "('" + ANTERIOR + "','" + ANTERIOR + "','previa','" + SHA + "','main','build','dist','COMPLETADA','" + ANTERIOR + "')," +
                "('" + ANTERIOR_QUINCE + "','" + ANTERIOR + "','previa-quince','" + SHA + "','main','build','dist','COMPLETADA','" + ANTERIOR_QUINCE + "')," +
                "('" + ANTERIOR_VEINTE + "','" + ANTERIOR + "','previa-veinte','" + SHA + "','main','build','dist','COMPLETADA','" + ANTERIOR_VEINTE + "')," +
                "('" + PARCIAL + "','" + ANTERIOR + "','parcial','" + SHA + "','main','build','dist','COMPLETADA','" + PARCIAL + "')," +
                "('" + PENDIENTE + "','" + ANTERIOR + "','cola','" + SHA + "','main','build','dist','EN_COLA',null)");
        }
    }

    @Test
    void inventarioHistoricoYCorreccionesNoMutanElInforme() throws Exception {
        MockHttpSession titular = sesion(909);
        UUID uno = UUID.randomUUID(), dos = UUID.randomUUID();
        for (UUID proyecto : new UUID[]{uno, dos}) {
            jdbc.update("INSERT INTO github_proyecto(id,usuario_github,instalacion,repositorio,nombre_repositorio," +
                "nombre_proyecto,workflow,patron_artefacto) VALUES(?,909,52,?,'org/repo','proyecto',1,'producto-{intento}')",
                proyecto,proyecto.equals(uno) ? 345 : 346);
        }
        UUID primera = evidencia(uno, null, "1.0", true, 1);
        evidencia(dos,null,"1.0",false,2);
        UUID reciente = evidencia(uno,23,"3.0",true,3);
        ec.edu.uta.verificador.github.aplicacion.ResumenProyecto resumen = proyectos.proyectos(909).stream()
            .filter(p -> uno.equals(p.proyecto.id)).findFirst().get();
        assertEquals(reciente, resumen.ultimaRevision.id);
        assertEquals(Integer.valueOf(23), resumen.ultimaRevision.pr);
        assertEquals("SATISFACE_PERFIL", resumen.ultimaRevision.decision);
        assertEquals(java.util.Collections.singletonList(23),
            proyectos.pullsRegistrados(uno, java.util.Arrays.asList(23, 99)));
        assertTrue(proyectos.pullsRegistrados(dos, java.util.Arrays.asList(23, 99)).isEmpty());
        inventario.indexar();
        inventario.indexar();
        String api = "/api/inventario";
        String url = api + "/sbom/" + primera + "/sbom.cdx.json";
        mvc.perform(get(api).session(titular)).andExpect(status().isOk())
            .andExpect(jsonPath("$.versiones").value(1)).andExpect(jsonPath("$.proyectos").value(2));
        mvc.perform(get(api).param("ambito","pr").session(titular)).andExpect(jsonPath("$.filas[0].version").value("3.0"));
        String variante = jdbc.queryForObject("SELECT variante FROM inv_componente i JOIN inv_documento d ON d.id=i.documento " +
            "WHERE d.entrega=?",String.class,primera);
        mvc.perform(get(api+"/versiones/"+variante).session(titular)).andExpect(status().isOk())
            .andExpect(jsonPath("$[0].relacion").value("Transitiva")).andExpect(jsonPath("$[1].relacion").value("Directa"));
        mvc.perform(get(api+"/versiones/"+variante).session(sesion(76))).andExpect(status().isNotFound());
        String original = jdbc.queryForObject("SELECT informe::text FROM verificacion_entrega WHERE id=?",String.class,primera);
        inventario.analizar();
        mvc.perform(get(url).session(titular)).andExpect(jsonPath("$.estado").value("FALLIDO"));
        when(grype.vigente()).thenReturn(true);
        grype.construida = java.time.Instant.now();
        String sin = "{\"matches\":[]}";
        String con = "{\"matches\":[" + coincidencia("GHSA-ejemplo") + "," + coincidencia("CVE-TEST-1") + "]}";
        for (int paso = 0; paso < 3; paso++) {
            grype.identidad = "prueba-" + paso;
            jdbc.update("UPDATE sca_base SET valida=true,identidad=?,construida=now()",grype.identidad);
            when(grype.analizar(any())).thenReturn((paso == 1 ? con : sin).getBytes(StandardCharsets.UTF_8));
            inventario.analizar();
            mvc.perform(get(url).session(titular)).andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value(paso == 1 ? "CON_HALLAZGOS" : "SIN_HALLAZGOS"))
                .andExpect(jsonPath("$.componentes[0].hallazgos.length()").value(paso == 1 ? 1 : 0));
        }
        String id = jdbc.queryForObject("SELECT a.id::text FROM sca_analisis a JOIN inv_documento d ON a.documento=d.id " +
            "WHERE d.entrega=? AND a.base='prueba-1'",String.class,primera);
        String archivo = api + "/analisis/" + id + "/vulnerabilities.json";
        String prefijo = "proyecto-" + SHA.substring(0, 8) + "-" + primera.toString().substring(0, 8) + "-";
        assertEquals(prefijo + "sbom.cdx.json", proyectos.nombreDeEntrega(primera).get().archivo("sbom.cdx.json"));
        mvc.perform(get(archivo).session(titular)).andExpect(status().isOk())
            .andExpect(header().string("Content-Disposition", "attachment; filename=\"" + prefijo +
                "vulnerabilities-sbom.cdx-" + id.substring(0, 8) + ".json\""))
            .andExpect(content().bytes(con.getBytes(StandardCharsets.UTF_8)));
        mvc.perform(get(archivo).session(sesion(76))).andExpect(status().isNotFound());
        mvc.perform(get(url).param("analisis",id).session(titular)).andExpect(jsonPath("$.estado").value("CON_HALLAZGOS"));
        evidencia(uno,null,"2.0",true,4);
        inventario.indexar();
        mvc.perform(get(api).session(titular)).andExpect(jsonPath("$.versiones").value(2))
            .andExpect(jsonPath("$.familias").value(1));
        mvc.perform(get(api).param("ambito","historico").session(titular)).andExpect(jsonPath("$.versiones").value(3));
        String solicitar = api+"/"+jdbc.queryForObject("SELECT id::text FROM inv_documento WHERE entrega=?",String.class,primera)+"/reevaluar";
        mvc.perform(post(solicitar).header("X-Verificador-Operacion","1").session(sesion(76))).andExpect(status().isNotFound());
        mvc.perform(post(solicitar).header("X-Verificador-Operacion","1").session(titular)).andExpect(status().isAccepted());
        when(grype.analizar(any())).thenThrow(new java.io.IOException());
        grype.identidad = "base-nueva";
        inventario.analizar();
        mvc.perform(get(url).session(titular)).andExpect(jsonPath("$.estado").value("FALLIDO"));
        assertEquals(original,jdbc.queryForObject("SELECT informe::text FROM verificacion_entrega WHERE id=?",String.class,primera));
    }

    private String coincidencia(String aviso) {
        return "{\"vulnerability\":{\"id\":\""+aviso+"\",\"severity\":\"High\",\"fix\":{\"versions\":[\"2.0\"]}}," +
            "\"relatedVulnerabilities\":[{\"id\":\"CVE-TEST-1\"}],\"artifact\":{\"name\":\"uno\",\"version\":\"1.0\"," +
            "\"purl\":\"pkg:npm/uno@1.0\"}}";
    }

    private UUID evidencia(UUID proyecto,Integer pr,String version,boolean directa,int paso) throws Exception {
        UUID id = UUID.randomUUID();
        Path fichero = disco.evidencia(id, "sbom.cdx.json");
        Files.createDirectories(fichero.getParent());
        ObjectNode bom = json.createObjectNode().put("bomFormat","CycloneDX").put("specVersion","1.5");
        bom.putObject("metadata").putObject("component").put("bom-ref","root");
        bom.putArray("components").addObject().put("name","uno").put("version",version)
            .put("purl","pkg:npm/uno@"+version).put("bom-ref","paquete");
        ArrayNode grafo = bom.putArray("dependencies");
        grafo.addObject().put("ref","root").putArray("dependsOn").add(directa ? "paquete" : "modulo");
        if (!directa) grafo.addObject().put("ref","modulo").putArray("dependsOn").add("paquete");
        json.writeValue(fichero.toFile(),bom);
        ObjectNode informe = json.createObjectNode().put("decision","SATISFACE_PERFIL");
        informe.putObject("evidencias").put("sbom.cdx.json",DiscoEvidencias.sha256(fichero));
        jdbc.update("INSERT INTO verificacion_entrega(id,nombre,bytes,estado,informe) VALUES(?,'a.zip',1,'COMPLETADA',?::jsonb)",id,informe.toString());
        jdbc.update("INSERT INTO github_construccion(id,proyecto,clave,revision,referencia,pr,comando,salidas,estado,entrega,creada_en) " +
            "VALUES(?,?,?,?,'main',?,'node','dist','COMPLETADA',?,now()+?*interval '1 minute')",
            id,proyecto,id.toString(),SHA,pr,id,paso);
        return id;
    }

    private void comprobarMigracion() throws Exception {
        assertEquals(10, json.valueToTree(revisiones.consultar(ANTERIOR).get().informe).path("controles").size());
        String base = "/api/verificaciones/";
        mvc.perform(get(base + ANTERIOR + "/controles/CV-B14.2").session(sesion(75)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.especificacion.version").value("2.0.0"));
        mvc.perform(get(base + PARCIAL + "/controles/CV-B14.2").session(sesion(75)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.resultado.estado").value("INDETERMINADO"))
            .andExpect(jsonPath("$.evaluacion").doesNotExist());
        mvc.perform(get(base + ANTERIOR + "/controles/CV-B19.1").session(sesion(75))).andExpect(status().isNotFound());
        assertEquals(15, json.valueToTree(revisiones.consultar(ANTERIOR_QUINCE).get().informe).path("controles").size());
        mvc.perform(get(base + ANTERIOR_QUINCE + "/controles/CV-B19.1").session(sesion(75)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.especificacion.version").value("1.0.0"));
        mvc.perform(get(base + ANTERIOR_QUINCE + "/controles/CV-B03.1").session(sesion(75))).andExpect(status().isNotFound());
        assertFalse(expedientes.publicacion(ANTERIOR_QUINCE).isPresent());
        JsonNode historicoVeinte = json.valueToTree(revisiones.consultar(ANTERIOR_VEINTE).get().informe);
        assertEquals(Informe.INTERNO_V3,historicoVeinte.path("perfil").asText());
        assertEquals(20,historicoVeinte.path("controles").size());
        assertEquals("SATISFACE_PERFIL",historicoVeinte.path("decision").asText());
        mvc.perform(get(base + ANTERIOR_VEINTE + "/controles/CV-B11.1").session(sesion(75)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.especificacion.version").value("1.0.0"));
        mvc.perform(get(base + ANTERIOR_VEINTE + "/controles/CV-B18.1").session(sesion(75)))
            .andExpect(status().isNotFound());
        // El expediente histórico con sólo el resumen conserva la interpretación aplicable.
        jdbc.update("UPDATE verificacion_entrega SET evaluaciones_controles=NULL WHERE id=?",ANTERIOR_QUINCE);
        mvc.perform(get(base + ANTERIOR_QUINCE + "/controles/CV-B19.1").session(sesion(75)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.especificacion.version").value("1.0.0"))
            .andExpect(jsonPath("$.evaluacion").doesNotExist());
        CompletableFuture<Optional<Construccion>> paralelo = CompletableFuture.supplyAsync(cola::reclamar);
        Optional<Construccion> primero = cola.reclamar();
        Optional<Construccion> segundo = paralelo.get(15, TimeUnit.SECONDS);
        assertNotEquals(primero.isPresent(), segundo.isPresent());
        Construccion trabajo = primero.orElseGet(segundo::get);
        assertEquals(PENDIENTE, trabajo.id);
        assertFalse(cola.avanzar(trabajo.id, UUID.randomUUID(), Construccion.Etapa.COMPILACION, "otro"));
        assertTrue(cola.avanzar(trabajo.id, trabajo.reclamo, Construccion.Etapa.COMPILACION, "avance"));
        Construccion observado = cola.buscar(ANTERIOR, PENDIENTE).get();
        assertEquals("COMPILACION", observado.progreso.etapa);
        assertNotNull(observado.progreso.contacto);
        assertNotNull(observado.progreso.desde);
        assertEquals("avance", observado.bitacora);
        assertTrue(cola.avanzar(trabajo.id, trabajo.reclamo, Construccion.Etapa.COMPILACION, null));
        Construccion siguiente = cola.buscar(ANTERIOR, PENDIENTE).get();
        assertEquals(observado.progreso.desde, siguiente.progreso.desde);
        assertEquals("avance", siguiente.bitacora);
        String revision = "/api/github/proyectos/" + ANTERIOR + "/revisiones/" + PENDIENTE;
        mvc.perform(get(revision).session(sesion(75))).andExpect(status().isOk())
            .andExpect(jsonPath("$.progreso.etapa").value("COMPILACION"))
            .andExpect(jsonPath("$.progreso.contacto").exists())
            .andExpect(jsonPath("$.bitacora").doesNotExist()).andExpect(jsonPath("$.reclamo").doesNotExist());
        mvc.perform(get(revision + "/bitacora").session(sesion(75)))
            .andExpect(status().isOk()).andExpect(content().string("avance"));
        mvc.perform(get(revision + "/bitacora").param("descargar", "true").session(sesion(75)))
            .andExpect(status().isOk()).andExpect(header().string("Content-Disposition",
                "attachment; filename=\"Previa-" + SHA.substring(0, 8) + "-" + PENDIENTE.toString().substring(0, 8) + "-compilacion.log\""));
        mvc.perform(get(revision + "/bitacora").session(sesion(76))).andExpect(status().isNotFound());
        assertTrue(cola.guardarFuente(trabajo.id, trabajo.reclamo, 123, "prueba/previa", SHA, "a"));
        assertTrue(cola.guardarFuente(trabajo.id, trabajo.reclamo, 123, "prueba/previa", SHA, "a"));
        assertFalse(cola.guardarFuente(trabajo.id, trabajo.reclamo, 123, "prueba/previa", SHA, "b"));
        assertTrue(cola.recibir(trabajo.id, trabajo.reclamo));
        assertFalse(cola.recibir(trabajo.id, trabajo.reclamo));
        assertFalse(cola.avanzar(trabajo.id, trabajo.reclamo, Construccion.Etapa.ENVIO, "tardío"));
        jdbc.update("INSERT INTO verificacion_entrega (id,nombre,bytes,estado) VALUES (?, 'demo.zip',3,'EN_EJECUCION')",
            trabajo.id);
        cola.guardarEntrega(trabajo.id, trabajo.id, "completa");
        expedientes.informarProgreso(trabajo.id, "LOCAL-02", 2, 10);
        mvc.perform(get(base + trabajo.id).session(sesion(75))).andExpect(status().isOk())
            .andExpect(jsonPath("$.progreso.actual").value("LOCAL-02"))
            .andExpect(jsonPath("$.progreso.evaluados").value(2))
            .andExpect(jsonPath("$.progreso.total").value(10));
        mvc.perform(get(base + trabajo.id).session(sesion(76))).andExpect(status().isNotFound());
        expedientes.fallar(trabajo.id, "Fin de prueba sintética", java.util.Collections.emptyList());
        assertNull(revisiones.consultar(trabajo.id).get().progreso);
        cola.fallar(trabajo.id, "Fin de prueba sintética", null);
    }

    private static String firmar(String documento, KeyPair clave) throws Exception {
        Signature firma = Signature.getInstance("SHA256withECDSAinP1363Format");
        firma.initSign(clave.getPrivate());
        firma.update(documento.getBytes(StandardCharsets.UTF_8));
        return Base64.getEncoder().encodeToString(firma.sign());
    }

    @Test
    void desdeLaSolicitudManualHastaLaDescargaDelTitular() throws Exception {
        comprobarMigracion();
        ProyectoGithub.Componente api = new ProyectoGithub.Componente(), web = new ProyectoGithub.Componente();
        api.nombre="API"; api.directorio=""; api.comando="npm ci --offline --no-audit --no-fund && node construir.js api"; api.salidas="dist/api"; api.entorno="node18";
        web.nombre="Web"; web.directorio=""; web.comando="npm ci --offline --no-audit --no-fund && node construir.js web"; web.salidas="dist/web"; web.entorno="node18";
        ProyectoGithub proyecto = proyectos.guardar(new ProyectoGithub(UUID.randomUUID(), 75, 1, 321,
            "sintetico/constructor", "Prueba sintética", 0, "entrega-{intento}", true,null,null,null,null,new ProyectoGithub.Componente[]{api,web}));
        assertEquals(2,proyecto.componentes.length);
        mvc.perform(get("/api/github/entornos").session(sesion(75))).andExpect(status().isOk())
            .andExpect(jsonPath("$.operador").value(true)).andExpect(jsonPath("$.entornos.length()").value(17));
        mvc.perform(get("/api/constructor/entornos")).andExpect(status().isUnauthorized());
        assertThrows(SecurityException.class, () -> catalogo.gestionar(99,"node18","preparar"));
        assertThrows(IllegalStateException.class, () -> catalogo.gestionar(75,"node18","pausar"));
        assertTrue(catalogo.plan().stream().anyMatch(fila -> "node18".equals(fila.get("id"))));
        CatalogoEntornos.Informe parte = new CatalogoEntornos.Informe();
        parte.solicitud = 1;
        parte.estado = "LISTO";
        parte.imagen = System.getenv("CONSTA_PRUEBA_IMAGEN_NPM");
        catalogo.gestionar(75,"node18","preparar");
        catalogo.informar("node18",parte);
        assertNull(catalogo.imagen("node18","npm",true));
        parte.solicitud = 2;
        catalogo.informar("node18",parte);
        assertNull(catalogo.imagen("node18","spring-angular",true));
        assertEquals(parte.imagen,catalogo.imagen("node18","npm",true));
        when(github.tokenInstalacion(any())).thenReturn("prueba");
        when(github.repositorioInstalado(any(), anyString())).thenReturn(json.createObjectNode()
            .put("id", 321).put("full_name", proyecto.nombreRepositorio).put("default_branch", "main"));
        when(github.administra(anyString(), anyString())).thenReturn(true);
        when(github.revisionRama(anyString(), anyString(), eq("main"))).thenReturn(SHA);
        doAnswer(inv -> {
            fuente(inv.getArgument(3));
            return null;
        }).when(github).descargarFuente(eq(proyecto.nombreRepositorio), anyString(), eq(SHA), any());

        politicas.informarImagenes(System.getenv("CONSTA_PRUEBA_IMAGEN_NPM"), null);
        assertEquals("PENDIENTE", politicas.consultar(proyecto,true).path("estado").asText());
        ProyectoGithub sinRol = new ProyectoGithub(UUID.randomUUID(), 87, 2, 22, "org/otro", "Otro",
            0, "entrega-{intento}", true, "npm run build", "dist");
        assertThrows(SecurityException.class,
            () -> politicas.gestionar(sinRol,"otro",new PoliticasFirma.Solicitud(),false));
        KeyPairGenerator generador = KeyPairGenerator.getInstance("EC");
        generador.initialize(256);
        KeyPair clave = generador.generateKeyPair();
        jdbc.update("INSERT INTO cuenta(id,github_id,usuario) VALUES (75,75,'prueba') ON CONFLICT (id) DO NOTHING");
        ClavesFirma.Solicitud registroClave=new ClavesFirma.Solicitud();
        registroClave.accion="REGISTRAR";
        registroClave.motivo="Prueba de inscripción";
        registroClave.publicaNueva=Base64.getEncoder().encodeToString(clave.getPublic().getEncoded());
        registroClave.documento=clavesFirma.gestionar(75,"prueba",registroClave,false,true).path("documento").asText();
        registroClave.firmaNueva=firmar(registroClave.documento,clave);
        clavesFirma.gestionar(75,"prueba",registroClave,true,true);
        PoliticasFirma.Solicitud s = new PoliticasFirma.Solicitud();
        s.perfil = "componentes";
        s.ramas = "main\nprueba/*";
        s.motivo = "Prueba de aprobación";
        s.dias = 7;
        s.accion = "APROBAR";
        s.publica = Base64.getEncoder().encodeToString(clave.getPublic().getEncoded());
        s.documento = politicas.gestionar(proyecto,"prueba",s,false).path("documento").asText();
        assertEquals("node18",json.readTree(s.documento).at("/componentes/0/entorno").asText());
        assertEquals(2,json.readTree(s.documento).path("huellas").size());
        String originalPreparado = s.documento;
        s.documento = originalPreparado.replace("node construir.js","node distinto.js");
        s.firma = firmar(s.documento, clave);
        assertThrows(SecurityException.class, () -> politicas.gestionar(proyecto,"prueba",s,true));
        s.documento = originalPreparado;
        s.firma = "falsa";
        assertThrows(SecurityException.class, () -> politicas.gestionar(proyecto,"prueba",s,true));
        s.firma = firmar(s.documento, clave);
        String huella = politicas.gestionar(proyecto,"prueba",s,true).path("huella").asText();
        assertThrows(IllegalStateException.class, () -> politicas.gestionar(proyecto,"prueba",s,true));
        assertEquals("VIGENTE", politicas.consultar(proyecto,true).path("estado").asText());
        Path ancla = autoridadPrueba.resolve(proyecto.id+".sha256");
        byte[] cabeza = Files.readAllBytes(ancla);
        Files.write(ancla,new byte[64]);
        assertThrows(IllegalStateException.class, () -> politicas.consultar(proyecto,true));
        Files.write(ancla,cabeza);
        constructor.iniciar(proyecto.id, 75, "prueba");
        UUID id = constructor.listar(proyecto.id, 75).get(0).id;
        assertEquals(0, cola.buscar(proyecto.id, id).get().progreso.delante);
        ejecutarWorker();
        Construccion.Progreso progreso = cola.buscar(proyecto.id, id).get().progreso;
        assertEquals("ENVIO", progreso.etapa);
        assertNotNull(progreso.inicio);
        assertNotNull(progreso.fin);
        VistaRevision vista = revisiones.consultar(id).orElse(null);
        assertNotNull(vista, constructor.buscar(proyecto.id, id, 75).get().bitacora);
        for (int intento = 0; intento < 180 && vista.estado != Estado.COMPLETADA && vista.estado != Estado.FALLIDA; intento++) {
            Thread.sleep(500);
            vista = revisiones.consultar(id).get();
        }
        assertEquals(Estado.COMPLETADA, vista.estado);
        assertNull(vista.progreso);
        assertEquals(Boolean.TRUE, jdbc.queryForObject("SELECT controles_evaluados=27 AND controles_total=27 " +
            "AND control_actual IS NULL FROM verificacion_entrega WHERE id=?", Boolean.class, id));
        JsonNode informe = json.valueToTree(vista.informe);
        assertEquals(Informe.INTERNO_V4, informe.path("perfil").asText());
        assertEquals(27, vista.controlesDetallados.size());
        assertEquals("SATISFACE_PERFIL", informe.path("decision").asText(), informe.path("controles").toString());
        String ruta = "/api/verificaciones/" + id;
        MockHttpSession titular = sesion(75);
        for (String control : vista.controlesDetallados) {
            JsonNode evaluacion = vista.evaluacion(control);
            mvc.perform(get(ruta + "/controles/" + control).session(titular))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.especificacion.version").value(evaluacion.path("version").asText()))
                .andExpect(jsonPath("$.evaluacion.estado").value("ACREDITADO"))
                .andExpect(jsonPath("$.especificacion.verificaciones.length()").value(evaluacion.path("verificaciones").size()));
        }
        JsonNode constancia = json.readTree(disco.evidencia(id,"construccion.json").toFile());
        String shaContrato = constancia.path("sha256Contrato").asText();
        assertEquals(shaContrato, DiscoEvidencias.sha256(disco.evidencia(id,"contrato-construccion.json")));
        mvc.perform(get("/api/verificaciones/tipos-construccion/constructor-contenedor/v1/1.0.0"))
            .andExpect(status().isOk()).andExpect(content().bytes(Files.readAllBytes(disco.evidencia(id,"contrato-construccion.json"))));
        assertEquals(constancia.path("sha256SbomWorkspace").asText(), constancia.at("/recibo/sha256SbomWorkspace").asText());
        assertEquals("antes-del-comando", constancia.at("/recibo/momentoSbom").asText());
        assertEquals("servicio-constructor", constancia.at("/emision/autoridad").asText());
        assertEquals("recibo-worker", constancia.path("origenCampos").path("/predicate/buildDefinition/internalParameters/modulos").asText());
        JsonNode publicacion = expedientes.publicacion(id).get();
        assertEquals(id.toString(),publicacion.path("revision").asText());
        assertEquals(informe.path("evidencias").path("procedencia.json").asText(),publicacion.at("/archivos/0/sha256").asText());
        assertThrows(org.springframework.dao.DataAccessException.class,
            () -> jdbc.update("UPDATE verificacion_entrega SET publicacion=NULL WHERE id=?",id));
        JsonNode recibo = json.readTree(disco.evidencia(id,"construccion.json").toFile()).at("/recibo/ejecucion");
        assertEquals(2,recibo.size());
        assertEquals("514056e65d3e9d2c5658713f2eff5399110f7033efc1922bb3d92c5e1735a4e3d23bb1a20c61647c646c857d53d57e97e6469ab00f3fa0b72ab440f0dd3e3a3f",
            recibo.at("/0/recursos/0/huella").asText());
        assertFalse(recibo.at("/0/recursos/0/reutilizado").asBoolean());
        assertTrue(recibo.at("/1/recursos/0/reutilizado").asBoolean());
        for (String nombre : new String[]{"procedencia.json", "construccion.json", "publicacion.json", "contrato-construccion.json"}) {
            String url = ruta + "/evidencias/" + nombre;
            Path archivo = disco.evidencia(id, nombre);
            assertEquals(informe.path("evidencias").path(nombre).asText(), DiscoEvidencias.sha256(archivo));
            mvc.perform(get(url).session(titular)).andExpect(status().isOk()).andExpect(content().bytes(Files.readAllBytes(archivo)))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"Prueba-sintetica-" + SHA.substring(0,8)
                    + "-" + id.toString().substring(0,8) + "-" + nombre + "\""));
            mvc.perform(get(url).session(sesion(76))).andExpect(status().isNotFound());
            mvc.perform(get(url)).andExpect(status().isNotFound());
        }
        mvc.perform(get(ruta + "/artefacto").session(titular)).andExpect(status().isOk())
            .andExpect(content().bytes(Files.readAllBytes(disco.evidencia(id, "producto.zip"))));
        inventario.indexar();
        inventario.indexar();
        String inventarios = "/api/inventario";
        String sbom = inventarios + "/sbom/" + id + "/sbom.workspace.cdx.json";
        mvc.perform(get(inventarios)).andExpect(status().isUnauthorized());
        mvc.perform(get(inventarios).param("ambito","historico").session(sesion(76)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.versiones").value(0));
        mvc.perform(get(inventarios).param("ambito","historico").session(titular))
            .andExpect(status().isOk()).andExpect(jsonPath("$.versiones").isNumber());
        mvc.perform(get(sbom).session(sesion(76))).andExpect(status().isNotFound());
        mvc.perform(get(sbom).session(titular)).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("PENDIENTE"));
        assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM inv_documento WHERE entrega=?", Integer.class,id));
        String autorizacion = ruta + "/evidencias/autorizacion.json";
        mvc.perform(get(autorizacion).session(sesion(76))).andExpect(status().isNotFound());
        mvc.perform(get(autorizacion).session(titular)).andExpect(status().isOk());
        JsonNode declaracion = json.readTree(disco.evidencia(id,"procedencia.json").toFile());
        assertEquals(huella, declaracion.at("/predicate/buildDefinition/externalParameters/authorizationSha256").asText());
        String claveConstructor = politicas.consultar(proyecto,true).path("claveConstructor").asText();
        byte[] evidencia = politicas.evidencia(huella);
        assertFalse(politicas.comprobarHistorica(evidencia,declaracion,claveConstructor,true));
        ObjectNode otraRama = declaracion.deepCopy();
        ((ObjectNode)otraRama.at("/predicate/buildDefinition/externalParameters")).put("ref","refs/heads/pruebas/otra");
        assertFalse(politicas.comprobarHistorica(evidencia,otraRama,claveConstructor,false));
        ObjectNode sobreAlterado = (ObjectNode) json.readTree(evidencia);
        sobreAlterado.put("firma","AA==");
        assertFalse(politicas.comprobarHistorica(json.writeValueAsBytes(sobreAlterado),declaracion,claveConstructor,false));
        String urlPolitica = "/api/github/proyectos/" + proyecto.id + "/autorizacion";
        mvc.perform(get(urlPolitica + "/1").session(titular)).andExpect(status().isOk())
            .andExpect(content().bytes(evidencia));
        mvc.perform(get(urlPolitica + "/1").session(sesion(76))).andExpect(status().isNotFound());
        parte.estado = "RESTAURANDO";
        catalogo.informar("node18",parte);
        assertEquals("VIGENTE",politicas.consultar(proyecto,true).path("estado").asText());
        assertNull(catalogo.imagen("node18","npm",true));
        parte.estado = "LISTO";
        parte.imagen = "sha256:" + String.join("", java.util.Collections.nCopies(64,"0"));
        catalogo.informar("node18",parte);
        assertEquals("IMAGEN_CAMBIADA", politicas.consultar(proyecto,true).path("estado").asText());
        parte.imagen = System.getenv("CONSTA_PRUEBA_IMAGEN_NPM");
        catalogo.informar("node18",parte);
        assertEquals("VIGENTE",politicas.consultar(proyecto,true).path("estado").asText());
        KeyPair renovada=generador.generateKeyPair();
        ClavesFirma.Solicitud cambio=new ClavesFirma.Solicitud();
        cambio.accion="RENOVAR";
        cambio.version=1;
        cambio.motivo="Rotación de prueba";
        cambio.publicaAnterior=s.publica;
        cambio.publicaNueva=Base64.getEncoder().encodeToString(renovada.getPublic().getEncoded());
        cambio.documento=clavesFirma.gestionar(75,"prueba",cambio,false,true).path("documento").asText();
        cambio.firmaAnterior=firmar(cambio.documento,clave);
        cambio.firmaNueva="falsa";
        assertThrows(SecurityException.class,()->clavesFirma.gestionar(75,"prueba",cambio,true,true));
        cambio.firmaNueva=firmar(cambio.documento,renovada);
        clavesFirma.gestionar(75,"prueba",cambio,true,true);
        assertEquals("CLAVE_RETIRADA",politicas.consultar(proyecto,true).path("estado").asText());
        assertTrue(politicas.comprobarHistorica(evidencia,declaracion,claveConstructor,false));
        assertNull(politicas.aplicar(cola.buscar(proyecto.id,id).get(),false));
        s.publica=cambio.publicaNueva;
        s.version=1;
        s.documento=politicas.gestionar(proyecto,"prueba",s,false).path("documento").asText();
        s.firma=firmar(s.documento,renovada);
        politicas.gestionar(proyecto,"prueba",s,true);
        assertEquals("VIGENTE",politicas.consultar(proyecto,true).path("estado").asText());
        jdbc.update("UPDATE github_proyecto SET comando='node otra.js' WHERE id=?", proyecto.id);
        jdbc.update("UPDATE github_proyecto SET comando=? WHERE id=?", proyecto.comando, proyecto.id);
        assertEquals("CAMBIOS", politicas.consultar(proyecto,true).path("estado").asText());
        assertThrows(org.springframework.dao.DataAccessException.class,
            () -> jdbc.update("DELETE FROM autorizacion_firma WHERE proyecto=?",proyecto.id));
        s.version = 2;
        s.accion = "REVOCAR";
        s.documento = politicas.gestionar(proyecto,"prueba",s,false).path("documento").asText();
        s.firma = firmar(s.documento, renovada);
        politicas.gestionar(proyecto,"prueba",s,true);
        assertEquals("REVOCADA", politicas.consultar(proyecto,true).path("estado").asText());
        assertTrue(politicas.comprobarHistorica(evidencia,declaracion,claveConstructor,false));
        assertNull(politicas.aplicar(cola.buscar(proyecto.id,id).get(),false));
        s.version = 3;
        s.publica = Base64.getEncoder().encodeToString(generador.generateKeyPair().getPublic().getEncoded());
        s.accion = "APROBAR";
        assertThrows(SecurityException.class, () -> politicas.gestionar(proyecto,"prueba",s,false));
        ClavesFirma.Solicitud retirar=new ClavesFirma.Solicitud();
        retirar.accion="REVOCAR";
        retirar.version=2;
        retirar.motivo="Revocación de clave de prueba";
        retirar.publicaAnterior=cambio.publicaNueva;
        retirar.documento=clavesFirma.gestionar(75,"prueba",retirar,false,true).path("documento").asText();
        retirar.firmaAnterior=firmar(retirar.documento,renovada);
        clavesFirma.gestionar(75,"prueba",retirar,true,true);
        assertEquals("",clavesFirma.consultar(75,true,true).path("pin").asText());
        assertTrue(politicas.comprobarHistorica(evidencia,declaracion,claveConstructor,false));
        Path caso = disco.carpeta(id).resolve("caso-sintetico.json");
        ObjectNode resultado = json.createObjectNode().put("id", id.toString())
            .put("inicio", vista.creadaEn.toString()).put("fin", vista.actualizadaEn.toString())
            .put("esperado", "SATISFACE_PERFIL");
        resultado.set("informe", informe);
        ArrayNode evaluaciones = resultado.putArray("evaluaciones");
        for (String control : vista.controlesDetallados) evaluaciones.add(vista.evaluacion(control));
        json.writerWithDefaultPrettyPrinter().writeValue(caso.toFile(), resultado);
        Path original = disco.evidencia(id, "procedencia.json");
        byte[] bytes = Files.readAllBytes(original);
        try {
            Files.write(original, new byte[]{0});
            mvc.perform(get(ruta + "/evidencias/procedencia.json").session(titular)).andExpect(status().isConflict());
        } finally {
            Files.write(original, bytes);
        }
    }

    private void ejecutarWorker() throws Exception {
        ProcessBuilder proceso = new ProcessBuilder("python", "src/test/python/integracion_constructor.py",
            "http://127.0.0.1:" + puerto + "/verificador-artefactos/api/constructor");
        proceso.environment().keySet().removeIf(k -> k.startsWith("VERIFICADOR_CONSTRUCTOR_FIRMA_")
            || k.startsWith("SPRING_DATASOURCE_") || k.startsWith("POSTGRES_"));
        Process worker = proceso.inheritIO().start();
        try {
            assertTrue(worker.waitFor(180, TimeUnit.SECONDS));
            assertEquals(0, worker.exitValue());
        } finally {
            if (worker.isAlive()) worker.destroyForcibly();
        }
    }

    private static void fuente(Path destino) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(destino))) {
            zip.setComment(SHA);
            agregar(zip, "package.json", "{\"name\":\"sintetico\",\"version\":\"1.0.0\",\"dependencies\":{\"demo\":\"1.0.0\"}}");
            agregar(zip, "package-lock.json", "{\"name\":\"sintetico\",\"lockfileVersion\":3,\"packages\":{" +
                "\"\":{\"name\":\"sintetico\",\"version\":\"1.0.0\",\"dependencies\":{\"demo\":\"1.0.0\"}},\"node_modules/demo\":{\"version\":\"1.0.0\"," +
                "\"resolved\":\"https://registry.npmjs.org/demo/-/demo-1.0.0.tgz\",\"integrity\":\"sha512-UUBW5l0+nSxWWHE/Lv9TmREPcDPvwZIrs9ksXhc1pOPSO7GiDGFkfGRshX1T1X6X5kaasA8/oLcqtEDw3T46Pw==\"}}}");
            agregar(zip, "construir.js", "const fs=require('fs'); if(require('demo')!==42 || fs.existsSync('dist'))process.exit(1); for(const dir of ['dist/'+process.argv[2]]){" +
                "fs.mkdirSync(dir,{recursive:true}); fs.writeFileSync(dir+'/index.js','console.log(42)');}");
        }
    }

    private static void agregar(ZipOutputStream zip, String ruta, String contenido) throws IOException {
        zip.putNextEntry(new ZipEntry("sintetico/" + ruta));
        zip.write(contenido.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static MockHttpSession sesion(long github) {
        return (MockHttpSession) SesionCuenta.iniciar(new MockHttpServletRequest(), new Cuenta(1L, "prueba", github));
    }
}

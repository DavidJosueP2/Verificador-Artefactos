package ec.edu.uta.verificador.verificacion.infraestructura;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import ec.edu.uta.verificador.github.aplicacion.ConstruirEnServidor;
import ec.edu.uta.verificador.github.aplicacion.RepositorioConstrucciones;
import ec.edu.uta.verificador.verificacion.aplicacion.ContratoConstruccion;
import ec.edu.uta.verificador.verificacion.aplicacion.RepositorioRevisiones;
import ec.edu.uta.verificador.verificacion.dominio.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static ec.edu.uta.verificador.github.aplicacion.FirmaDeConstruccion.SBOM_WORKSPACE;
import static ec.edu.uta.verificador.verificacion.dominio.Resultado.Control.*;
import static ec.edu.uta.verificador.verificacion.dominio.Resultado.Estado.*;
import static ec.edu.uta.verificador.verificacion.infraestructura.DiscoEvidencias.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Casos de referencia sintéticos. La integración del constructor verifica la firma y la captura reales. */
class EvaluarContratoConstruccionTest {
    @TempDir Path temporal;
    private final ObjectMapper json = new ObjectMapper();
    private final Entrega entrega = new Entrega(UUID.randomUUID(), "entrega.zip");
    private final String producto = sha("producto");
    private final String imagen = "sha256:" + sha("imagen");
    private final String commit = "1234567890abcdef1234567890abcdef12345678";
    private final String comando = "npm ci --offline";
    private final String salidas = "dist";
    private final String proyecto = "sintetico/contrato";
    private final String uri = "https://registry.npmjs.org/demo/-/demo-1.0.0.tgz";
    private final String inicio = "2026-01-01T00:00:01Z";
    private final String recepcion = "2026-01-01T00:00:02Z";
    private final RegistroConstruccion trabajo = new RegistroConstruccion();
    private final Map<String,String> parametros = new LinkedHashMap<>();
    private final RepositorioConstrucciones cola = mock(RepositorioConstrucciones.class);
    private final RepositorioRevisiones repositorio = mock(RepositorioRevisiones.class);
    private final ObjectNode declaracion = json.createObjectNode();
    private final ObjectNode predicado = declaracion.putObject("predicate");
    private final ObjectNode definicion = predicado.putObject("buildDefinition");
    private final ObjectNode detalles = predicado.putObject("runDetails");
    private final ObjectNode metadata = detalles.putObject("metadata");
    private final Map<String,String> referencias = new HashMap<>();
    private DiscoEvidencias disco;
    private RegistroConstruccion.Modulo modulo;
    private Path archivoContrato;
    private boolean firmaValida = true;
    private boolean springAngular;
    private final Set<Resultado.Control> nuevos = EnumSet.of(CONTRATO_INICIO, VALORES_INTERNOS, AUTORIDAD_EMISION,
        TRANSPARENCIA_CAMPOS, PRODUCTOS_SECUNDARIOS, AUTORIA_CAMPOS, COMPLETITUD);

    @BeforeEach void prepararCaso() throws Exception {
        disco = spy(new DiscoEvidencias(temporal.toString(),json));
        Files.createDirectory(disco.carpeta(entrega.id));
        archivoContrato = disco.evidencia(entrega.id,ContratoConstruccion.ARCHIVO);
        Files.write(archivoContrato,ContratoConstruccion.documento());
        trabajo.sha256Contrato = sha256(archivoContrato);
        trabajo.versionContrato = ContratoConstruccion.VERSION;
        trabajo.trabajo = entrega.id;
        trabajo.entrega = entrega.id;
        trabajo.proyecto = UUID.randomUUID();
        trabajo.repositorio = 15;
        trabajo.idFuente = 15L;
        trabajo.nombreFuente = proyecto;
        trabajo.revision = commit;
        trabajo.commitFuente = commit;
        trabajo.creadaEn = "2026-01-01T00:00:00Z";
        trabajo.iniciadaEn = inicio;
        trabajo.recibidaEn = recepcion;
        trabajo.sha256Fuente = sha("fuente");
        trabajo.producto = entrega.nombre;
        trabajo.sha256Producto = producto;
        trabajo.emision = new RegistroConstruccion.Emision();
        trabajo.emision.trabajo = entrega.id;
        trabajo.emision.instante = "2026-01-01T00:00:03Z";
        trabajo.emision.mecanismo = "automatico/statement-v1";
        trabajo.emision.autoridad = "servicio-constructor";
        trabajo.emision.canal = "resultado-worker-autenticado";
        trabajo.emision.emisor = ConstruirEnServidor.BUILDER_ID;
        trabajo.emision.producto = entrega.nombre;
        trabajo.emision.sha256Producto = producto;

        Path sbom = disco.evidencia(entrega.id,SBOM_WORKSPACE);
        Files.write(sbom,"{\"bomFormat\":\"CycloneDX\",\"components\":[]}".getBytes(StandardCharsets.UTF_8));
        trabajo.sha256SbomWorkspace = sha256(sbom);
        referencias.put(SBOM_WORKSPACE,trabajo.sha256SbomWorkspace);

        trabajo.recibo = new RegistroConstruccion.Recibo();
        trabajo.recibo.trabajo = entrega.id;
        trabajo.recibo.sha256Fuente = trabajo.sha256Fuente;
        trabajo.recibo.sha256Producto = producto;
        trabajo.recibo.sha256Salidas = sha(salidas);
        trabajo.recibo.sha256SbomWorkspace = trabajo.sha256SbomWorkspace;
        trabajo.recibo.momentoSbom = "antes-del-comando";
        modulo = new RegistroConstruccion.Modulo();
        modulo.directorio = "";
        modulo.imagen = imagen;
        modulo.red = "none";
        modulo.sha256Comando = sha(comando);
        modulo.sha256Salidas = sha(salidas);
        modulo.plan = sha("plan");
        modulo.gestores = new String[]{"npm"};
        modulo.parcial = false;
        RegistroConstruccion.Recurso recurso = new RegistroConstruccion.Recurso();
        recurso.uri = uri;
        recurso.algoritmo = "sha256";
        recurso.huella = sha("paquete");
        recurso.reutilizado = false;
        modulo.recursos = new RegistroConstruccion.Recurso[]{recurso};
        trabajo.recibo.ejecucion = new RegistroConstruccion.Modulo[]{modulo};

        String documento = json.createObjectNode().put("imagen",imagen).put("comando",comando).toString();
        Path autorizacion = disco.evidencia(entrega.id,"autorizacion.json");
        json.writeValue(autorizacion.toFile(),json.createObjectNode().put("documento",documento));
        referencias.put("autorizacion.json",sha256(autorizacion));
        parametros.put("repository",proyecto);
        parametros.put("revision",commit);
        parametros.put("ref","refs/heads/main");
        parametros.put("command",comando);
        parametros.put("outputs",salidas);
        parametros.put("authorizationSha256",sha(documento));
        parametros.put("image",imagen);

        declaracion.put("_type","https://in-toto.io/Statement/v1").put("predicateType","https://slsa.dev/provenance/v1");
        declaracion.putArray("subject").addObject().put("name",entrega.nombre).putObject("digest").put("sha256",producto);
        definicion.put("buildType",ConstruirEnServidor.BUILD_TYPE);
        definicion.set("externalParameters",json.valueToTree(parametros));
        definicion.putObject("internalParameters").put("ejecutor","docker/offline-v1")
            .putArray("modulos").addObject().put("directorio","").put("imagen",imagen).put("red","none")
            .put("sha256Comando",sha(comando)).put("sha256Salidas",sha(salidas)).put("plan",sha("plan"));
        ArrayNode recursos = definicion.putArray("resolvedDependencies");
        recursos.addObject().put("uri","git+https://github.com/" + proyecto).putObject("digest").put("gitCommit",commit);
        recursos.addObject().put("uri","urn:docker:"+imagen).put("name","modulo-1").putObject("digest").put("sha256",imagen.substring(7));
        recursos.addObject().put("uri",uri).put("name","modulo-1").putObject("digest").put("sha256",sha("paquete"));
        detalles.putObject("builder").put("id",ConstruirEnServidor.BUILDER_ID);
        metadata.put("invocationId","urn:uuid:"+entrega.id).put("startedOn",inicio).put("finishedOn",recepcion);
        detalles.putArray("byproducts").addObject().put("name",SBOM_WORKSPACE)
            .putObject("digest").put("sha256",trabajo.sha256SbomWorkspace);
        origenes();
        json.writeValue(disco.evidencia(entrega.id,ARCHIVO_INVENTARIO).toFile(),
            Collections.singletonList(Collections.singletonMap("ruta","dist/salida.js")));
        when(cola.propietario(entrega.id)).thenReturn(Optional.of(75L));
    }

    private void origenes() {
        Map<String,String> origen = trabajo.origenCampos = new HashMap<>();
        origen.put("/_type","contrato-servidor");
        origen.put("/predicateType","contrato-servidor");
        origen.put("/subject/0/name","contrato-servidor");
        origen.put("/subject/0/digest/sha256","recepcion-producto");
        String base = "/predicate/buildDefinition/";
        origen.put(base+"buildType","contrato-servidor");
        origen.put(base+"externalParameters/repository","proyecto-autorizado");
        for (String nombre : new String[]{"revision","ref","command","outputs"}) {
            origen.put(base+"externalParameters/"+nombre,"cola-autorizada");
        }
        origen.put(base+"externalParameters/authorizationSha256","politica-operador");
        origen.put(base+"externalParameters/image","politica-operador");
        origen.put(base+"internalParameters/ejecutor","contrato-servidor");
        origen.put(base+"internalParameters/modulos","recibo-worker");
        origen.put(base+"resolvedDependencies","fuente-y-recibo-worker");
        origen.put("/predicate/runDetails/builder/id","contrato-servidor");
        for (String nombre : new String[]{"invocationId","startedOn","finishedOn"}) {
            origen.put("/predicate/runDetails/metadata/"+nombre,"cola-autorizada");
        }
        origen.put("/predicate/runDetails/byproducts","sbom-worker");
    }

    private static String sha(String valor) {
        return hex(digest().digest(valor.getBytes(StandardCharsets.UTF_8)));
    }

    private Informe evaluar() throws Exception {
        Files.deleteIfExists(disco.evidencia(entrega.id,"publicacion.json"));
        Path ruta = disco.evidencia(entrega.id,PROCEDENCIA);
        json.writeValue(ruta.toFile(),declaracion);
        trabajo.sha256Procedencia = sha256(ruta);
        trabajo.emision.sha256Mensaje = trabajo.sha256Procedencia;
        Path registroTrabajo = disco.evidencia(entrega.id,RegistroConstruccion.ARCHIVO);
        json.writeValue(registroTrabajo.toFile(),trabajo);
        ObjectNode indice = json.createObjectNode().put("revision",entrega.id.toString()).put("producto",entrega.nombre)
            .put("sha256Producto",producto).put("publicadaEn","2026-01-01T00:00:04Z").put("modalidad","individual");
        indice.putArray("archivos").addObject().put("nombre",PROCEDENCIA).put("sha256",trabajo.sha256Procedencia)
            .put("ruta","/verificaciones/"+entrega.id+"/evidencias/"+PROCEDENCIA);
        when(repositorio.publicacion(entrega.id)).thenReturn(Optional.of(indice));
        ContextoConfianza confianza = new ContextoConfianza("","",ConstruirEnServidor.BUILDER_ID,
            ConstruirEnServidor.BUILD_TYPE,parametros,producto,springAngular).conPublicacion(trabajo,sha256(registroTrabajo));
        PerfilVerificacion perfil = new PerfilVerificacion(json,"","","","","").para(confianza,json);
        RegistroEvaluaciones registro = new RegistroEvaluaciones(entrega,producto);
        List<Resultado> resultados = new ArrayList<>();
        for (Resultado.Control control : Informe.obligatorios(PerfilVerificacion.VERSION_INTERNA)) {
            resultados.add(new Resultado(control,control == FIRMA && !firmaValida ? INDETERMINADO : ACREDITADO,"Referencia sintética"));
        }
        Map<String,String> evidencias = new HashMap<>(referencias);
        evidencias.put(PROCEDENCIA,trabajo.sha256Procedencia);
        EvaluarConstruccion base = new EvaluarConstruccion(disco,cola,json,registro,entrega,perfil);
        base.evaluar(declaracion,producto,resultados,evidencias);
        new EvaluarProcedencia(disco, repositorio, json, registro, entrega, perfil)
            .evaluar(base,declaracion,producto,resultados,evidencias);
        new EvaluarContratoConstruccion(disco,json,registro,entrega,perfil).evaluar(base,declaracion,resultados,evidencias);
        return new Informe(perfil.version(),producto,resultados,evidencias,registro.evaluaciones);
    }

    private EvaluacionControl evaluacion(Informe informe, Resultado.Control control) {
        return informe.evaluaciones().stream().filter(e -> control.id.equals(e.id)).findFirst().get();
    }

    private void comprobar(Resultado.Control control, Resultado.Estado esperado) throws Exception {
        EvaluacionControl e = evaluacion(evaluar(),control);
        assertEquals(esperado,e.estado,e.detalle);
        assertEquals(4,e.verificaciones.size());
    }

    @Test void perfilVigenteCompletoYReferenciasHistoricas() throws Exception {
        Informe informe = evaluar();
        assertEquals(Informe.INTERNO_V4,informe.perfil);
        assertEquals(27,informe.controles.size());
        assertEquals(Informe.Decision.SATISFACE_PERFIL,informe.decision,
            informe.controles.stream().filter(r -> r.estado != ACREDITADO).map(r -> r.id+" "+r.detalle).reduce("",(a,b)->a+b+"\n"));
        assertEquals(27,Informe.obligatorios(Informe.SPRING_V4).size());
        assertEquals(20,Informe.obligatorios(Informe.INTERNO_V3).size());
        assertEquals(15,Informe.obligatorios(Informe.INTERNO_V2).size());
        assertEquals(10,Informe.obligatorios(PerfilVerificacion.VERSION_INTERNA).size());
        for (Resultado.Control control : nuevos) {
            EvaluacionControl e = evaluacion(informe,control);
            assertEquals(ACREDITADO,e.estado);
            assertEquals(4,e.verificaciones.size());
            assertEquals("1.0.0",e.version);
            assertEquals(producto,e.sha256Artefacto);
        }
        assertEquals(trabajo.sha256Contrato,informe.evidencias.get(ContratoConstruccion.ARCHIVO));
        List<Resultado> faltantes = new ArrayList<>(informe.controles);
        faltantes.remove(26);
        assertEquals(Informe.Decision.NO_DETERMINADA,new Informe(informe.perfil,producto,faltantes,Collections.emptyMap()).decision);
        faltantes.add(faltantes.get(0));
        assertEquals(Informe.Decision.NO_DETERMINADA,new Informe(informe.perfil,producto,faltantes,Collections.emptyMap()).decision);
    }

    @Test void mismoContratoSeEvaluaEnElPerfilSpringAngular() throws Exception {
        springAngular = true;
        Informe informe = evaluar();
        assertEquals(Informe.SPRING_V4,informe.perfil);
        assertEquals(27,informe.controles.size());
        assertEquals(Informe.Decision.SATISFACE_PERFIL,informe.decision);
        for (Resultado.Control c : nuevos) assertEquals(ACREDITADO,evaluacion(informe,c).estado,c.id);
    }

    @Test void contratoDeInicioDetectaEntradasFueraDelEsquema() throws Exception {
        ((ObjectNode)definicion.path("internalParameters")).put("image",imagen);
        comprobar(CONTRATO_INICIO,REFUTADO);
    }

    @Test void valoresInternosDetectanRedOPlanContradictorios() throws Exception {
        modulo.red = "bridge";
        comprobar(VALORES_INTERNOS,REFUTADO);
        modulo.red = "none";
        modulo.plan = null;
        comprobar(VALORES_INTERNOS,REFUTADO);
        modulo.gestores = null;
        comprobar(VALORES_INTERNOS,INDETERMINADO);
    }

    @Test void autoridadDistingueCanalAjenoYRegistroAusente() throws Exception {
        trabajo.emision.autoridad = "proyecto";
        comprobar(AUTORIDAD_EMISION,REFUTADO);
        trabajo.emision.autoridad = "servicio-constructor";
        trabajo.emision.canal = null;
        comprobar(AUTORIDAD_EMISION,INDETERMINADO);
    }

    @Test void transparenciaDistingueOrigenAlteradoYOmitido() throws Exception {
        String campo = "/predicate/buildDefinition/externalParameters/command";
        trabajo.origenCampos.put(campo,"contrato-servidor");
        comprobar(TRANSPARENCIA_CAMPOS,REFUTADO);
        trabajo.origenCampos.remove(campo);
        comprobar(TRANSPARENCIA_CAMPOS,INDETERMINADO);
    }

    @Test void productoSecundarioRequiereHuellaYMomentoDePreparacion() throws Exception {
        trabajo.recibo.sha256SbomWorkspace = sha("otro SBOM");
        comprobar(PRODUCTOS_SECUNDARIOS,REFUTADO);
        trabajo.recibo.sha256SbomWorkspace = trabajo.sha256SbomWorkspace;
        trabajo.recibo.momentoSbom = "despues-del-comando";
        comprobar(PRODUCTOS_SECUNDARIOS,REFUTADO);
        trabajo.recibo.momentoSbom = null;
        comprobar(PRODUCTOS_SECUNDARIOS,INDETERMINADO);
    }

    @Test void autoriaDetectaCamposNoAdmitidosYContrasteAusente() throws Exception {
        ((ObjectNode)detalles.path("builder")).put("origenAdicional","proyecto");
        comprobar(AUTORIA_CAMPOS,REFUTADO);
        ((ObjectNode)detalles.path("builder")).remove("origenAdicional");
        trabajo.origenCampos = null;
        comprobar(AUTORIA_CAMPOS,INDETERMINADO);
    }

    @Test void coberturaDistingueOmisionesYCapturaParcial() throws Exception {
        metadata.remove("finishedOn");
        comprobar(COMPLETITUD,REFUTADO);
        metadata.put("finishedOn",recepcion);
        modulo.parcial = true;
        comprobar(COMPLETITUD,INDETERMINADO);
    }

    @Test void todosLosControlesDistinguenReferenciaAusenteContradictoriaYError() throws Exception {
        String huella = trabajo.sha256Contrato;
        trabajo.sha256Contrato = null;
        Informe sinContrato = evaluar();
        for (Resultado.Control c : nuevos) assertEquals(INDETERMINADO,evaluacion(sinContrato,c).estado,c.id);
        trabajo.sha256Contrato = huella;
        Files.write(archivoContrato,new byte[]{1});
        Informe alterado = evaluar();
        for (Resultado.Control c : nuevos) assertEquals(REFUTADO,evaluacion(alterado,c).estado,c.id);
        doThrow(new IOException("fallo técnico")).when(disco)
            .leerConstancia(eq(entrega.id),eq(ContratoConstruccion.ARCHIVO),anyString());
        Informe error = evaluar();
        for (Resultado.Control c : nuevos) assertEquals(ERROR,evaluacion(error,c).estado,c.id);
    }

    @Test void precondicionDeFirmaImpideAcreditar() throws Exception {
        firmaValida = false;
        Informe informe = evaluar();
        for (Resultado.Control c : nuevos) {
            EvaluacionControl e = evaluacion(informe,c);
            assertEquals(INDETERMINADO,e.estado,c.id);
            assertEquals(VerificacionControl.Estado.NO_EJECUTADA,e.verificaciones.get(2).estado);
        }
    }
}

package ec.edu.uta.verificador.verificacion.infraestructura;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import ec.edu.uta.verificador.github.aplicacion.ConstruirEnServidor;
import ec.edu.uta.verificador.github.aplicacion.RepositorioConstrucciones;
import ec.edu.uta.verificador.verificacion.aplicacion.RepositorioRevisiones;
import ec.edu.uta.verificador.verificacion.dominio.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.dao.DataRetrievalFailureException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static ec.edu.uta.verificador.verificacion.dominio.Resultado.Control.*;
import static ec.edu.uta.verificador.verificacion.dominio.Resultado.Estado.*;
import static ec.edu.uta.verificador.verificacion.infraestructura.DiscoEvidencias.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Referencias sintéticas independientes de los predicados. CanalConstructorTest verifica la ruta real y Cosign. */
class EvaluarProcedenciaTest {
    @TempDir Path temporal;
    private final ObjectMapper json = new ObjectMapper();
    private final Entrega entrega = new Entrega(UUID.randomUUID(), "entrega.zip");
    private final String producto = String.join("", Collections.nCopies(64, "a"));
    private final String mensaje = String.join("", Collections.nCopies(64, "b"));
    private final String imagen = "sha256:" + producto;
    private final String uri = "https://registry.npmjs.org/demo/-/demo-1.0.0.tgz";
    private final String comando = "npm ci --offline";
    private final String salidas = "dist";
    private final RegistroConstruccion trabajo = new RegistroConstruccion();
    private final RepositorioRevisiones repositorio = mock(RepositorioRevisiones.class);
    private final RepositorioConstrucciones cola = mock(RepositorioConstrucciones.class);
    private final Map<String,String> evidencias = new HashMap<>();
    private final Map<String,String> parametros = new HashMap<>();
    private final ObjectNode declaracion = json.createObjectNode();
    private final ObjectNode definicion = declaracion.putObject("predicate").putObject("buildDefinition");
    private final ArrayNode recursos = definicion.putArray("resolvedDependencies");
    private final ObjectNode indice = json.createObjectNode();
    private DiscoEvidencias archivos;
    private PerfilVerificacion perfil;
    private ObjectNode moduloDeclarado;
    private RegistroConstruccion.Modulo modulo;

    @BeforeEach void preparar() throws Exception {
        archivos = spy(new DiscoEvidencias(temporal.toString(),json));
        Files.createDirectory(archivos.carpeta(entrega.id));
        trabajo.trabajo = entrega.id;
        trabajo.entrega = entrega.id;
        trabajo.proyecto = UUID.randomUUID();
        trabajo.producto = entrega.nombre;
        trabajo.sha256Producto = producto;
        trabajo.sha256Procedencia = mensaje;
        trabajo.recibidaEn = "2026-01-01T00:00:01Z";
        trabajo.commitFuente = "1234567890abcdef1234567890abcdef12345678";
        trabajo.revision = trabajo.commitFuente;
        trabajo.nombreFuente = "prueba/ejemplo";
        trabajo.repositorio = 12;
        trabajo.idFuente = 12L;
        trabajo.sha256Fuente = producto;
        RegistroConstruccion.Emision emision = trabajo.emision = new RegistroConstruccion.Emision();
        emision.trabajo = entrega.id;
        emision.emisor = ConstruirEnServidor.BUILDER_ID;
        emision.mecanismo = "automatico/statement-v1";
        emision.instante = "2026-01-01T00:00:02Z";
        emision.producto = entrega.nombre;
        emision.sha256Producto = producto;
        emision.sha256Mensaje = mensaje;
        trabajo.recibo = new RegistroConstruccion.Recibo();
        trabajo.recibo.trabajo = entrega.id;
        trabajo.recibo.sha256Fuente = producto;
        trabajo.recibo.sha256Producto = producto;
        trabajo.recibo.sha256Salidas = sha(salidas);
        modulo = new RegistroConstruccion.Modulo();
        modulo.directorio = "";
        modulo.imagen = imagen;
        modulo.red = "none";
        modulo.sha256Comando = sha(comando);
        modulo.sha256Salidas = sha(salidas);
        modulo.plan = sha("plan independiente");
        modulo.gestores = new String[]{"npm"};
        modulo.parcial = false;
        RegistroConstruccion.Recurso recurso = new RegistroConstruccion.Recurso();
        recurso.uri = uri;
        recurso.algoritmo = "sha256";
        recurso.huella = sha("bytes conocidos");
        recurso.reutilizado = true;
        modulo.recursos = new RegistroConstruccion.Recurso[]{recurso};
        trabajo.recibo.ejecucion = new RegistroConstruccion.Modulo[]{modulo};

        String texto = json.createObjectNode().put("imagen",imagen).put("comando",comando).toString();
        byte[] aprobacion = json.writeValueAsBytes(json.createObjectNode().put("documento",texto));
        Path autorizacion = archivos.evidencia(entrega.id,"autorizacion.json");
        Files.write(autorizacion,aprobacion);
        evidencias.put("autorizacion.json",sha256(autorizacion));
        evidencias.put(PROCEDENCIA,mensaje);
        parametros.put("authorizationSha256",sha(texto));
        parametros.put("outputs",salidas);
        parametros.put("command",comando);
        parametros.put("repository",trabajo.nombreFuente);
        parametros.put("revision",trabajo.revision);
        definicion.put("buildType",ConstruirEnServidor.BUILD_TYPE);
        definicion.set("externalParameters",json.valueToTree(parametros));
        moduloDeclarado = definicion.putObject("internalParameters").put("ejecutor","docker/offline-v1")
            .putArray("modulos").addObject().put("directorio","").put("imagen",imagen).put("red","none")
            .put("sha256Comando",sha(comando)).put("sha256Salidas",sha(salidas)).put("plan",sha("plan independiente"));
        recursos.addObject().put("uri","git+https://github.com/prueba/ejemplo").putObject("digest").put("gitCommit",trabajo.commitFuente);
        recursos.addObject().put("name","modulo-1").put("uri","urn:docker:"+imagen).putObject("digest").put("sha256",producto);
        recursos.addObject().put("name","modulo-1").put("uri",uri).putObject("digest").put("sha256",sha("bytes conocidos"));
        ObjectNode detalles = ((ObjectNode)declaracion.path("predicate")).putObject("runDetails");
        detalles.putObject("metadata").put("invocationId","urn:uuid:"+entrega.id);
        detalles.putObject("builder").put("id",ConstruirEnServidor.BUILDER_ID);
        declaracion.putArray("subject").addObject().put("name",entrega.nombre).putObject("digest").put("sha256",producto);
        json.writeValue(archivos.evidencia(entrega.id,ARCHIVO_INVENTARIO).toFile(),
            Collections.singletonList(Collections.singletonMap("ruta","dist/salida.js")));

        indice.put("revision",entrega.id.toString()).put("producto",entrega.nombre).put("sha256Producto",producto)
            .put("publicadaEn","2026-01-01T00:00:03Z").put("modalidad","individual")
            .putArray("archivos").addObject().put("nombre",PROCEDENCIA).put("sha256",mensaje)
            .put("ruta","/verificaciones/"+entrega.id+"/evidencias/"+PROCEDENCIA);
        when(repositorio.publicacion(entrega.id)).thenReturn(Optional.of(indice));
        when(cola.propietario(entrega.id)).thenReturn(Optional.of(75L));
        doReturn(new byte[]{1}).when(archivos).leerConstancia(entrega.id,PROCEDENCIA,mensaje);
        doAnswer(c -> json.writeValueAsBytes(trabajo)).when(archivos)
            .leerConstancia(entrega.id,RegistroConstruccion.ARCHIVO,producto);
        ContextoConfianza confianza = new ContextoConfianza("","",ConstruirEnServidor.BUILDER_ID,
            ConstruirEnServidor.BUILD_TYPE,parametros,producto).conPublicacion(trabajo,producto,Informe.INTERNO_V3);
        perfil = new PerfilVerificacion(json,"","","","","").para(confianza,json);
    }

    private static String sha(String valor) {
        return hex(digest().digest(valor.getBytes(StandardCharsets.UTF_8)));
    }

    private Informe evaluar() throws Exception {
        return evaluar(FIRMA, ACREDITADO);
    }

    private Informe evaluar(Resultado.Control previo, Resultado.Estado estado) throws Exception {
        Files.deleteIfExists(archivos.evidencia(entrega.id,"publicacion.json"));
        Map<String,String> datos = new HashMap<>(evidencias);
        RegistroEvaluaciones registro = new RegistroEvaluaciones(entrega,producto);
        List<Resultado> resultados = new ArrayList<>();
        for (Resultado.Control control : Informe.obligatorios(PerfilVerificacion.VERSION_INTERNA)) {
            resultados.add(new Resultado(control,control == previo ? estado : ACREDITADO,"Referencia sintética"));
        }
        EvaluarConstruccion construccion = new EvaluarConstruccion(archivos,cola,json,registro,entrega,perfil);
        construccion.evaluar(declaracion,producto,resultados,datos);
        if (previo == RESOLUCION) {
            resultados.removeIf(r -> previo.id.equals(r.id));
            resultados.add(new Resultado(previo,estado,"Referencia sintética"));
        }
        new EvaluarProcedencia(archivos,repositorio,json,registro,entrega,perfil).evaluar(construccion,declaracion,producto,resultados,datos);
        return new Informe(perfil.version(),producto,resultados,datos,registro.evaluaciones);
    }

    private EvaluacionControl evaluacion(Informe informe, Resultado.Control control) {
        return informe.evaluaciones().stream().filter(r -> control.id.equals(r.id)).findFirst().get();
    }

    private void comprobar(Resultado.Control control, Resultado.Estado estado) throws Exception {
        EvaluacionControl e = evaluacion(evaluar(),control);
        assertEquals(estado,e.estado,e.detalle);
    }

    @Test void acreditaElPerfilConLasReferenciasCompletas() throws Exception {
        Informe informe = evaluar();
        assertEquals(Informe.Decision.SATISFACE_PERFIL,informe.decision);
        assertEquals(20,informe.controles.size());
        assertEquals(10,informe.evaluaciones().size());
        assertEquals(VerificacionControl.Estado.NO_APLICA,evaluacion(informe,ACOMPANANTES).verificaciones.get(3).estado);
        assertEquals(VerificacionControl.Estado.NO_APLICA,evaluacion(informe,PERMANENCIA).verificaciones.get(3).estado);
        assertEquals(sha256(archivos.evidencia(entrega.id,"publicacion.json")),informe.evidencias.get("publicacion.json"));
    }

    @Test void emisionDistingueTrabajoMensajeAusenciaYError() throws Exception {
        trabajo.emision.trabajo = UUID.randomUUID();
        comprobar(EMISION,REFUTADO);
        trabajo.emision.trabajo = entrega.id;
        trabajo.emision.sha256Mensaje = producto;
        comprobar(EMISION,REFUTADO);
        trabajo.emision.sha256Mensaje = mensaje;
        trabajo.emision.instante = "fecha inválida";
        comprobar(EMISION,ERROR);
        trabajo.emision = null;
        comprobar(EMISION,INDETERMINADO);
    }

    @Test void procesoContrastaAutorizacionYDescripcion() throws Exception {
        moduloDeclarado.put("imagen","otra");
        comprobar(PROCESO,REFUTADO);
        moduloDeclarado.put("imagen",imagen);
        modulo.sha256Comando = sha("otro");
        comprobar(PROCESO,REFUTADO);
        modulo.sha256Comando = sha(comando);
        moduloDeclarado.put("plan","otro");
        comprobar(PROCESO,REFUTADO);
        moduloDeclarado.put("plan",modulo.plan);
        doThrow(new IOException("lectura")).when(archivos).leerConstancia(eq(entrega.id),eq("autorizacion.json"),anyString());
        comprobar(PROCESO,ERROR);
        evidencias.remove("autorizacion.json");
        comprobar(PROCESO,INDETERMINADO);
    }

    @Test void dependenciasIdentificanOmisionesCambiosYCapturaParcial() throws Exception {
        JsonNode paquete = recursos.remove(2);
        comprobar(DEPENDENCIAS,REFUTADO);
        recursos.add(paquete);
        ((ObjectNode)recursos.at("/2/digest")).put("sha256",producto);
        comprobar(DEPENDENCIAS,REFUTADO);
        ((ObjectNode)recursos.at("/2/digest")).put("sha256",modulo.recursos[0].huella);
        modulo.parcial = true;
        comprobar(DEPENDENCIAS,INDETERMINADO);
        JsonNode observado = recursos.remove(2);
        comprobar(DEPENDENCIAS,REFUTADO);
        recursos.add(observado);
        modulo.parcial = false;
        modulo.recursos = null;
        comprobar(DEPENDENCIAS,INDETERMINADO);
        assertEquals(INDETERMINADO,evaluacion(evaluar(RESOLUCION,REFUTADO),DEPENDENCIAS).estado);
    }

    @Test void acompanantesDistinguenAmbiguedadYModalidad() throws Exception {
        ObjectNode acompanante = (ObjectNode)indice.at("/archivos/0");
        acompanante.put("ruta","/verificaciones/otra/evidencias/procedencia.json");
        comprobar(ACOMPANANTES,REFUTADO);
        acompanante.put("ruta","/verificaciones/"+entrega.id+"/evidencias/"+PROCEDENCIA);
        ((ArrayNode)indice.path("archivos")).add(acompanante.deepCopy());
        comprobar(ACOMPANANTES,REFUTADO);
        ((ArrayNode)indice.path("archivos")).remove(1);
        indice.put("modalidad","desconocida");
        comprobar(ACOMPANANTES,INDETERMINADO);
        when(repositorio.publicacion(entrega.id)).thenThrow(new DataRetrievalFailureException("lectura"));
        comprobar(ACOMPANANTES,ERROR);
    }

    @Test void permanenciaDistingueVersionHuellaYReferenciaHistorica() throws Exception {
        ((ObjectNode)indice.at("/archivos/0")).put("sha256",producto);
        comprobar(PERMANENCIA,REFUTADO);
        ((ObjectNode)indice.at("/archivos/0")).put("sha256",mensaje);
        indice.put("revision",UUID.randomUUID().toString());
        comprobar(PERMANENCIA,REFUTADO);
        indice.put("revision",entrega.id.toString());
        indice.put("publicadaEn","fecha");
        comprobar(PERMANENCIA,ERROR);
        indice.remove("publicadaEn");
        comprobar(PERMANENCIA,INDETERMINADO);
        when(repositorio.publicacion(entrega.id)).thenReturn(Optional.empty());
        comprobar(PERMANENCIA,INDETERMINADO);
    }

    @Test void precondicionDeConfianzaImpideTodosLosControles() throws Exception {
        Informe sinFirma = evaluar(FIRMA,INDETERMINADO);
        for (EvaluacionControl e : sinFirma.evaluaciones().subList(5,10)) {
            assertEquals(INDETERMINADO,e.estado,e.id);
            assertEquals(VerificacionControl.Estado.NO_EJECUTADA,e.verificaciones.get(1).estado,e.id);
        }
        doThrow(new IOException("registro ilegible")).when(archivos)
            .leerConstancia(entrega.id,RegistroConstruccion.ARCHIVO,producto);
        for (EvaluacionControl e : evaluar().evaluaciones().subList(5,10)) assertEquals(ERROR,e.estado,e.id);
    }

    @Test void contratoPersistidoNoDependeDeQueElIndiceEsteDisponible() throws Exception {
        when(repositorio.publicacion(entrega.id)).thenReturn(Optional.empty());
        Informe informe = evaluar();
        assertEquals(Informe.INTERNO_V3,informe.perfil);
        assertEquals(20,informe.controles.size());
        assertEquals(Informe.Decision.NO_DETERMINADA,informe.decision);
        List<Resultado> controles = new ArrayList<>(informe.controles);
        controles.remove(19);
        controles.add(controles.get(0));
        assertEquals(Informe.Decision.NO_DETERMINADA,new Informe(Informe.INTERNO_V3,producto,controles,Collections.emptyMap()).decision);
        ContextoConfianza spring = new ContextoConfianza("","",ConstruirEnServidor.BUILDER_ID,
            ConstruirEnServidor.BUILD_TYPE,parametros,producto,true).conPublicacion(trabajo,producto,Informe.SPRING_V3);
        PerfilVerificacion perfilSpring = new PerfilVerificacion(json,"","","","","").para(spring,json);
        assertEquals(Informe.SPRING_V3,perfilSpring.version());
        assertTrue(perfilSpring.exige(DEPENDENCIAS));
        assertEquals(20,Informe.obligatorios(Informe.SPRING_V3).size());
        assertEquals(PerfilVerificacion.VERSION,new PerfilVerificacion(json,"","","","","")
            .para(ContextoConfianza.preliminar(),json).version());
        assertEquals(15,Informe.obligatorios(Informe.SPRING_V2).size());
        assertEquals(10,Informe.obligatorios(PerfilVerificacion.VERSION_SPRING_ANGULAR).size());
    }
}

package ec.edu.uta.verificador.verificacion.aplicacion;

import ec.edu.uta.verificador.verificacion.dominio.Entrega;
import ec.edu.uta.verificador.verificacion.dominio.ContextoConfianza;
import ec.edu.uta.verificador.verificacion.dominio.Informe;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class RevisarEntrega {
    private static final Logger LOG = LoggerFactory.getLogger(RevisarEntrega.class);

    private final RepositorioRevisiones repositorio;
    private final ArchivosRevision archivos;
    private final EvaluadorEntrega evaluador;

    public RevisarEntrega(RepositorioRevisiones repositorio, ArchivosRevision archivos, EvaluadorEntrega evaluador) {
        this.repositorio = repositorio;
        this.archivos = archivos;
        this.evaluador = evaluador;
    }

    public Entrega recibir(String nombre, InputStream archivo, InputStream procedencia, InputStream firma) throws IOException {
        return recibir(nombre, archivo, procedencia, firma, null);
    }

    public Entrega recibir(String nombre, InputStream archivo, InputStream procedencia, InputStream firma, Long cuenta)
            throws IOException {
        return registrar(new Entrega(UUID.randomUUID(), nombre), archivo, procedencia, firma, null, cuenta, Collections.emptyMap());
    }

    public Entrega recibirGithub(UUID id, String nombre, InputStream archivo, InputStream procedencia, InputStream firma,
                                 ContextoConfianza confianza) throws IOException {
        return recibirGithub(id, nombre, archivo, procedencia, firma, confianza, Collections.emptyMap());
    }

    public Entrega recibirGithub(UUID id, String nombre, InputStream archivo, InputStream procedencia, InputStream firma,
                                 ContextoConfianza confianza, Map<String, InputStream> anexos) throws IOException {
        Entrega entrega = new Entrega(id, nombre);
        if (repositorio.consultar(id).isPresent()) return entrega;
        // Un reintento puede encontrar archivos de una recepción cuya fila no se llegó a insertar.
        archivos.descartar(entrega);
        return registrar(entrega, archivo, procedencia, firma, confianza, null, anexos);
    }

    private Entrega registrar(Entrega entrega, InputStream archivo, InputStream procedencia, InputStream firma,
                              ContextoConfianza confianza, Long cuenta, Map<String, InputStream> anexos) throws IOException {
        long bytes = anexos.isEmpty() ? archivos.recibir(entrega, archivo, procedencia, firma, confianza)
            : archivos.recibir(entrega, archivo, procedencia, firma, confianza, anexos);
        try {
            if (confianza != null && confianza.mensajePublicado != null) {
                repositorio.registrarPublicacion(entrega, bytes, confianza.productoPublicado, confianza.mensajePublicado);
            } else {
                repositorio.registrar(entrega, bytes, cuenta);
            }
        } catch (RuntimeException error) {
            // Al quedar incierto el resultado del INSERT, conservar el objeto para que una fila confirmada pueda procesarlo.
            LOG.error("No se confirmó el registro de {}", entrega.id, error);
            throw error;
        }
        return entrega;
    }

    public Optional<VistaRevision> consultar(UUID id) {
        return repositorio.consultar(id);
    }

    public Optional<String> huellaPublicada(UUID id) {
        return repositorio.publicacion(id).map(indice -> indice.at("/archivos/0/sha256").asText());
    }

    public Optional<Long> propietario(UUID id) {
        return repositorio.propietario(id);
    }

    public void procesarPendiente() {
        repositorio.recuperarInterrumpidas();
        Optional<Entrega> pendiente = repositorio.tomarPendiente();
        if (!pendiente.isPresent()) return;
        Entrega entrega = pendiente.get();
        try {
            Informe informe = evaluador.evaluar(entrega, (actual, evaluados, total) -> {
                try {
                    repositorio.informarProgreso(entrega.id, actual, evaluados, total);
                } catch (RuntimeException error) {
                    LOG.warn("No se pudo registrar el progreso de {}", entrega.id, error);
                }
            });
            repositorio.completar(entrega.id, informe);
        } catch (IOException | RuntimeException error) {
            LOG.warn("No se pudo procesar la entrega {}", entrega.id, error);
            repositorio.fallar(entrega.id, "La ejecución se interrumpió. Consulta el registro del servicio.",
                error instanceof EvaluacionInterrumpida ? ((EvaluacionInterrumpida) error).evaluaciones()
                    : Collections.emptyList());
        }
    }
}

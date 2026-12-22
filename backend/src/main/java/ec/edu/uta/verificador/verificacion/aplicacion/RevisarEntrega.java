package ec.edu.uta.verificador.verificacion.aplicacion;

import ec.edu.uta.verificador.verificacion.dominio.Entrega;
import ec.edu.uta.verificador.verificacion.dominio.Informe;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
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
        Entrega entrega = new Entrega(UUID.randomUUID(), nombre);
        long bytes = archivos.recibir(entrega, archivo, procedencia, firma);
        try {
            repositorio.registrar(entrega, bytes);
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

    public void procesarPendiente() {
        repositorio.recuperarInterrumpidas();
        Optional<Entrega> pendiente = repositorio.tomarPendiente();
        if (!pendiente.isPresent()) return;
        Entrega entrega = pendiente.get();
        try {
            Informe informe = evaluador.evaluar(entrega);
            repositorio.completar(entrega.id, informe);
        } catch (IOException | RuntimeException error) {
            LOG.warn("No se pudo procesar la entrega {}", entrega.id, error);
            repositorio.fallar(entrega.id, "La ejecución se interrumpió. Consulta el registro del servicio.");
        }
    }
}

package ec.edu.uta.verificador.github.aplicacion;

import ec.edu.uta.verificador.github.dominio.EjecucionGithub;
import ec.edu.uta.verificador.github.dominio.ProyectoGithub;
import ec.edu.uta.verificador.verificacion.aplicacion.NombreDescarga;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RepositorioGithub {
    Optional<ProyectoGithub> proyecto(UUID id);
    List<ResumenProyecto> proyectos(long usuario);
    ProyectoGithub guardar(ProyectoGithub proyecto);
    boolean pausar(UUID id, long usuario);
    void desactivarInstalacion(long instalacion);
    void desactivarRepositorio(long instalacion, long repositorio);
    void encolar(long instalacion, long repositorio, long workflow, long run, int intento);
    List<EjecucionGithub> ejecuciones(UUID proyecto);
    List<Integer> pullsRegistrados(UUID proyecto, List<Integer> numeros);
    PaginaHistorial historial(UUID proyecto, int pagina, int tamano, String commit, String rama,
                              Instant desde, Instant antesDe);
    Optional<EjecucionGithub> ejecucion(UUID proyecto, UUID revision);
    Optional<Long> usuarioDeEntrega(UUID entrega);
    Optional<NombreDescarga> nombreDeEntrega(UUID entrega);
    Optional<EjecucionGithub> reclamar();
    void registrarCheck(UUID id, String commit, long check);
    void registrarOrigen(UUID id, String rama, String revision, Integer pr, String ramaDestino);
    void esperarRevision(UUID id, UUID entrega);
    void esperar(UUID id);
    void prepararPublicacion(UUID id, String conclusion, String resumen);
    void terminar(UUID id);
    void reintentar(UUID id, int errores);
    void fallar(UUID id, String resumen);
}

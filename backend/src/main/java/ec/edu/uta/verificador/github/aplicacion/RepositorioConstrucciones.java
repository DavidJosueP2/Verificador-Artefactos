package ec.edu.uta.verificador.github.aplicacion;

import ec.edu.uta.verificador.github.dominio.Construccion;
import ec.edu.uta.verificador.verificacion.dominio.RegistroConstruccion;
import ec.edu.uta.verificador.github.dominio.ProyectoGithub;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RepositorioConstrucciones {
    List<Construccion> listar(UUID proyecto);
    Optional<Construccion> buscar(UUID proyecto, UUID revision);
    Optional<Long> propietario(UUID id);
    Optional<ProyectoGithub> proyectoServidor(long instalacion, long repositorio);
    void encolar(ProyectoGithub proyecto, String clave, String revision, String referencia, Integer pull, String ramaDestino);
    Optional<Construccion> reclamar();
    Optional<Construccion> autorizar(UUID id, UUID reclamo);
    boolean avanzar(UUID id, UUID reclamo, Construccion.Etapa etapa, String bitacora);
    boolean guardarFuente(UUID id, UUID reclamo, long repositorio, String nombre, String commit, String sha256);
    Optional<RegistroConstruccion> registro(UUID id, UUID reclamo);
    boolean recibir(UUID id, UUID reclamo);
    void guardarEntrega(UUID id, UUID entrega, String bitacora);
    void fallar(UUID id, String mensaje, String bitacora);
    void completar(UUID id);
    void caducar();
    List<Construccion> revisar();
    List<Construccion> notificar();
    void guardarCheck(UUID id, long check);
    void confirmarCheck(UUID id);
    void posponerCheck(UUID id);
}

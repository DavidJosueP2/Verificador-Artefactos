package ec.edu.uta.verificador.github.dominio;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.time.Instant;
import java.util.UUID;

public final class Construccion {
    public enum Estado { EN_COLA, COMPILANDO, RECIBIENDO, VERIFICANDO, COMPLETADA, FALLIDA }

    public enum Etapa { DESCARGA, MANIFIESTOS, PREPARACION, COMPILACION, SALIDAS, EMPAQUETADO, ENVIO }

    public static final class Progreso {
        public final String etapa;
        public final Instant desde;
        public final Instant inicio;
        public final Instant fin;
        public final Instant contacto;
        public final int delante;

        public Progreso(String etapa, Instant desde, Instant inicio, Instant fin, Instant contacto, int delante) {
            this.etapa = etapa;
            this.desde = desde;
            this.inicio = inicio;
            this.fin = fin;
            this.contacto = contacto;
            this.delante = delante;
        }
    }

    public final Progreso progreso;
    public final UUID id;
    public final UUID proyecto;
    public final String revision;
    public final String referencia;
    public final Integer pr;
    @JsonIgnore public final String comando;
    @JsonIgnore public final String salidas;
    public final Estado estado;
    @JsonIgnore public final UUID reclamo;
    public final Instant creadaEn;
    public final UUID entrega;
    @JsonIgnore public final String bitacora;
    public final boolean bitacoraDisponible;
    public final String decision;
    public final String mensaje;
    public final Long check;

    public Construccion(UUID id, UUID proyecto, String revision, String referencia, Integer pr, String comando,
                        String salidas, Estado estado, UUID reclamo, Instant creadaEn, UUID entrega,
                        String bitacora, String mensaje, Long check) {
        this(id, proyecto, revision, referencia, pr, comando, salidas, estado, reclamo, creadaEn, entrega,
            bitacora, mensaje, check, null, bitacora != null && !bitacora.trim().isEmpty());
    }

    public Construccion(UUID id, UUID proyecto, String revision, String referencia, Integer pr, String comando,
                        String salidas, Estado estado, UUID reclamo, Instant creadaEn, UUID entrega,
                        String bitacora, String mensaje, Long check, String decision, boolean bitacoraDisponible) {
        this(id, proyecto, revision, referencia, pr, comando, salidas, estado, reclamo, creadaEn, entrega, bitacora,
            mensaje, check, decision, bitacoraDisponible, null);
    }

    public Construccion(UUID id, UUID proyecto, String revision, String referencia, Integer pr, String comando,
                        String salidas, Estado estado, UUID reclamo, Instant creadaEn, UUID entrega,
                        String bitacora, String mensaje, Long check, String decision, boolean bitacoraDisponible,
                        Progreso progreso) {
        this.progreso = progreso;
        this.id = id;
        this.proyecto = proyecto;
        this.revision = revision;
        this.referencia = referencia;
        this.pr = pr;
        this.comando = comando;
        this.salidas = salidas;
        this.estado = estado;
        this.reclamo = reclamo;
        this.creadaEn = creadaEn;
        this.entrega = entrega;
        this.bitacora = bitacora;
        this.bitacoraDisponible = bitacoraDisponible;
        this.decision = decision;
        this.mensaje = mensaje;
        this.check = check;
    }

    public boolean terminada() {
        return estado == Estado.COMPLETADA || estado == Estado.FALLIDA;
    }

    public static boolean revisionValida(String revision) {
        return revision != null && revision.matches("[a-f0-9]{40}");
    }
}

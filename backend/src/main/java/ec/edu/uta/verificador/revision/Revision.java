package ec.edu.uta.verificador.revision;

import java.time.Instant;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonInclude(JsonInclude.Include.NON_NULL)
public final class Revision {

    public enum Estado {
        EN_COLA, VALIDANDO_WAR, CALCULANDO_HUELLA, PREPARADA, FALLIDA;

        boolean enCurso() {
            return this != PREPARADA && this != FALLIDA;
        }
    }

    private final UUID id;
    private final String archivo;
    private final long bytes;
    private final Instant iniciadaEn;
    private final Instant actualizadaEn;
    private final Estado estado;
    private final Estado etapaFallida;
    private final String sha256;
    private final String mensaje;

    @JsonCreator
    public Revision(
        @JsonProperty("id") UUID id,
        @JsonProperty("archivo") String archivo,
        @JsonProperty("bytes") long bytes,
        @JsonProperty("iniciadaEn") Instant iniciadaEn,
        @JsonProperty("actualizadaEn") Instant actualizadaEn,
        @JsonProperty("estado") Estado estado,
        @JsonProperty("etapaFallida") Estado etapaFallida,
        @JsonProperty("sha256") String sha256,
        @JsonProperty("mensaje") String mensaje
    ) {
        this.id = id;
        this.archivo = archivo;
        this.bytes = bytes;
        this.iniciadaEn = iniciadaEn;
        this.actualizadaEn = actualizadaEn;
        this.estado = estado;
        this.etapaFallida = etapaFallida;
        this.sha256 = sha256;
        this.mensaje = mensaje;
    }

    static Revision recibida(UUID id, String archivo, long bytes) {
        Instant ahora = Instant.now();
        return new Revision(id, archivo, bytes, ahora, ahora, Estado.EN_COLA, null, null, null);
    }

    Revision enEtapa(Estado etapa) {
        return new Revision(id, archivo, bytes, iniciadaEn, Instant.now(), etapa, null, null, null);
    }

    Revision preparada(String huella) {
        return new Revision(id, archivo, bytes, iniciadaEn, Instant.now(), Estado.PREPARADA, null, huella, null);
    }

    Revision fallida(String causa) {
        return new Revision(id, archivo, bytes, iniciadaEn, Instant.now(), Estado.FALLIDA, estado, null, causa);
    }

    public UUID getId() { return id; }
    public String getArchivo() { return archivo; }
    public long getBytes() { return bytes; }
    public Instant getIniciadaEn() { return iniciadaEn; }
    public Instant getActualizadaEn() { return actualizadaEn; }
    public Estado getEstado() { return estado; }
    public Estado getEtapaFallida() { return etapaFallida; }
    public String getSha256() { return sha256; }
    public String getMensaje() { return mensaje; }
}

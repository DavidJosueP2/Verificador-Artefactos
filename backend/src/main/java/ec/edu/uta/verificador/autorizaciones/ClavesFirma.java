package ec.edu.uta.verificador.autorizaciones;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

@Service
public class ClavesFirma {
    private static final String ESQUEMA="consta-origen/clave-firma/v1";
    private final JdbcTemplate db;
    private final Autoridad autoridad;
    private final ObjectMapper json;

    public ClavesFirma(JdbcTemplate db,Autoridad autoridad,ObjectMapper json) {
        this.db=db;
        this.autoridad=autoridad;
        this.json=json;
    }

    public static class Solicitud {
        public long version;
        public String accion,motivo,publicaAnterior,publicaNueva,documento,firmaAnterior,firmaNueva;
    }

    private static String hash(String texto) { return Autoridad.sha(texto.getBytes(StandardCharsets.UTF_8)); }

    private static String hashEvento(String texto,Instant registrada) { return hash(texto+"\n"+registrada); }

    private static String valor(String texto) { return texto==null ? "" : texto; }

    private static void exigir(boolean condicion,String mensaje) {
        if (!condicion) throw new IllegalArgumentException(mensaje);
    }

    private static String pin(String publica) {
        exigir(publica.length()<=256,"Clave pública inválida.");
        return publica.isEmpty() ? "" : Autoridad.huella(publica);
    }

    /** Serializa los cambios de clave con las operaciones que pueden emitir una firma del constructor. */
    void bloquear(long cuenta) {
        db.query("SELECT pg_advisory_xact_lock(?)", rs -> { }, Long.MIN_VALUE ^ cuenta);
    }

    private static final class Historial {
        final String original;
        String activa,ultima="";
        Instant fecha=Instant.EPOCH;
        final List<JsonNode> eventos=new ArrayList<>();
        Historial(String original) { this.original=original; activa=original; }

        boolean usada(String pin) {
            return original.equals(pin) || eventos.stream().anyMatch(e -> pin.equals(e.path("nueva").asText()));
        }
    }

    private Historial historial(long cuenta) throws IOException {
        Historial h=new Historial(autoridad.pin(cuenta));
        for (Map<String,Object> fila:db.queryForList("SELECT * FROM clave_firma_evento WHERE cuenta=? ORDER BY version",cuenta)) {
            String texto=(String)fila.get("documento");
            ObjectNode d=(ObjectNode)json.readTree(texto);
            Instant registrada=((Timestamp)fila.get("registrada")).toInstant();
            String firmaAnterior=(String)fila.get("firma_anterior"), firmaNueva=(String)fila.get("firma_nueva");
            if (!ESQUEMA.equals(d.path("esquema").asText()) || cuenta!=d.path("cuenta").asLong()
                || !h.ultima.equals(d.path("anterior").asText()) || !h.activa.equals(d.path("previa").asText())
                || !hashEvento(texto,registrada).equals(fila.get("huella")) || d.path("version").asLong()!=h.eventos.size()+1
                || d.path("version").asLong()!=(Long)fila.get("version")
                || Instant.parse(d.path("fecha").asText()).isBefore(h.fecha) || registrada.isBefore(Instant.parse(d.path("fecha").asText()))
                || !transicion(h,d) || !firmas(d,texto,firmaAnterior,firmaNueva))
                throw new IllegalStateException("El historial de claves no es válido. Firma suspendida.");
            h.activa=d.path("nueva").asText();
            h.fecha=registrada;
            h.ultima=hashEvento(texto,registrada);
            h.eventos.add(d.put("registrada",registrada.toString()));
        }
        if (!autoridad.ultimaClave(cuenta).equals(h.ultima))
            throw new IllegalStateException("El historial de claves difiere del registro protegido. Firma suspendida.");
        return h;
    }

    private boolean transicion(Historial h,JsonNode d) {
        String anterior=d.path("publicaAnterior").asText(), nueva=d.path("publicaNueva").asText();
        String destino=d.path("nueva").asText();
        boolean nuevaValida=!destino.isEmpty() && !h.usada(destino) && destino.equals(pin(nueva));
        boolean anteriorValida=!h.activa.isEmpty() && h.activa.equals(pin(anterior));
        switch (d.path("accion").asText()) {
            case "REGISTRAR": return h.activa.isEmpty() && anterior.isEmpty() && nuevaValida;
            case "RENOVAR": return anteriorValida && nuevaValida;
            case "REVOCAR": return anteriorValida && nueva.isEmpty() && destino.isEmpty();
            case "PERDIDA": return !h.activa.isEmpty() && anterior.isEmpty() && nueva.isEmpty() && destino.isEmpty();
            default: return false;
        }
    }

    private boolean firmas(JsonNode d,String texto,String anterior,String nueva) {
        String publicaAnterior=d.path("publicaAnterior").asText(), publicaNueva=d.path("publicaNueva").asText();
        return (publicaAnterior.isEmpty() ? anterior.isEmpty() : Autoridad.verifica(publicaAnterior,texto,anterior))
            && (publicaNueva.isEmpty() ? nueva.isEmpty() : Autoridad.verifica(publicaNueva,texto,nueva));
    }

    String activa(long cuenta) throws IOException { return historial(cuenta).activa; }

    boolean historica(long cuenta,String pin,Instant fecha) throws IOException {
        if (pin.isEmpty()) return false;
        Historial h=historial(cuenta);
        String activa=h.original;
        for (JsonNode evento:h.eventos) {
            if (Instant.parse(evento.path("registrada").asText()).isAfter(fecha)) break;
            activa=evento.path("nueva").asText();
        }
        return pin.equals(activa);
    }

    @Transactional(readOnly=true)
    public ObjectNode consultar(long cuenta,boolean conectado,boolean reciente) throws IOException {
        bloquear(cuenta);
        Historial h=historial(cuenta);
        Collections.reverse(h.eventos);
        return json.createObjectNode().put("cuenta",cuenta).put("operador",autoridad.operador(cuenta))
            .put("conectado",conectado).put("reciente",reciente).put("pin",h.activa).put("anterior",h.original)
            .put("version",h.eventos.size()).set("historial",json.valueToTree(h.eventos));
    }

    @Transactional(rollbackFor=Exception.class)
    public ObjectNode gestionar(long cuenta,String login,Solicitud s,boolean confirmar,boolean reciente) throws IOException {
        if (!autoridad.operador(cuenta)) throw new SecurityException("La cuenta no tiene el rol de autorizador.");
        bloquear(cuenta);
        Historial h=historial(cuenta);
        if (s.version!=h.eventos.size()) throw new IllegalStateException("Hay una versión más reciente de la clave.");
        exigir(s.motivo!=null && s.motivo.trim().length()>=3 && s.motivo.length()<=300,"Indica el motivo de la operación.");
        if ("PERDIDA".equals(s.accion) && !reciente) throw new SecurityException("Vuelve a conectar GitHub para revocar una clave perdida.");
        Instant fecha=Instant.now();
        if (confirmar) {
            exigir(s.documento!=null && s.documento.length()<4096,"Documento inválido.");
            try { fecha=Instant.parse(json.readTree(s.documento).path("fecha").asText()); }
            catch (Exception error) { throw new IllegalArgumentException("Documento inválido."); }
            exigir(!fecha.isAfter(Instant.now()) && fecha.isAfter(Instant.now().minusSeconds(300)) && !fecha.isBefore(h.fecha),"La revisión caducó.");
        }
        String publicaAnterior=valor(s.publicaAnterior), publicaNueva=valor(s.publicaNueva);
        ObjectNode d=json.createObjectNode().put("esquema",ESQUEMA).put("cuenta",cuenta).put("usuario",login)
            .put("version",s.version+1).put("anterior",h.ultima).put("fecha",fecha.toString())
            .put("accion",s.accion).put("motivo",s.motivo.trim()).put("previa",h.activa).put("nueva",pin(publicaNueva))
            .put("publicaAnterior",publicaAnterior).put("publicaNueva",publicaNueva);
        exigir(transicion(h,d),"La operación no corresponde a la clave vigente o intenta reutilizar una clave retirada.");
        String texto=json.writeValueAsString(d), huella=hash(texto);
        if (confirmar) {
            String firmaAnterior=valor(s.firmaAnterior), firmaNueva=valor(s.firmaNueva);
            if (!texto.equals(s.documento) || firmaAnterior.length()>200 || firmaNueva.length()>200
                || !firmas(d,texto,firmaAnterior,firmaNueva)) throw new SecurityException("Firma de la operación inválida.");
            Instant registrada=Instant.now().truncatedTo(ChronoUnit.MICROS);
            if (registrada.isBefore(fecha)) registrada=fecha.truncatedTo(ChronoUnit.MICROS).plus(1,ChronoUnit.MICROS);
            huella=hashEvento(texto,registrada);
            db.update("INSERT INTO clave_firma_evento(cuenta,version,huella,documento,firma_anterior,firma_nueva,registrada) VALUES (?,?,?,?,?,?,?)",
                cuenta,s.version+1,huella,texto,firmaAnterior,firmaNueva,Timestamp.from(registrada));
            autoridad.anclarClave(cuenta,h.ultima,huella);
        }
        return json.createObjectNode().put("documento",texto).put("huella",huella);
    }
}

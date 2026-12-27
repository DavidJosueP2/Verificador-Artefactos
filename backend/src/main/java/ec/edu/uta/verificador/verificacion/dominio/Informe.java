package ec.edu.uta.verificador.verificacion.dominio;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static ec.edu.uta.verificador.verificacion.dominio.Resultado.Control.*;

public final class Informe {
    public static final String INTERNO_V2 = "eeasa-build-v1/constructor-clave-interna/2";
    public static final String SPRING_V2 = "eeasa-build-v1/spring-angular-clave-interna/2";

    public static final String INTERNO_V3 = "eeasa-build-v1/constructor-clave-interna/3";
    public static final String SPRING_V3 = "eeasa-build-v1/spring-angular-clave-interna/3";

    public static final String INTERNO_V4 = "eeasa-build-v1/constructor-clave-interna/4";
    public static final String SPRING_V4 = "eeasa-build-v1/spring-angular-clave-interna/4";

    public static String perfilInternoVigente(boolean springAngular) {
        return springAngular ? SPRING_V4 : INTERNO_V4;
    }

    public enum Decision {
        SATISFACE_PERFIL, NO_SATISFACE_PERFIL, NO_DETERMINADA
    }

    public final String perfil;
    public final String sha256;
    public final Decision decision;
    public final List<Resultado> controles;
    public final Map<String, String> evidencias;
    private final List<EvaluacionControl> evaluaciones;

    public Informe(String perfil, String sha256, List<Resultado> controles, Map<String, String> evidencias) {
        this(perfil, sha256, controles, evidencias, Collections.emptyList());
    }

    public Informe(String perfil, String sha256, List<Resultado> controles, Map<String, String> evidencias,
                   List<EvaluacionControl> evaluaciones) {
        this.perfil = perfil;
        this.sha256 = sha256;
        this.controles = Collections.unmodifiableList(new ArrayList<>(controles));
        this.evidencias = Collections.unmodifiableMap(new LinkedHashMap<>(evidencias));
        this.evaluaciones = Collections.unmodifiableList(new ArrayList<>(evaluaciones));
        this.decision = decidir();
    }

    public List<EvaluacionControl> evaluaciones() { return evaluaciones; }

    public static Set<Resultado.Control> obligatorios(String perfil) {
        Set<Resultado.Control> controles = EnumSet.of(ENVASE, INVENTARIO, TIPO, ESTRUCTURA, IDENTIDAD_CONSTRUCTOR,
            HUELLA, FIRMA, PAREJA, INVOCACION, PARAMETROS);
        switch (perfil == null ? "" : perfil) {
            case INTERNO_V4:
            case SPRING_V4:
                controles.addAll(EnumSet.of(CONTRATO_INICIO, VALORES_INTERNOS, AUTORIDAD_EMISION,
                    TRANSPARENCIA_CAMPOS, PRODUCTOS_SECUNDARIOS, AUTORIA_CAMPOS, COMPLETITUD));
                // Los contratos vigentes incorporan las condiciones conservadas de sus versiones anteriores.
            case INTERNO_V3:
            case SPRING_V3:
                controles.addAll(EnumSet.of(EMISION, PROCESO, DEPENDENCIAS, ACOMPANANTES, PERMANENCIA));
            case INTERNO_V2:
            case SPRING_V2:
                controles.addAll(EnumSet.of(ORIGEN, RESOLUCION, METADATOS, PRODUCTO, DISPONIBILIDAD));
                break;
            case "eeasa-build-v1/1":
            case "eeasa-build-v1/constructor-clave-interna/1":
            case "eeasa-build-v1/spring-angular-clave-interna/1":
                break;
            default:
                return Collections.emptySet();
        }
        return controles;
    }

    private Decision decidir() {
        Set<Resultado.Control> pendientes = obligatorios(perfil);
        if (pendientes.isEmpty()) return Decision.NO_DETERMINADA;
        boolean completo = true;
        for (Resultado r : controles) {
            if (r.estado == Resultado.Estado.REFUTADO) return Decision.NO_SATISFACE_PERFIL;
            if (r.estado != Resultado.Estado.ACREDITADO || !pendientes.removeIf(c -> c.id.equals(r.id))) {
                completo = false;
            }
        }
        return completo && pendientes.isEmpty() ? Decision.SATISFACE_PERFIL : Decision.NO_DETERMINADA;
    }
}

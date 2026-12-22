package ec.edu.uta.verificador.verificacion.dominio;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class Informe {
    public enum Decision {
        SATISFACE_PERFIL, NO_SATISFACE_PERFIL, NO_DETERMINADA
    }

    public final String perfil;
    public final String sha256;
    public final Decision decision;
    public final List<Resultado> controles;
    public final Map<String, String> evidencias;

    public Informe(String perfil, String sha256, List<Resultado> controles, Map<String, String> evidencias) {
        this.perfil = perfil;
        this.sha256 = sha256;
        this.controles = Collections.unmodifiableList(new ArrayList<>(controles));
        this.evidencias = Collections.unmodifiableMap(new LinkedHashMap<>(evidencias));
        this.decision = decidir(controles);
    }

    private static Decision decidir(List<Resultado> controles) {
        Set<String> acreditados = new HashSet<>();
        for (Resultado r : controles) {
            if (r.estado == Resultado.Estado.REFUTADO) return Decision.NO_SATISFACE_PERFIL;
            if (r.estado == Resultado.Estado.ACREDITADO) acreditados.add(r.id);
        }
        for (Resultado.Control control : Resultado.Control.values()) {
            if (!acreditados.contains(control.id)) return Decision.NO_DETERMINADA;
        }
        return controles.size() == acreditados.size() ? Decision.SATISFACE_PERFIL : Decision.NO_DETERMINADA;
    }
}

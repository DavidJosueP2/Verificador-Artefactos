package ec.edu.uta.verificador.verificacion.dominio;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class Resultado {
    public enum Estado {
        ACREDITADO, REFUTADO, INDETERMINADO, NO_APLICA, ERROR
    }

    public final String id;
    public final List<String> disposiciones;
    public final Estado estado;
    public final String detalle;

    public Resultado(Control control, Estado estado, String detalle) {
        this.id = control.id;
        this.disposiciones = Collections.unmodifiableList(Arrays.asList(control.disposiciones.split(" ")));
        this.estado = estado;
        this.detalle = detalle;
    }

    /** Sólo se admiten exclusiones en los pasos condicionales de las fichas. */
    public static Estado determinar(Control control, VerificacionControl[] pasos) {
        Estado estado = Estado.ACREDITADO;
        for (int i = 0; i < pasos.length; i++) {
            VerificacionControl paso = pasos[i];
            if (paso != null && paso.estado == VerificacionControl.Estado.REFUTADA) return Estado.REFUTADO;
            if (paso != null && paso.estado == VerificacionControl.Estado.ERROR) estado = Estado.ERROR;
            boolean opcional = ((control == Control.METADATOS && i == 2)
                || ((control == Control.ACOMPANANTES || control == Control.PERMANENCIA) && i == 3))
                && paso != null
                && paso.estado == VerificacionControl.Estado.NO_APLICA;
            if (!opcional && estado == Estado.ACREDITADO && (paso == null || paso.estado != VerificacionControl.Estado.ACREDITADA))
                estado = Estado.INDETERMINADO;
        }
        return estado;
    }

    public enum Control {
        TIPO("CV-B08.1", "FP.01 VB1.05"),
        ESTRUCTURA("CV-B07.1", "FM.01 FM.02 FM.03 FM.04"),
        IDENTIDAD_CONSTRUCTOR("CV-B07.2", "FM.05 FI.08"),
        HUELLA("CV-B04.1", "BC1.02 VB1.04 AT.04"),
        FIRMA("CV-B14.2", "VB1.03 BC2.02 BB2.01"),
        PAREJA("CV-B15.3", "VB1.02 FI.07 VB1.06"),
        INVOCACION("CV-B17.1", "VB2.03 FE.02 VB2.04"),
        PARAMETROS("CV-B17.2", "VB2.05 VB2.06 FE.06"),
        ENVASE("LOCAL-01", "PERFIL-EEASA"),
        INVENTARIO("LOCAL-02", "PERFIL-EEASA"),
        ORIGEN("CV-T01.2", "VB2.02"),
        RESOLUCION("CV-B19.1", "FE.12 FE.13 FC.07 FC.06"),
        METADATOS("CV-B21.1", "FR.03 FR.04 FR.05"),
        PRODUCTO("CV-B04.2", "DP.01 FP.02 BC1.02"),
        DISPONIBILIDAD("CV-B09.1", "BP3.01 BP3.02 DP.05 DL.01"),
        EMISION("CV-B03.1", "BC1.01 BB1.01"),
        PROCESO("CV-B03.2", "BC1.03 BB1.01"),
        DEPENDENCIAS("CV-B20.1", "FE.09 FP.04 FI.05"),
        ACOMPANANTES("CV-B10.2", "DP.06 DL.04 AS.02"),
        PERMANENCIA("CV-B11.1", "DF.01 DF.02 DL.05"),
        CONTRATO_INICIO("CV-B18.1", "FE.01 FE.10 FE.05 FE.11"),
        VALORES_INTERNOS("CV-B18.2", "FE.07 FC.01 FC.02 FC.03"),
        AUTORIDAD_EMISION("CV-B12.2", "BC2.06 BC2.07 BB2.01"),
        TRANSPARENCIA_CAMPOS("CV-B13.3", "BC2E.03 FI.04"),
        PRODUCTOS_SECUNDARIOS("CV-B21.2", "FR.02"),
        AUTORIA_CAMPOS("CV-B13.2", "BC3.05 BC2E.01 BC2E.02 BC3.06"),
        COMPLETITUD("CV-B06.2", "BC2C.01 BC3.07");

        public final String id;
        private final String disposiciones;

        Control(String id, String disposiciones) {
            this.id = id;
            this.disposiciones = disposiciones;
        }
    }
}

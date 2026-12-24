package ec.edu.uta.verificador.github.aplicacion;

import ec.edu.uta.verificador.github.dominio.Construccion;
import ec.edu.uta.verificador.github.dominio.ProyectoGithub;
import ec.edu.uta.verificador.verificacion.dominio.ContextoConfianza;

import ec.edu.uta.verificador.verificacion.dominio.RegistroConstruccion;
import java.io.IOException;
import java.util.Map;

public interface FirmaDeConstruccion {
    String AUTORIZACION = "autorizacion.json";
    String SBOM_WORKSPACE = "sbom.workspace.cdx.json";
    String FIRMA_INTERNA = "firma.constructor.sig";
    String CLAVE_PUBLICA = "clave-constructor.pem";
    int LIMITE_SBOM = 2 * 1024 * 1024;

    ContextoConfianza confianza(Construccion construccion, ProyectoGithub proyecto, RegistroConstruccion.Recibo recibo);
    Map<String, byte[]> firmar(Construccion c, byte[] procedencia, ContextoConfianza confianza) throws IOException;
}

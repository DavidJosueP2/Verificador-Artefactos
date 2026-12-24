package ec.edu.uta.verificador.verificacion.infraestructura;

import com.fasterxml.jackson.databind.ObjectMapper;
import ec.edu.uta.verificador.verificacion.aplicacion.EvaluacionInterrumpida;
import ec.edu.uta.verificador.verificacion.dominio.Entrega;
import ec.edu.uta.verificador.verificacion.dominio.EvaluacionControl;
import ec.edu.uta.verificador.verificacion.dominio.Resultado;
import ec.edu.uta.verificador.verificacion.dominio.VerificacionControl;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipException;

final class EvaluarContenedor {
    private EvaluarContenedor() {}

    static EvaluacionControl evaluar(Entrega entrega, String sha256, Path producto, Path expansion, Path inventario,
                                    ObjectMapper json) throws EvaluacionInterrumpida {
        RegistroContenedor registro = new RegistroContenedor();
        try {
            List<InventarioEntrega.Archivo> archivos = InventarioEntrega.examinar(producto, expansion, registro);
            json.writeValue(inventario.toFile(), archivos);
            registro.guardar(archivos.size());
            return registro.terminar(entrega, sha256, Resultado.Estado.ACREDITADO,
                "Contenedor legible. Inventario observado de " + archivos.size() + " archivos con SHA-256.");
        } catch (InventarioEntrega.ContenedorInvalido error) {
            registro.fallar(VerificacionControl.Estado.REFUTADA, error.getMessage(), error.codigo);
            return registro.terminar(entrega, sha256, Resultado.Estado.REFUTADO, error.getMessage());
        } catch (ZipException error) {
            String detalle = "El lector ZIP no pudo interpretar o procesar el contenedor.";
            registro.fallar(VerificacionControl.Estado.REFUTADA, detalle, "ZIP_INVALIDO");
            return registro.terminar(entrega, sha256, Resultado.Estado.REFUTADO, detalle);
        } catch (IOException | RuntimeException error) {
            String detalle = "Una operación técnica se interrumpió antes de completar el inventario.";
            registro.fallar(VerificacionControl.Estado.ERROR, detalle, registro.codigoError());
            throw new EvaluacionInterrumpida(error, registro.terminar(entrega, sha256, Resultado.Estado.ERROR, detalle));
        }
    }
}

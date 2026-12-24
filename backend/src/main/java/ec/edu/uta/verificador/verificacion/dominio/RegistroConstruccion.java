package ec.edu.uta.verificador.verificacion.dominio;

import java.util.UUID;

/** Instantánea del trabajo autorizado y de los dos extremos del intercambio privado. */
public final class RegistroConstruccion {
    public static final String ARCHIVO = "construccion.json";

    public UUID trabajo;
    public UUID proyecto;
    public long repositorio;
    public String revision;
    public String creadaEn;
    public String iniciadaEn;
    public String recibidaEn;
    public Long idFuente;
    public String nombreFuente;
    public String commitFuente;
    public String sha256Fuente;
    public Recibo recibo;
    public UUID entrega;
    public String producto;
    public String sha256Producto;
    public String sha256Procedencia;

    public static final class Recibo {
        public String imagen;
        public String autorizacion;
        public UUID trabajo;
        public String sha256Fuente;
        public String sha256Producto;
        public String sha256Salidas;
    }
}

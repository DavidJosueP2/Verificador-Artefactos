package ec.edu.uta.verificador.verificacion.dominio;

import java.util.UUID;
import java.util.Map;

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

    public Emision emision;
    public String sha256Contrato;
    public String versionContrato;
    public String sha256SbomWorkspace;
    public Map<String, String> origenCampos;

    public static final class Emision {
        public UUID trabajo;
        public String instante;
        public String mecanismo;
        public String autoridad;
        public String canal;
        public String emisor;
        public String producto;
        public String sha256Producto;
        public String sha256Mensaje;
    }

    public static final class Modulo {
        public String directorio;
        public String imagen;
        public String red;
        public String sha256Comando;
        public String sha256Salidas;
        public String plan;
        public String[] gestores;
        public Boolean parcial;
        public Recurso[] recursos;
    }

    public static final class Recurso {
        public String uri;
        public String algoritmo;
        public String huella;
        public Boolean reutilizado;

        public boolean identificable() {
            if (uri == null || huella == null || algoritmo == null || reutilizado == null) return false;
            int longitud;
            switch (algoritmo) {
                case "sha256": longitud = 64; break;
                case "sha384": longitud = 96; break;
                case "sha512": longitud = 128; break;
                default: return false;
            }
            return huella.length() == longitud && huella.matches("[a-f0-9]+")
                && uri.length() <= 1024 && !uri.contains("/../")
                && (uri.matches("https://registry\\.npmjs\\.org/(?:@[a-zA-Z0-9_.-]+/)?[a-zA-Z0-9_.-]+/-/[a-zA-Z0-9_.+-]+\\.tgz")
                    || (algoritmo.equals("sha256") && uri.matches("https://repo\\.maven\\.apache\\.org/maven2/[a-zA-Z0-9_.+/-]+")));
        }
    }

    public static final class Recibo {
        public Modulo[] ejecucion;
        public String imagen;
        public String autorizacion;
        public UUID trabajo;
        public String sha256Fuente;
        public String sha256Producto;
        public String sha256Salidas;
        public String sha256SbomWorkspace;
        public String momentoSbom;
    }
}

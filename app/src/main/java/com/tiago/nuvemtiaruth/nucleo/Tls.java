package com.tiago.nuvemtiaruth.nucleo;

import java.net.Socket;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;

import javax.net.ssl.KeyManager;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.SSLException;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509ExtendedTrustManager;

/**
 * Conexão cifrada entre os dois celulares: só TLS 1.3, com certificado dos DOIS lados.
 * Cada celular cria a própria chave (no cofre do Android) e o QR code apresenta um ao outro.
 * Não se confia em autoridade certificadora nenhuma: vale apenas a impressão digital (SHA-256)
 * do certificado combinado no QR code. Um terceiro na mesma rede não consegue ler nem se passar por eles.
 */
public final class Tls {
    private Tls() {}

    public static final String[] VERSOES = {"TLSv1.3"};

    public static String digital(Certificate c) throws CertificateException {
        return Util.hex(Util.sha().digest(c.getEncoded()));
    }

    public static String digitalDoOutro(SSLSession s) throws SSLException {
        try {
            return digital(s.getPeerCertificates()[0]);
        } catch (CertificateException e) {
            throw new SSLException(e);
        }
    }

    /** Celular da tia: só aceita o servidor cuja impressão digital veio no QR code. */
    public static SSLContext cliente(KeyManager[] chaves, String digitalDoServidor) throws java.security.GeneralSecurityException {
        if (!Util.ehSha(digitalDoServidor)) throw new CertificateException("impressão digital inválida");
        return contexto(chaves, new Confianca(digitalDoServidor));
    }

    /**
     * Celular que guarda: exige um certificado de quem chega, mas quem decide se ele é conhecido
     * é o {@link Servico}, porque no primeiro contato (QR code) o certificado ainda é novo.
     */
    public static SSLContext servidor(KeyManager[] chaves) throws java.security.GeneralSecurityException {
        return contexto(chaves, new Confianca(null));
    }

    private static SSLContext contexto(KeyManager[] chaves, TrustManager t) throws java.security.GeneralSecurityException {
        SSLContext c = SSLContext.getInstance("TLSv1.3");
        c.init(chaves, new TrustManager[]{t}, Util.SORTE);
        return c;
    }

    public static void soSeguro(SSLSocket s) {
        s.setEnabledProtocols(VERSOES);
    }

    private static final class Confianca extends X509ExtendedTrustManager {
        private final String servidor;

        Confianca(String servidor) {
            this.servidor = servidor;
        }

        private void confereServidor(X509Certificate[] c) throws CertificateException {
            if (servidor == null || c == null || c.length == 0 || !Util.igual(servidor, digital(c[0])))
                throw new CertificateException("Este não é o celular que guarda os arquivos.");
        }

        private void confereCliente(X509Certificate[] c) throws CertificateException {
            if (servidor != null || c == null || c.length == 0) throw new CertificateException("Sem certificado.");
        }

        @Override public void checkClientTrusted(X509Certificate[] c, String a) throws CertificateException { confereCliente(c); }
        @Override public void checkClientTrusted(X509Certificate[] c, String a, Socket s) throws CertificateException { confereCliente(c); }
        @Override public void checkClientTrusted(X509Certificate[] c, String a, SSLEngine e) throws CertificateException { confereCliente(c); }
        @Override public void checkServerTrusted(X509Certificate[] c, String a) throws CertificateException { confereServidor(c); }
        @Override public void checkServerTrusted(X509Certificate[] c, String a, Socket s) throws CertificateException { confereServidor(c); }
        @Override public void checkServerTrusted(X509Certificate[] c, String a, SSLEngine e) throws CertificateException { confereServidor(c); }
        @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
    }
}

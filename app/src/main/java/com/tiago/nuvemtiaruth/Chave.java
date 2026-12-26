package com.tiago.nuvemtiaruth;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import com.tiago.nuvemtiaruth.nucleo.Tls;

import java.math.BigInteger;
import java.security.GeneralSecurityException;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.spec.ECGenParameterSpec;
import java.util.Date;

import javax.net.ssl.KeyManager;
import javax.net.ssl.KeyManagerFactory;
import javax.security.auth.x500.X500Principal;

/** A identidade deste celular. A chave nasce dentro do cofre do Android e não sai dele, nem em cópia de segurança. */
final class Chave {
    private Chave() {}

    private static final String NOME = "tiaruth";
    private static KeyManager[] gerentes;
    private static String digital;

    private static void abre() throws GeneralSecurityException {
        if (gerentes != null) return;
        try {
            KeyStore k = KeyStore.getInstance("AndroidKeyStore");
            k.load(null);
            if (!k.containsAlias(NOME)) {
                KeyPairGenerator g = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore");
                g.initialize(new KeyGenParameterSpec.Builder(NOME, KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                        .setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1"))
                        .setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256)
                        .setCertificateSubject(new X500Principal("CN=Nuvem da Tia Ruth"))
                        .setCertificateSerialNumber(new BigInteger(64, new java.security.SecureRandom()))
                        .setCertificateNotBefore(new Date(1700000000000L))
                        .setCertificateNotAfter(new Date(3786912000000L)) // 2090
                        .build());
                g.generateKeyPair();
            }
            KeyManagerFactory f = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            f.init(k, null);
            digital = Tls.digital(k.getCertificate(NOME));
            gerentes = f.getKeyManagers();
        } catch (java.io.IOException e) {
            throw new GeneralSecurityException(e);
        }
    }

    static synchronized KeyManager[] gerentes() throws GeneralSecurityException {
        abre();
        return gerentes;
    }

    static synchronized String digital() throws GeneralSecurityException {
        abre();
        return digital;
    }
}

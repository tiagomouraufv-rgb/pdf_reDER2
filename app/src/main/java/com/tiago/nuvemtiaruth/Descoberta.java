package com.tiago.nuvemtiaruth;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.util.Log;

import com.tiago.nuvemtiaruth.nucleo.Util;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Acha o celular que guarda quando o roteador troca o endereço dele. O anúncio na rede só leva um apelido
 * sem sentido; quem prova a identidade continua sendo o certificado.
 */
final class Descoberta {
    private Descoberta() {}

    private static final String TIPO = "_tiaruth._tcp.";

    private static String apelido(String digital) {
        return "tr-" + Util.hex(Util.sha().digest(("apelido" + digital).getBytes(StandardCharsets.UTF_8))).substring(0, 12);
    }

    static NsdManager.RegistrationListener anuncia(Context c, String digital, int porta) {
        NsdServiceInfo i = new NsdServiceInfo();
        i.setServiceName(apelido(digital));
        i.setServiceType(TIPO);
        i.setPort(porta);
        NsdManager.RegistrationListener l = new NsdManager.RegistrationListener() {
            @Override public void onRegistrationFailed(NsdServiceInfo s, int e) { Log.w(Central.TAG, "anúncio " + e); }
            @Override public void onUnregistrationFailed(NsdServiceInfo s, int e) { }
            @Override public void onServiceRegistered(NsdServiceInfo s) { }
            @Override public void onServiceUnregistered(NsdServiceInfo s) { }
        };
        c.getSystemService(NsdManager.class).registerService(i, NsdManager.PROTOCOL_DNS_SD, l);
        return l;
    }

    /** Devolve {endereço, porta} ou null. Bloqueia por até 6 segundos. */
    @SuppressWarnings("deprecation")
    static synchronized String[] procura(Context c, String digital) {
        NsdManager m = c.getSystemService(NsdManager.class);
        ArrayBlockingQueue<String[]> achou = new ArrayBlockingQueue<>(1);
        String nome = apelido(digital);
        NsdManager.DiscoveryListener l = new NsdManager.DiscoveryListener() {
            @Override public void onStartDiscoveryFailed(String t, int e) { achou.offer(new String[0]); }
            @Override public void onStopDiscoveryFailed(String t, int e) { }
            @Override public void onDiscoveryStarted(String t) { }
            @Override public void onDiscoveryStopped(String t) { }
            @Override public void onServiceLost(NsdServiceInfo s) { }
            @Override public void onServiceFound(NsdServiceInfo s) {
                if (!s.getServiceName().startsWith(nome)) return;
                m.resolveService(s, new NsdManager.ResolveListener() {
                    @Override public void onResolveFailed(NsdServiceInfo x, int e) { }
                    @Override public void onServiceResolved(NsdServiceInfo x) {
                        if (x.getHost() instanceof java.net.Inet4Address) achou.offer(new String[]{x.getHost().getHostAddress(), String.valueOf(x.getPort())});
                    }
                });
            }
        };
        try {
            m.discoverServices(TIPO, NsdManager.PROTOCOL_DNS_SD, l);
            String[] r = achou.poll(6, TimeUnit.SECONDS);
            return r == null || r.length == 0 ? null : r;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } finally {
            try {
                m.stopServiceDiscovery(l);
            } catch (IllegalArgumentException naoComecou) { }
        }
    }
}

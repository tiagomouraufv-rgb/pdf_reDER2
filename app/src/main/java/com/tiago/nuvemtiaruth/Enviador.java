package com.tiago.nuvemtiaruth;

import android.content.Context;
import android.util.Log;

import com.tiago.nuvemtiaruth.nucleo.Achados;
import com.tiago.nuvemtiaruth.nucleo.Cliente;
import com.tiago.nuvemtiaruth.nucleo.Util;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** Leva a fila para o celular que guarda, um arquivo de cada vez. */
final class Enviador {
    private Enviador() {}

    private static final AtomicBoolean ocupado = new AtomicBoolean();
    private static volatile boolean deNovo;
    static volatile String nome = "", erro = "";
    static volatile long feito, total;

    static boolean trabalhando() {
        return ocupado.get();
    }

    /** Devolve true se não sobrou nada na fila. */
    static boolean roda(Context c) {
        if (!Central.modo(c).equals("usa") || !Central.pareado(c)) return true;
        if (!ocupado.compareAndSet(false, true)) {
            deNovo = true;
            return true;
        }
        try {
            do {
                deNovo = false;
                erro = "";
                leva(c);
            } while (deNovo);
            return Central.achados(c).fila().isEmpty();
        } catch (Cliente.Recusado r) {
            erro = r.getMessage();
            return false;
        } catch (IOException | JSONException e) {
            Log.w(Central.TAG, "envio", e);
            erro = Central.noWifi(c) ? "Não achei o celular que guarda. Veja se ele está ligado e no Wi-Fi de casa." : "Esperando o Wi-Fi de casa.";
            return false;
        } finally {
            nome = "";
            ocupado.set(false);
            Central.avisa();
        }
    }

    private static void leva(Context c) throws IOException, JSONException {
        Achados a = Central.achados(c);
        List<JSONObject> fila = a.fila();
        if (fila.isEmpty()) return;
        Cliente x = Central.conecta(c);
        for (JSONObject o : fila) {
            String id = o.getString("id");
            if (!Achados.intacto(o)) {
                a.decide(java.util.Collections.singleton(id), "", false); // mudou ou sumiu: volta para ela ver
                continue;
            }
            nome = o.optString("nome");
            feito = 0;
            total = o.optLong("tam");
            Central.avisa();
            o = Analisador.analisa(c, id);
            if (o == null) continue;
            String sha = Util.sha(Achados.arquivo(o));
            o = a.muda(id, "sha", sha);
            JSONObject d = new JSONObject().put("nome", o.getString("nome")).put("tam", o.getLong("tam")).put("ms", o.getLong("mod")).put("sha", sha)
                    .put("estilo", o.optString("estilo")).put("assunto", o.optString("assunto")).put("origem", o.optString("origem"));
            if (o.has("previa")) d.put("previa", o.getJSONObject("previa"));
            long[] ultimo = {0};
            Cliente.Andamento anda = (f, t) -> {
                feito = f;
                if (System.currentTimeMillis() - ultimo[0] > 400) {
                    ultimo[0] = System.currentTimeMillis();
                    Central.avisa();
                }
                return true;
            };
            try {
                x.envia(Achados.arquivo(o), d, anda);
            } catch (Cliente.Recusado r) {
                if (r.codigo != 422 && r.codigo != 409 && r.codigo != 416) throw r;
                esperaUmPouco();
                x.envia(Achados.arquivo(o), d, anda);
            } catch (IOException caiu) {
                esperaUmPouco();
                x = Central.conecta(c);
                x.envia(Achados.arquivo(o), d, anda);
            }
            a.guardado(id, sha);
            Central.ajustes(c).edit().putLong("guardou", System.currentTimeMillis()).apply();
        }
        Central.guardaLista(c, x.lista());
    }

    private static void esperaUmPouco() throws IOException {
        try {
            Thread.sleep(1500);
        } catch (InterruptedException e) {
            throw new IOException(e);
        }
    }
}

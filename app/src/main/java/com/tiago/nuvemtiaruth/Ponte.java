package com.tiago.nuvemtiaruth;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Environment;
import android.os.PowerManager;
import android.util.Log;
import android.webkit.JavascriptInterface;
import android.webkit.MimeTypeMap;

import androidx.core.content.FileProvider;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.tiago.nuvemtiaruth.nucleo.Achados;
import com.tiago.nuvemtiaruth.nucleo.Cliente;
import com.tiago.nuvemtiaruth.nucleo.Convite;
import com.tiago.nuvemtiaruth.nucleo.Nuvem;
import com.tiago.nuvemtiaruth.nucleo.Servico;
import com.tiago.nuvemtiaruth.nucleo.Util;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Tudo o que a tela pode pedir ao app. */
final class Ponte {
    private final MainActivity tela;
    private final Context c;

    Ponte(MainActivity tela) {
        this.tela = tela;
        c = tela.getApplicationContext();
    }

    @JavascriptInterface
    public void chama(int id, String metodo, String argumentos) {
        Central.EQUIPE.execute(() -> {
            try {
                Object r = faz(metodo, new JSONObject(argumentos));
                tela.responde(id, true, r == null ? "null" : r.toString());
            } catch (Exception e) {
                Log.w(Central.TAG, metodo, e);
                String m = e.getMessage();
                boolean minha = e instanceof Cliente.Recusado || e instanceof Nuvem.Recusa || e instanceof Aviso;
                tela.responde(id, false, JSONObject.quote(minha && m != null ? m : e instanceof IOException && !guarda() ? "Não achei o celular que guarda. Veja se ele está ligado e se os dois estão no Wi-Fi de casa." : "Não deu certo. Tente de novo."));
            }
        });
    }

    /** Uma frase nossa, feita para a tela. */
    static final class Aviso extends Exception {
        Aviso(String m) {
            super(m);
        }
    }

    private boolean guarda() {
        return Central.modo(c).equals("guarda");
    }

    private SharedPreferences ajustes() {
        return Central.ajustes(c);
    }

    private static List<String> ids(JSONObject a) throws JSONException {
        JSONArray l = a.getJSONArray("ids");
        List<String> r = new ArrayList<>();
        for (int i = 0; i < l.length(); i++) r.add(l.getString(i));
        return r;
    }

    private Object faz(String metodo, JSONObject a) throws Exception {
        switch (metodo) {
            case "estado": return estado();
            case "modo":
                ajustes().edit().putString("modo", a.getString("modo")).apply();
                if (!guarda()) EnvioJob.agenda(c);
                return estado();
            case "permite": tela.permite(a.getString("oque")); return null;
            case "atualiza": Atualizador.procura(c, true); return null;
            case "procuraVersao": Atualizador.procura(c, false); return null;
            case "ajuste":
                if (a.has("sozinho")) ajustes().edit().putBoolean("atualizaSozinho", a.getBoolean("sozinho")).apply();
                if (a.has("tirar")) ajustes().edit().putString("tirar", a.getBoolean("tirar") ? "sim" : "nao").apply();
                if (a.has("audios")) {
                    ajustes().edit().putBoolean("audios", a.getBoolean("audios")).apply();
                    Central.EQUIPE.execute(() -> Analisador.roda(c));
                }
                return estado();

            // ----- celular da tia -----
            case "leQr": tela.leQr(); return null;
            case "pareia": return pareia(a.getString("texto"));
            case "procura": Central.EQUIPE.execute(() -> Analisador.roda(c)); return null;
            case "grupos": return grupos(a.optBoolean("tudo"));
            case "decide": return decide(a);
            case "guardaTudo": {
                List<String> l = new ArrayList<>();
                for (JSONObject o : Central.achados(c).todos()) if (o.optString("d").isEmpty()) l.add(o.getString("id"));
                Central.achados(c).decide(l, "enviar", a.getBoolean("tirar"));
                verificou();
                EnvioService.envia(c);
                return l.size();
            }
            case "tentaEnviar": EnvioService.envia(c); return null;
            case "libera": return libera();
            case "corrige":
                Central.achados(c).muda(a.getString("id"), "estilo", a.getString("estilo"));
                return null;
            case "abreAqui": {
                JSONObject o = Central.achados(c).pega(a.getString("id"));
                if (o == null) throw new Aviso("Este arquivo não está mais no celular.");
                mostra(Achados.arquivo(o), a.optBoolean("mandar"));
                return null;
            }

            // ----- a nuvem, dos dois lados -----
            case "lista": return lista(a.optBoolean("rapido"));
            case "lixo": case "restaura": case "organiza": return muda(metodo, a);
            case "abre": mostra(traz(a.getString("id"), new File(c.getCacheDir(), "abertos/" + a.getString("id")), a.getString("onde")), a.optBoolean("mandar")); return null;
            case "traz": {
                File f = traz(a.getString("id"), new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), Central.PASTA), a.getString("onde"));
                android.media.MediaScannerConnection.scanFile(c, new String[]{f.getPath()}, null, null);
                return f.getName();
            }
            case "pendrive": tela.escolhePendrive(); return null;
            case "paraPendrive": Pendrive.parar = true; return null;

            // ----- celular que guarda -----
            case "lugares": return Central.lugares(c);
            case "guardaEm":
                ajustes().edit().putString("pasta", a.getString("pasta")).apply();
                ServidorService.liga(c);
                return estado();
            case "convite": return convite();
            case "fechaConvite": if (ServidorService.servico != null) ServidorService.servico.cancelaConvite(); return null;
            case "amigos": return servico().amigos();
            case "desconecta": servico().desconecta(a.getString("id")); return null;
            case "pc": return new JSONObject().put("codigo", ServidorService.abrePc()).put("endereco", endereco());
            case "fechaPc": ServidorService.fechaPc(); return null;
            default: throw new IllegalArgumentException(metodo);
        }
    }

    private String endereco() throws Aviso {
        String ip = Central.meuIp();
        if (ip == null) throw new Aviso("Este celular não está no Wi-Fi. Conecte no Wi-Fi de casa e tente de novo.");
        return "https://" + ip + ":" + Central.PORTA_PC;
    }

    private static Servico servico() throws Aviso {
        Servico s = ServidorService.servico;
        if (s == null || !ServidorService.ligado()) throw new Aviso(ServidorService.erro.isEmpty() ? "A nuvem ainda está ligando. Espere um pouquinho." : ServidorService.erro);
        return s;
    }

    private static Nuvem nuvem() throws Aviso {
        servico();
        return ServidorService.nuvem;
    }

    JSONObject estado() throws Exception {
        String modo = Central.modo(c);
        SharedPreferences p = ajustes();
        JSONObject j = new JSONObject().put("modo", modo).put("versao", Central.versao(c)).put("acesso", Central.temAcesso()).put("atualizacao", Atualizador.comoJson(c))
                .put("pendrive", Pendrive.comoJson()).put("ultimoPendrive", p.getLong("pendrive", 0)).put("avisos", tela.podeAvisar())
                .put("bateria", c.getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(c.getPackageName()));
        if (modo.equals("usa")) {
            Achados a = Central.achados(c);
            List<JSONObject> fila = a.fila();
            int ainda = 0;
            long aindaTam = 0;
            for (JSONObject o : a.todos()) if (o.optString("d").equals("guardado")) {
                ainda++;
                aindaTam += o.optLong("tam");
            }
            j.put("aindaAqui", ainda).put("aindaAquiTam", aindaTam);
            j.put("pareado", Central.pareado(c)).put("servidor", p.getString("servidor", "")).put("novos", a.novos()).put("fila", fila.size())
                    .put("enviando", Enviador.trabalhando() && !Enviador.nome.isEmpty() ? new JSONObject().put("nome", Enviador.nome).put("feito", Enviador.feito).put("total", Enviador.total) : JSONObject.NULL)
                    .put("erro", fila.isEmpty() ? "" : Enviador.erro).put("olhando", new JSONObject().put("feito", Analisador.feito).put("total", Analisador.total))
                    .put("verificou", p.getLong("verificou", 0)).put("guardou", p.getLong("guardou", 0)).put("visto", p.getLong("visto", 0))
                    .put("tirar", p.getString("tirar", "")).put("audios", p.getBoolean("audios", false)).put("la", new JSONObject(p.getString("estado", "{}")));
        } else if (modo.equals("guarda")) {
            Nuvem n = ServidorService.nuvem;
            j.put("pasta", p.getString("pasta", "")).put("ligado", ServidorService.ligado()).put("erro", ServidorService.erro).put("ultimo", ServidorService.ultimo).put("wifi", Central.meuIp() != null)
                    .put("la", n == null ? new JSONObject() : n.estado()).put("amigos", ServidorService.servico == null ? 0 : ServidorService.servico.amigos().length())
                    .put("convite", ServidorService.servico != null && ServidorService.servico.conviteAberto()).put("pc", ServidorService.servico != null && ServidorService.servico.pcAberto());
        }
        return j;
    }

    /** Tira do celular o que já está na nuvem, conferindo agora, arquivo por arquivo, que a cópia existe mesmo. */
    private Object libera() throws Exception {
        Achados a = Central.achados(c);
        JSONArray l = Central.conecta(c).lista();
        Central.guardaLista(c, l);
        java.util.Set<String> la = new java.util.HashSet<>();
        for (JSONObject o : Central.comoLista(l)) if (o.optLong("lixo") == 0) la.add(o.optString("sha"));
        List<String> ids = new ArrayList<>();
        long tam = 0;
        for (JSONObject o : a.todos()) {
            if (!o.optString("d").equals("guardado") || !la.contains(o.optString("sha")) || !Achados.intacto(o) || !Util.sha(Achados.arquivo(o)).equals(o.optString("sha"))) continue;
            ids.add(o.getString("id"));
            tam += o.optLong("tam");
        }
        int falhas = a.apaga(ids);
        return new JSONObject().put("n", ids.size() - falhas).put("tam", tam);
    }

    private Object pareia(String texto) throws Exception {
        Convite v = Convite.le(texto);
        if (v == null) throw new Aviso("Este não é o código da Nuvem da Tia Ruth. Aponte para o quadradinho que aparece no celular que guarda.");
        String nome = Central.pareia(c, v);
        Central.EQUIPE.execute(() -> Analisador.roda(c));
        Central.avisa();
        return new JSONObject().put("nome", nome);
    }

    private Object convite() throws Exception {
        Servico s = servico();
        String ip = Central.meuIp();
        if (ip == null) throw new Aviso("Este celular não está no Wi-Fi. Conecte no Wi-Fi de casa e tente de novo.");
        String texto = new Convite(ip, Central.PORTA, Chave.digital(), s.novoSegredo()).toString();
        BitMatrix m = new QRCodeWriter().encode(texto, BarcodeFormat.QR_CODE, 0, 0);
        StringBuilder q = new StringBuilder();
        for (int y = 0; y < m.getHeight(); y++) for (int x = 0; x < m.getWidth(); x++) q.append(m.get(x, y) ? '1' : '0');
        return new JSONObject().put("lado", m.getWidth()).put("pontos", q);
    }

    private Object grupos(boolean tudo) throws Exception {
        Achados a = Central.achados(c);
        JSONArray r = new JSONArray();
        for (Map.Entry<String, List<JSONObject>> e : a.grupos(tudo).entrySet()) {
            JSONArray l = new JSONArray();
            long tam = 0;
            for (JSONObject o : e.getValue()) {
                tam += o.optLong("tam");
                String m = a.motivo(o.optString("id"));
                // só o que a tela usa: podem ser mais de dez mil arquivos
                l.put(new JSONObject().put("id", o.opt("id")).put("nome", o.opt("nome")).put("tipo", o.opt("tipo")).put("tam", o.opt("tam")).put("origem", o.opt("origem")).put("previa", o.opt("previa")).put("motivo", m));
            }
            r.put(new JSONObject().put("nome", e.getKey()).put("tam", tam).put("itens", l));
        }
        return r;
    }

    private void verificou() {
        ajustes().edit().putLong("verificou", System.currentTimeMillis()).apply();
    }

    private Object decide(JSONObject a) throws Exception {
        List<String> l = ids(a);
        Achados x = Central.achados(c);
        int falhas = 0;
        switch (a.getString("oque")) {
            case "apagar": falhas = x.apaga(l); break;
            case "guardar":
                x.decide(l, "enviar", a.getBoolean("tirar"));
                EnvioService.envia(c);
                break;
            case "deixar": x.decide(l, "deixar", false); break;
            default: throw new IllegalArgumentException();
        }
        verificou();
        if (falhas > 0) throw new Aviso("Não consegui apagar " + (falhas == 1 ? "1 arquivo" : falhas + " arquivos") + ". Tente de novo.");
        return null;
    }

    // ---------- a nuvem ----------

    private Object lista(boolean rapido) throws Exception {
        if (guarda()) return nuvem().lista();
        if (!rapido) Central.guardaLista(c, Central.conecta(c).lista());
        return Central.listaGuardada(c);
    }

    private Object muda(String metodo, JSONObject a) throws Exception {
        String estilo = a.has("estilo") ? a.getString("estilo") : null, assunto = a.has("assunto") ? a.getString("assunto") : null;
        JSONArray r = new JSONArray();
        Cliente x = guarda() ? null : Central.conecta(c);
        for (String id : ids(a)) {
            if (x != null) r.put(x.acao(metodo, id, "estilo", estilo, "assunto", assunto));
            else r.put(metodo.equals("lixo") ? nuvem().lixo(id) : metodo.equals("restaura") ? nuvem().restaura(id) : nuvem().organiza(id, estilo, assunto));
        }
        if (x != null) Central.guardaLista(c, x.lista());
        return r;
    }

    /** Copia da nuvem para este celular, conferindo o SHA-256. */
    private File traz(String id, File pasta, String onde) throws Exception {
        JSONObject o = null;
        for (JSONObject y : Central.comoLista(guarda() ? nuvem().lista() : Central.listaGuardada(c))) if (y.optString("id").equals(id)) o = y;
        if (o == null) throw new Aviso("Este arquivo não está mais na nuvem.");
        pasta.mkdirs();
        String nome = Util.nomeSeguro(o.getString("nome"));
        File f = new File(pasta, nome);
        int p = nome.lastIndexOf('.');
        for (int i = 2; f.exists(); i++) {
            if (f.length() == o.getLong("tam") && Util.sha(f).equals(o.getString("sha"))) return f;
            f = new File(pasta, (p > 0 ? nome.substring(0, p) : nome) + " (" + i + ")" + (p > 0 ? nome.substring(p) : ""));
        }
        File t = new File(pasta, "." + f.getName() + ".part");
        try (FileOutputStream s = new FileOutputStream(t)) {
            if (guarda()) try (InputStream in = nuvem().abre(o)) {
                Util.copia(in, s);
            }
            else Central.conecta(c).baixa(id, o.getString("sha"), s, null);
        } catch (IOException e) {
            t.delete();
            throw e;
        }
        if (!t.renameTo(f)) throw new IOException("não gravou");
        return f;
    }

    /** Abre no aplicativo do celular que entende este tipo, ou manda para alguém. */
    private void mostra(File f, boolean mandar) throws Aviso {
        Uri u = FileProvider.getUriForFile(c, c.getPackageName() + ".arquivos", f);
        String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(Util.extensao(f.getName()));
        if (mime == null) mime = "application/octet-stream";
        Intent i;
        if (mandar) {
            i = new Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, u);
            i.setClipData(ClipData.newRawUri("", u));
            i = Intent.createChooser(i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null);
        } else i = new Intent(Intent.ACTION_VIEW).setDataAndType(u, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            tela.startActivity(i);
        } catch (ActivityNotFoundException e) {
            throw new Aviso("Este celular não tem um aplicativo que abra este tipo de arquivo.");
        }
    }

    void copiaPara(Uri pendrive) {
        EnvioService.faz(c, () -> {
            try {
                if (guarda()) {
                    Nuvem n = nuvem();
                    Pendrive.roda(c, pendrive, Central.comoLista(n.lista()), (o, s) -> {
                        try (InputStream in = n.abre(o)) {
                            Util.copia(in, s);
                        }
                    });
                } else {
                    Cliente x = Central.conecta(c);
                    Pendrive.roda(c, pendrive, Central.comoLista(x.lista()), (o, s) -> x.baixa(o.optString("id"), o.optString("sha"), s, null));
                }
            } catch (Aviso | IOException e) {
                Log.w(Central.TAG, "pendrive", e);
                Pendrive.situacao = "falhou";
                Central.avisa();
            }
        });
    }

    // ---------- miniaturas ----------

    /** "/mini/aqui/ID" (arquivo deste celular) ou "/mini/nuvem/ID". Fica guardada para abrir rápido. */
    byte[] miniatura(String onde, String id, int lado) {
        if (!id.matches("[0-9a-f]{8,40}")) return null;
        File f = new File(c.getCacheDir(), "mini/" + onde + id + "_" + lado + ".jpg");
        try {
            if (f.isFile()) try (InputStream in = new FileInputStream(f)) {
                return Util.tudo(in, 8 << 20);
            }
            byte[] b;
            if (onde.equals("aqui")) {
                JSONObject o = Central.achados(c).pega(id);
                b = o == null ? null : Midia.miniatura(Achados.arquivo(o), o.optString("tipo"), lado);
            } else if (guarda()) {
                JSONObject o = nuvem().item(id);
                b = o == null ? null : Midia.miniatura(nuvem().arquivo(o), o.optString("tipo"), lado);
            } else b = Central.conecta(c).miniatura(id);
            if (b == null) return null;
            f.getParentFile().mkdirs();
            File t = new File(f.getPath() + Util.aleatorio(4));
            try (FileOutputStream s = new FileOutputStream(t)) {
                s.write(b);
            }
            if (!t.renameTo(f)) t.delete();
            return b;
        } catch (Exception e) {
            return null;
        }
    }
}

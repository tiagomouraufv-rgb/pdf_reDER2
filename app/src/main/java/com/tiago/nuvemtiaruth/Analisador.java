package com.tiago.nuvemtiaruth;

import android.content.Context;
import android.graphics.Bitmap;
import android.util.Log;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.face.Face;
import com.google.mlkit.vision.face.FaceDetection;
import com.google.mlkit.vision.face.FaceDetector;
import com.google.mlkit.vision.label.ImageLabel;
import com.google.mlkit.vision.label.ImageLabeler;
import com.google.mlkit.vision.label.ImageLabeling;
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import com.tiago.nuvemtiaruth.nucleo.Achados;
import com.tiago.nuvemtiaruth.nucleo.Classifica;
import com.tiago.nuvemtiaruth.nucleo.Previa;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Olha cada arquivo novo e sugere o grupo. Tudo acontece dentro do celular: os modelos vêm no APK
 * e nenhuma foto sai para ser analisada.
 */
final class Analisador {
    private Analisador() {}

    static volatile int feito, total;
    private static final AtomicBoolean ocupado = new AtomicBoolean();
    private static TextRecognizer texto;
    private static FaceDetector rostos;
    private static ImageLabeler elementos;

    /** Procura arquivos novos e analisa os que faltam, dos mais recentes para os mais antigos. */
    static void roda(Context c) {
        if (!Central.temAcesso() || !ocupado.compareAndSet(false, true)) return;
        try {
            Achados a = Central.achados(c);
            a.procura(Central.raizes(), Central.ajustes(c).getBoolean("audios", false), System.currentTimeMillis());
            Central.avisa();
            a.comparaIguais(Central.comoLista(Central.listaGuardada(c)));
            Central.avisa();
            List<JSONObject> l = new ArrayList<>();
            for (JSONObject o : a.todos()) if (Achados.faltaOlhar(o)) l.add(o);
            l.sort((x, y) -> Long.compare(y.optLong("mod"), x.optLong("mod")));
            feito = 0;
            total = l.size();
            for (JSONObject o : l) {
                analisa(c, o.optString("id"));
                if (++feito % 10 == 0 || feito == total) Central.avisa();
            }
        } catch (IOException | JSONException e) {
            Log.w(Central.TAG, "procura", e);
        } finally {
            total = feito = 0;
            ocupado.set(false);
            Central.avisa();
        }
    }

    /** Um arquivo. Também é chamado antes do envio, para ele já chegar na pasta certa. */
    static synchronized JSONObject analisa(Context c, String id) throws IOException, JSONException {
        Achados a = Central.achados(c);
        JSONObject o = a.pega(id);
        if (o == null || !Achados.faltaOlhar(o)) return o;
        File f = Achados.arquivo(o);
        String estilo = "", assunto = "", origem = Achados.origem(f, o.optString("origem"));
        JSONObject previa = null;
        switch (o.optString("tipo")) {
            case "Vídeos": {
                int s = Midia.segundos(f);
                estilo = s > Achados.VIDEO_LONGO ? "Longos" : "Curtos";
                previa = new JSONObject().put("titulo", "").put("texto", "").put("info", s >= 60 ? s / 60 + " min " + s % 60 + " s" : s + " s");
                break;
            }
            case "PDF": {
                int[] n = {0};
                try {
                    Bitmap b = Midia.pagina(f, 1400, n);
                    previa = Previa.texto(le(b), Previa.quantos(n[0], "página"));
                    b.recycle();
                } catch (IOException | RuntimeException e) {
                    previa = Previa.texto("", "Protegido ou estragado");
                }
                break;
            }
            case "Word": case "PowerPoint": case "Excel":
                previa = Previa.office(f);
                break;
            case "Fotos": {
                Bitmap b = Midia.imagem(f, "Fotos", 1280);
                if (b == null) break;
                String t = le(b);
                int[] lados = {0, 0};
                boolean marca = Midia.temCamera(f, lados), camera = Classifica.deCamera(origem, marca, lados[0], lados[1]);
                boolean canal = !marca && (origem.startsWith("WhatsApp") || origem.equals("Telegram")), produto = canal && produto(b);
                // o texto e o fundo já resolvem muitas; só o resto precisa procurar rostos e elementos
                String pronto = Classifica.peloTexto(t, produto, canal);
                // foto dela com um cartaz de "promoção" ou "bom dia" ao fundo continua sendo foto dela
                if (camera && !canal && !pronto.equals("Documentos e recibos")) pronto = "";
                boolean resolvido = !pronto.isEmpty();
                int r = resolvido ? 0 : contaRostos(b);
                Map<String, Float> e = resolvido ? new HashMap<>() : elementos(b);
                b.recycle();
                estilo = resolvido ? pronto : camera ? "Fotos de câmera" : Classifica.estilo(t, produto, canal, r, e);
                assunto = Classifica.assunto(estilo, r, e);
                if (estilo.equals("Documentos e recibos")) previa = Previa.texto(t, "Foto");
                break;
            }
            default:
        }
        // ela pode ter decidido algo enquanto a análise rodava: muda() parte do registro atual
        return previa == null ? a.muda(id, "visto", true, "regra", Achados.REGRA, "origem", origem, "estilo", estilo, "assunto", assunto)
                : a.muda(id, "visto", true, "regra", Achados.REGRA, "origem", origem, "estilo", estilo, "assunto", assunto, "previa", previa);
    }

    private static boolean produto(Bitmap b) {
        Bitmap p = Bitmap.createScaledBitmap(b, 64, 64, true);
        int[] cores = new int[64 * 64];
        p.getPixels(cores, 0, 64, 0, 0, 64, 64);
        if (p != b) p.recycle();
        return Classifica.produto(cores, 64, 64);
    }

    private static String le(Bitmap b) {
        try {
            if (texto == null) texto = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
            return Tasks.await(texto.process(InputImage.fromBitmap(b, 0)), 30, TimeUnit.SECONDS).getText();
        } catch (Exception e) {
            Log.w(Central.TAG, "texto", e);
            return "";
        }
    }

    private static int contaRostos(Bitmap b) {
        try {
            if (rostos == null) rostos = FaceDetection.getClient();
            List<Face> l = Tasks.await(rostos.process(InputImage.fromBitmap(b, 0)), 30, TimeUnit.SECONDS);
            return l.size();
        } catch (Exception e) {
            Log.w(Central.TAG, "rostos", e);
            return 0;
        }
    }

    private static Map<String, Float> elementos(Bitmap b) {
        Map<String, Float> m = new HashMap<>();
        try {
            if (elementos == null) elementos = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS);
            for (ImageLabel l : Tasks.await(elementos.process(InputImage.fromBitmap(b, 0)), 30, TimeUnit.SECONDS)) m.put(l.getText(), l.getConfidence());
        } catch (Exception e) {
            Log.w(Central.TAG, "elementos", e);
        }
        return m;
    }
}

package com.tiago.nuvemtiaruth;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.util.Log;

import com.tiago.nuvemtiaruth.nucleo.Util;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Copia a nuvem para o pendrive, com as mesmas pastas. Só acrescenta: nunca apaga nada do pendrive. */
final class Pendrive {
    interface Fonte { void copia(JSONObject o, OutputStream para) throws IOException; }

    static volatile String situacao = "";
    static volatile int feito, total, pulados, falhas;
    static volatile boolean parar;

    private final ContentResolver r;
    private final Uri arvore;
    private final Map<String, Map<String, String[]>> pastas = new HashMap<>();

    private Pendrive(Context c, Uri arvore) {
        r = c.getContentResolver();
        this.arvore = arvore;
    }

    static JSONObject comoJson() throws JSONException {
        return new JSONObject().put("situacao", situacao).put("feito", feito).put("total", total).put("pulados", pulados).put("falhas", falhas);
    }

    static void roda(Context c, Uri arvore, List<JSONObject> itens, Fonte fonte) {
        parar = false;
        feito = pulados = falhas = 0;
        situacao = "copiando";
        itens.removeIf(o -> o.optLong("lixo") > 0);
        total = itens.size();
        Central.avisa();
        Pendrive p = new Pendrive(c, arvore);
        int seguidas = 0;
        for (JSONObject o : itens) {
            if (parar) break;
            try {
                p.copia(o, fonte);
                seguidas = 0;
            } catch (IOException | RuntimeException e) {
                Log.w(Central.TAG, "pendrive", e);
                falhas++;
                if (++seguidas >= 5) break; // tiraram o pendrive ou ele encheu
            }
            feito++;
            Central.avisa();
        }
        situacao = parar ? "parado" : falhas > 0 ? "falhou" : "pronto";
        if (situacao.equals("pronto")) Central.ajustes(c).edit().putLong("pendrive", System.currentTimeMillis()).apply();
        Central.avisa();
    }

    /** Os filhos de uma pasta: nome → {id, tamanho}. */
    private Map<String, String[]> filhos(String id) throws IOException {
        Map<String, String[]> m = pastas.get(id);
        if (m != null) return m;
        m = new HashMap<>();
        try (Cursor k = r.query(DocumentsContract.buildChildDocumentsUriUsingTree(arvore, id), new String[]{Document.COLUMN_DISPLAY_NAME, Document.COLUMN_DOCUMENT_ID, Document.COLUMN_SIZE}, null, null, null)) {
            if (k == null) throw new IOException("O pendrive não respondeu.");
            while (k.moveToNext()) m.put(k.getString(0), new String[]{k.getString(1), k.isNull(2) ? "0" : k.getString(2)});
        }
        pastas.put(id, m);
        return m;
    }

    private String cria(String pai, String mime, String nome) throws IOException {
        Uri u = DocumentsContract.createDocument(r, DocumentsContract.buildDocumentUriUsingTree(arvore, pai), mime, nome);
        if (u == null) throw new IOException("Não consegui gravar no pendrive.");
        return DocumentsContract.getDocumentId(u);
    }

    private void copia(JSONObject o, Fonte fonte) throws IOException {
        String id = DocumentsContract.getTreeDocumentId(arvore);
        String[] partes = (Central.PASTA + "/" + o.optString("onde")).split("/");
        for (int i = 0; i < partes.length - 1; i++) {
            Map<String, String[]> f = filhos(id);
            if (!f.containsKey(partes[i])) f.put(partes[i], new String[]{cria(id, Document.MIME_TYPE_DIR, partes[i]), "0"});
            id = f.get(partes[i])[0];
        }
        String nome = partes[partes.length - 1];
        int ponto = nome.lastIndexOf('.');
        String base = ponto > 0 ? nome.substring(0, ponto) : nome, ext = ponto > 0 ? nome.substring(ponto) : "";
        // mesmo nome com outro tamanho pode ser um arquivo que ela editou no pendrive: não toca nele
        for (int n = 2; filhos(id).containsKey(nome); n++) {
            if (filhos(id).get(nome)[1].equals(String.valueOf(o.optLong("tam")))) {
                pulados++;
                return;
            }
            nome = base + " (" + n + ")" + ext;
        }
        String doc = cria(id, "application/octet-stream", nome);
        Uri u = DocumentsContract.buildDocumentUriUsingTree(arvore, doc);
        try (OutputStream s = r.openOutputStream(u, "wt")) {
            if (s == null) throw new IOException("Não consegui gravar no pendrive.");
            fonte.copia(o, s);
        }
        try (InputStream in = r.openInputStream(u)) {
            if (in == null || !Util.igual(o.optString("sha"), Util.sha(in))) throw new IOException("A cópia no pendrive não ficou igual.");
        } catch (IOException e) {
            DocumentsContract.deleteDocument(r, u); // a cópia estragada que acabamos de criar
            throw e;
        }
        filhos(id).put(nome, new String[]{doc, String.valueOf(o.optLong("tam"))});
    }
}

package com.tiago.nuvemtiaruth.nucleo;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Prévia sem IA: trechos copiados do próprio documento (título, tamanho e primeiras frases). */
public final class Previa {
    private Previa() {}

    private static final int MAX = 12 << 20;

    /** Word, PowerPoint e Excel atuais (são arquivos .zip com textos dentro). Devolve null se não der para ler. */
    public static JSONObject office(File f) {
        try (ZipFile z = new ZipFile(f)) {
            switch (Util.extensao(f.getName())) {
                case "docx": return word(z);
                case "pptx": case "ppsx": return slides(z);
                case "xlsx": case "xlsm": return planilha(z);
                default: return null;
            }
        } catch (Exception estranho) {
            return null;
        }
    }

    private static String parte(ZipFile z, String nome) throws IOException {
        ZipEntry e = z.getEntry(nome);
        if (e == null) return "";
        try (InputStream in = z.getInputStream(e)) {
            return new String(Util.tudo(in, MAX), StandardCharsets.UTF_8);
        }
    }

    private static JSONObject word(ZipFile z) throws IOException, JSONException {
        List<String> p = paragrafos(parte(z, "word/document.xml"), "w");
        String pag = um("<Pages>(\\d+)</Pages>", parte(z, "docProps/app.xml"));
        return de(p, pag.isEmpty() ? "Word" : quantos(Integer.parseInt(pag), "página"));
    }

    private static JSONObject slides(ZipFile z) throws IOException, JSONException {
        List<String> titulos = new ArrayList<>();
        int n = 0;
        while (z.getEntry("ppt/slides/slide" + (n + 1) + ".xml") != null) {
            n++;
            if (n > 40) continue;
            List<String> p = paragrafos(parte(z, "ppt/slides/slide" + n + ".xml"), "a");
            if (!p.isEmpty()) titulos.add(p.get(0));
        }
        if (n == 0) return null;
        String t = titulos.isEmpty() ? "" : titulos.remove(0);
        return monta(t, quantos(n, "slide"), titulos.isEmpty() ? "" : "Slides: " + String.join("; ", titulos));
    }

    private static JSONObject planilha(ZipFile z) throws IOException, JSONException {
        List<String> abas = todos("<sheet [^>]*?name=\"([^\"]*)\"", parte(z, "xl/workbook.xml"));
        List<String> textos = new ArrayList<>();
        Matcher si = Pattern.compile("<si>(.*?)</si>", Pattern.DOTALL).matcher(parte(z, "xl/sharedStrings.xml"));
        while (si.find() && textos.size() < 5000) textos.add(String.join("", todos("<t[^>]*>([^<]*)</t>", si.group(1))));
        String linha = um("(?s)<row [^>]*>(.*?)</row>", parte(z, "xl/worksheets/sheet1.xml"));
        List<String> colunas = new ArrayList<>();
        Matcher c = Pattern.compile("<c [^>]*t=\"s\"[^>]*><v>(\\d+)</v>").matcher(linha);
        while (c.find() && colunas.size() < 12) {
            int i = Integer.parseInt(c.group(1));
            if (i < textos.size() && !textos.get(i).trim().isEmpty()) colunas.add(textos.get(i).trim());
        }
        return monta(String.join(", ", abas), quantos(abas.size(), "planilha"), colunas.isEmpty() ? "" : "Colunas: " + String.join("; ", colunas));
    }

    /** Prévia a partir do texto de um PDF ou do texto lido em uma foto. */
    public static JSONObject texto(String t, String info) throws JSONException {
        List<String> p = new ArrayList<>();
        for (String l : t.split("\\r?\\n")) if (l.trim().length() > 1) p.add(l.trim().replaceAll("\\s+", " "));
        return de(p, info);
    }

    private static JSONObject de(List<String> p, String info) throws JSONException {
        String titulo = p.isEmpty() ? "" : p.remove(0);
        StringBuilder s = new StringBuilder();
        for (String x : p) {
            if (s.length() > 260) break;
            s.append(s.length() > 0 ? " " : "").append(x);
        }
        return monta(titulo, info, s.toString());
    }

    private static JSONObject monta(String titulo, String info, String texto) throws JSONException {
        if (titulo.isEmpty() && texto.isEmpty()) return new JSONObject().put("titulo", "").put("info", info).put("texto", "");
        return new JSONObject().put("titulo", corta(titulo, 110)).put("info", info).put("texto", corta(texto, 300));
    }

    private static String corta(String s, int n) {
        if (s.length() <= n) return s;
        int p = s.lastIndexOf(' ', n);
        return s.substring(0, p > n / 2 ? p : n) + "…";
    }

    public static String quantos(int n, String nome) {
        return n + " " + nome + (n == 1 ? "" : "s");
    }

    private static List<String> paragrafos(String xml, String ns) {
        List<String> r = new ArrayList<>();
        Matcher p = Pattern.compile("<" + ns + ":p[ >].*?</" + ns + ":p>", Pattern.DOTALL).matcher(xml);
        Pattern t = Pattern.compile("<" + ns + ":t(?: [^>]*)?>([^<]*)</" + ns + ":t>");
        while (p.find() && r.size() < 40) {
            StringBuilder s = new StringBuilder();
            Matcher m = t.matcher(p.group());
            while (m.find()) s.append(solta(m.group(1)));
            String x = s.toString().trim().replaceAll("\\s+", " ");
            if (!x.isEmpty()) r.add(x);
        }
        return r;
    }

    private static List<String> todos(String padrao, String s) {
        List<String> r = new ArrayList<>();
        Matcher m = Pattern.compile(padrao, Pattern.DOTALL).matcher(s);
        while (m.find()) r.add(solta(m.group(1)));
        return r;
    }

    private static String um(String padrao, String s) {
        Matcher m = Pattern.compile(padrao).matcher(s);
        return m.find() ? m.group(1) : "";
    }

    private static String solta(String s) {
        return s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&");
    }
}

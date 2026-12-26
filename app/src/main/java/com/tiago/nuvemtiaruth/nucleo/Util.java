package com.tiago.nuvemtiaruth.nucleo;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Funções pequenas usadas nos dois modos. Sem nada do Android, para poder testar no computador. */
public final class Util {
    private Util() {}

    public static final SecureRandom SORTE = new SecureRandom();
    /** Tipos de arquivo: são também os nomes das pastas no cartão. */
    public static final List<String> TIPOS = Arrays.asList("Fotos", "Vídeos", "PDF", "Word", "PowerPoint", "Excel", "Áudios", "Outros");
    /** Estilos: a subpasta dentro do tipo. */
    public static final List<String> ESTILOS = Arrays.asList("Mensagens", "Propaganda", "Pessoas", "Documentos e recibos", "Fotos de câmera", "Outras fotos", "Longos", "Curtos", "");
    private static final String[] MESES = {"janeiro", "fevereiro", "março", "abril", "maio", "junho", "julho", "agosto", "setembro", "outubro", "novembro", "dezembro"};
    private static final Pattern DATA = Pattern.compile("(?<!\\d)(20[0-4]\\d)-?(0[1-9]|1[0-2])-?(0[1-9]|[12]\\d|3[01])(?!\\d)");

    public static String extensao(String nome) {
        int p = nome.lastIndexOf('.');
        return p < 0 ? "" : nome.substring(p + 1).toLowerCase(Locale.ROOT);
    }

    public static String tipo(String nome) {
        switch (extensao(nome)) {
            case "jpg": case "jpeg": case "png": case "webp": case "gif": case "heic": case "heif": case "bmp": case "dng": return "Fotos";
            case "mp4": case "3gp": case "mkv": case "mov": case "webm": case "avi": case "m4v": return "Vídeos";
            case "pdf": return "PDF";
            case "doc": case "docx": case "odt": case "rtf": return "Word";
            case "ppt": case "pptx": case "pps": case "ppsx": case "odp": return "PowerPoint";
            case "xls": case "xlsx": case "xlsm": case "ods": case "csv": return "Excel";
            case "mp3": case "ogg": case "opus": case "m4a": case "aac": case "wav": case "amr": case "flac": return "Áudios";
            default: return "Outros";
        }
    }

    /** Mês do arquivo: a data escrita no nome (câmera e WhatsApp põem) ou, sem ela, a última modificação. */
    public static String mes(String nome, long ms) {
        Matcher m = DATA.matcher(nome);
        if (m.find()) return m.group(1) + "-" + m.group(2);
        Calendar c = new GregorianCalendar();
        c.setTimeInMillis(ms);
        return String.format(Locale.ROOT, "%04d-%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1);
    }

    /** "2026-12" vira a pasta "2026-12 dezembro": o número na frente mantém a ordem no gerenciador de arquivos. */
    public static String pastaMes(String mes) {
        return mes + " " + MESES[Integer.parseInt(mes.substring(5, 7)) - 1];
    }

    /** Nome seguro para o cartão (exFAT/FAT32) e que nunca sai da pasta. */
    public static String nomeSeguro(String nome) {
        String s = nome == null ? "" : nome.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        while (s.startsWith(".")) s = s.substring(1);
        while (s.endsWith(".") || s.endsWith(" ")) s = s.substring(0, s.length() - 1);
        if (s.isEmpty()) s = "arquivo";
        String ext = extensao(s);
        String fim = ext.isEmpty() || ext.length() > 10 ? "" : "." + s.substring(s.lastIndexOf('.') + 1);
        String base = s.substring(0, s.length() - fim.length());
        while ((base + fim).getBytes(StandardCharsets.UTF_8).length > 180) base = base.substring(0, base.offsetByCodePoints(base.length(), -1));
        return base + fim;
    }

    public static String hex(byte[] b) {
        StringBuilder s = new StringBuilder(b.length * 2);
        for (byte x : b) s.append(Character.forDigit((x >> 4) & 15, 16)).append(Character.forDigit(x & 15, 16));
        return s.toString();
    }

    public static MessageDigest sha() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String sha(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            return sha(in);
        }
    }

    public static String sha(InputStream in) throws IOException {
        MessageDigest d = sha();
        byte[] b = new byte[1 << 16];
        for (int n; (n = in.read(b)) > 0; ) d.update(b, 0, n);
        return hex(d.digest());
    }

    public static boolean ehSha(String s) {
        return s != null && s.matches("[0-9a-f]{64}");
    }

    public static String aleatorio(int bytes) {
        byte[] b = new byte[bytes];
        SORTE.nextBytes(b);
        return hex(b);
    }

    /** Compara sem revelar, pelo tempo, em que ponto os dois diferem. */
    public static boolean igual(String a, String b) {
        return a != null && b != null && MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    public static byte[] tudo(InputStream in, int max) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        for (int n; (n = in.read(b)) > 0; ) {
            if (o.size() + n > max) throw new IOException("grande demais");
            o.write(b, 0, n);
        }
        return o.toByteArray();
    }

    public static void copia(InputStream in, OutputStream out) throws IOException {
        byte[] b = new byte[1 << 16];
        for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
    }
}

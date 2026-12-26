package com.tiago.nuvemtiaruth.nucleo;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Decide o estilo e o assunto de uma foto a partir de pistas: o texto lido nela, quantos rostos há
 * e os elementos reconhecidos. São regras simples, que só SUGEREM; quem decide é a tia Ruth.
 */
public final class Classifica {
    private Classifica() {}

    private static final Pattern SAUDACAO = Pattern.compile("\\b(bom dia|boa tarde|boa noite|boa semana|bom final de semana|bom fim de semana|feliz (dia|natal|ano|pascoa|aniversario|domingo|sabado|segunda|terca|quarta|quinta|sexta)|deus (te |lhe |vos )?abencoe|abencoad[oa]|gratidao|otima semana|otimo dia|amem|bencaos)\\b");
    private static final Pattern PRECO = Pattern.compile("r\\$ ?\\d|\\b\\d+ ?% ?(off|de desconto)\\b");
    private static final Pattern VENDA = Pattern.compile("\\b(promocao|oferta|ofertas|compre|desconto|aproveite|imperdivel|frete|parcele|delivery|encomendas?|pedidos?|liquidacao|vendo|vende-se|aluga-se|cupom|whatsapp|ligue|achadinhos?|menor preco|mercado livre|shopee|amazon|magalu|magazine luiza|aliexpress|shein|casas bahia)\\b");
    private static final Pattern PROMO = Pattern.compile("\\b(ofertas?|promocao|promocoes|desconto|descontos|cupom|cupons|frete gratis|achadinhos?|imperdivel|menor preco)\\b");
    private static final Pattern PAPEL = Pattern.compile("\\b(recibo|nota fiscal|cpf|cnpj|comprovante|pagamento|boleto|vencimento|valor total|declaracao|certificado|requerimento|assinatura|data de nascimento|protocolo|autenticacao|pix)\\b");

    private static String limpo(String s) {
        return Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private static int conta(Pattern p, String s) {
        java.util.regex.Matcher m = p.matcher(s);
        int n = 0;
        while (m.find()) n++;
        return n;
    }

    /**
     * O que dá para decidir só com o texto e o desenho da imagem. Vazio = ainda não sei.
     * "canal" = veio do WhatsApp ou do Telegram; foto da câmera dela nunca vira promoção por ter um objeto só.
     */
    public static String peloTexto(String texto, boolean produto, boolean canal) {
        String t = limpo(texto);
        int letras = t.replaceAll("[^a-z0-9]", "").length();
        int papel = conta(PAPEL, t), venda = conta(VENDA, t) + 2 * conta(PRECO, t);
        // na dúvida entre propaganda e documento, vale o mais seguro: documento
        if (papel >= 2 || papel == 1 && letras > 60) return "Documentos e recibos";
        if (SAUDACAO.matcher(t).find() && letras < 400) return "Mensagens";
        if (venda >= 3) return "Propaganda";
        if (letras > 350) return "Documentos e recibos";
        if (canal && letras < 200 && (produto || PROMO.matcher(t).find())) return "Propaganda";
        return "";
    }

    /**
     * Foto tirada por ela. Vale a pasta da câmera ou a marca da câmera dentro do arquivo. O WhatsApp apaga essa marca,
     * então, no que ela mandou por lá, vale a proporção de foto de celular (3:4 ou 9:16): print e montagem não têm.
     */
    public static boolean deCamera(String origem, boolean marca, int largura, int altura) {
        if (origem.equals("Câmera") || marca) return true;
        if (!origem.equals("WhatsApp, enviada") || Math.max(largura, altura) < 1000) return false;
        double p = Math.max(largura, altura) / (double) Math.min(largura, altura);
        return Math.abs(p - 4 / 3.) < .02 || Math.abs(p - 16 / 9.) < .02;
    }

    public static String estilo(String texto, boolean produto, boolean canal, int rostos, Map<String, Float> elementos) {
        String e = peloTexto(texto, produto, canal);
        if (!e.isEmpty()) return e;
        if (tem(elementos, "Receipt", .7f)) return "Documentos e recibos";
        if (rostos > 0) return "Pessoas";
        return "Outras fotos";
    }

    private static final int LISO = 38;

    /**
     * Foto de produto: um objeto só, sobre um fundo liso. Recebe a imagem reduzida (uns 64 × 64 pontos).
     * O fundo é a cor que domina a borda; um logotipo no canto ou uma frase embaixo não atrapalham.
     */
    public static boolean produto(int[] cores, int largura, int altura) {
        int borda = Math.max(1, Math.min(largura, altura) / 16), n = 0;
        int[][] canal = new int[3][256];
        for (int y = 0; y < altura; y++) for (int x = 0; x < largura; x++) {
            if (x >= borda && x < largura - borda && y >= borda && y < altura - borda) continue;
            int c = cores[y * largura + x];
            for (int k = 0; k < 3; k++) canal[k][c >> (16 - 8 * k) & 255]++;
            n++;
        }
        int[] fundo = new int[3];
        for (int k = 0; k < 3; k++) for (int soma = 0; (soma += canal[k][fundo[k]]) * 2 < n; ) fundo[k]++;
        // tela escura costuma ser captura ou foto à noite, não anúncio
        if (Math.max(fundo[0], Math.max(fundo[1], fundo[2])) < 60) return false;
        boolean[] objeto = new boolean[cores.length];
        int bordaLisa = 0, total = 0;
        for (int y = 0; y < altura; y++) for (int x = 0; x < largura; x++) {
            int i = y * largura + x, longe = 0;
            for (int k = 0; k < 3; k++) longe = Math.max(longe, Math.abs((cores[i] >> (16 - 8 * k) & 255) - fundo[k]));
            objeto[i] = longe > LISO;
            if (objeto[i]) total++;
            else if (x < borda || x >= largura - borda || y < borda || y >= altura - borda) bordaLisa++;
        }
        if (bordaLisa < .88 * n || total < .06 * cores.length || total > .8 * cores.length) return false;
        // o maior pedaço ligado tem de ser quase tudo o que não é fundo: é o "um objeto só"
        int maior = 0;
        int[] fila = new int[cores.length];
        for (int i = 0; i < cores.length; i++) {
            if (!objeto[i]) continue;
            int fim = 0;
            fila[fim++] = i;
            objeto[i] = false;
            for (int j = 0; j < fim; j++) {
                int x = fila[j] % largura, y = fila[j] / largura;
                for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                    int a = x + dx, b = y + dy;
                    if (a < 0 || b < 0 || a >= largura || b >= altura || !objeto[b * largura + a]) continue;
                    objeto[b * largura + a] = false;
                    fila[fim++] = b * largura + a;
                }
            }
            maior = Math.max(maior, fim);
        }
        return maior >= .6 * total && maior >= .05 * cores.length;
    }

    private static final String[][] ASSUNTOS = {
            {"Praia", "Beach", "Surfboard", "Swimwear"},
            {"Aula", "Whiteboard", "Blackboard", "School", "Desk"},
            {"Festas", "Party", "Cake", "Balloon", "Event", "Christmas"},
            {"Animais", "Dog", "Cat", "Bird", "Pet", "Horse", "Aquarium"},
            {"Comida", "Food", "Lunch", "Fruit", "Cuisine", "Pizza", "Fast food"},
            {"Plantas", "Flower", "Garden", "Petal", "Plant", "Flowerpot"},
            {"Passeios", "Mountain", "Lake", "River", "Waterfall", "Park", "Museum", "Church", "Ruins"},
    };

    public static String assunto(String estilo, int rostos, Map<String, Float> elementos) {
        if (estilo.equals("Mensagens") || estilo.equals("Propaganda") || estilo.equals("Documentos e recibos")) return "";
        String melhor = "";
        float nota = .65f;
        for (String[] a : ASSUNTOS) for (int i = 1; i < a.length; i++) {
            Float v = elementos.get(a[i]);
            if (v != null && v > nota) {
                nota = v;
                melhor = a[0];
            }
        }
        return melhor.isEmpty() && rostos > 0 ? "Pessoas" : melhor;
    }

    private static boolean tem(Map<String, Float> e, String k, float min) {
        Float v = e.get(k);
        return v != null && v >= min;
    }
}

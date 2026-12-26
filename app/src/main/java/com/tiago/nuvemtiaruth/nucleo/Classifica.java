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
    private static final Pattern VENDA = Pattern.compile("\\b(promocao|oferta|ofertas|compre|desconto|aproveite|imperdivel|frete|parcele|delivery|encomendas?|pedidos?|liquidacao|vendo|vende-se|aluga-se|cupom|whatsapp|ligue)\\b");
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

    public static String estilo(String texto, int rostos, Map<String, Float> elementos) {
        String t = limpo(texto);
        int letras = t.replaceAll("[^a-z0-9]", "").length();
        int papel = conta(PAPEL, t), venda = conta(VENDA, t) + 2 * conta(PRECO, t);
        // na dúvida entre propaganda e documento, vale o mais seguro: documento
        if (papel >= 2 || papel == 1 && letras > 60 || tem(elementos, "Receipt", .7f)) return "Documentos e recibos";
        if (SAUDACAO.matcher(t).find() && letras < 400) return "Mensagens";
        if (venda >= 3) return "Propaganda";
        if (letras > 350) return "Documentos e recibos";
        if (rostos > 0) return "Pessoas";
        return "Outras fotos";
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

package com.tiago.nuvemtiaruth.nucleo;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class RegrasTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private static String estilo(String texto, int rostos) {
        return Classifica.estilo(texto, false, true, rostos, Collections.emptyMap());
    }

    @Test public void estilos() {
        assertEquals("Mensagens", estilo("BOM DIA!\nQue Deus abençoe sua semana", 0));
        assertEquals("Mensagens", estilo("Feliz Natal para toda a família", 3));
        assertEquals("Propaganda", estilo("SUPER PROMOÇÃO bolo de pote R$ 12,90 peça já no WhatsApp", 0));
        assertEquals("Documentos e recibos", estilo("Recibo\nRecebi de Maria o valor de R$ 200,00\nCPF 000", 0));
        // na dúvida, documento
        assertEquals("Documentos e recibos", estilo("Nota fiscal CNPJ 00 promoção desconto R$ 10 oferta frete", 0));
        assertEquals("Pessoas", estilo("", 2));
        assertEquals("Outras fotos", estilo("praia de Guarapari", 0));
    }

    private static int[] quadro(int fundo, int ruido) {
        java.util.Random r = new java.util.Random(7);
        int[] c = new int[64 * 64];
        for (int i = 0; i < c.length; i++) {
            c[i] = 0;
            for (int k = 0; k < 3; k++) c[i] |= Math.max(0, Math.min(255, (fundo >> 8 * k & 255) + (ruido == 0 ? 0 : r.nextInt(2 * ruido) - ruido))) << 8 * k;
        }
        return c;
    }

    private static int[] pinta(int[] c, int cor, int x0, int y0, int x1, int y1) {
        for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) c[y * 64 + x] = cor;
        return c;
    }

    private static boolean produto(int[] c) {
        return Classifica.produto(c, 64, 64);
    }

    @Test public void fotoDeProduto() {
        int preto = 0x202020;
        // objeto no centro, logotipo no canto e nome do canal embaixo
        assertTrue(produto(pinta(pinta(pinta(quadro(0xffdd00, 6), preto, 10, 14, 54, 48), 0xffffff, 50, 2, 60, 9), 0xffff90, 20, 53, 44, 56)));
        assertTrue(produto(pinta(quadro(0xffffff, 0), preto, 20, 10, 44, 54)));
        assertFalse("fundo cheio de coisas", produto(pinta(quadro(0x808080, 110), preto, 10, 14, 54, 48)));
        assertFalse("nada na foto", produto(quadro(0xffdd00, 6)));
        assertFalse("vários objetos", produto(pinta(pinta(pinta(quadro(0xffffff, 0), preto, 8, 8, 24, 24), preto, 40, 8, 56, 24), preto, 24, 40, 40, 56)));
        assertFalse("captura escura", produto(pinta(quadro(0x101010, 0), 0xffffff, 10, 14, 54, 48)));
        int[] ceu = quadro(0x60a0ff, 0);
        assertFalse("paisagem", produto(pinta(ceu, 0x2f7d32, 0, 38, 64, 64)));
        // a origem decide: a mesma imagem tirada pela câmera não é promoção
        assertEquals("Propaganda", Classifica.estilo("Lipe OFERTAS", true, true, 0, Collections.emptyMap()));
        assertEquals("Propaganda", Classifica.estilo("", true, true, 0, Collections.emptyMap()));
        assertEquals("Outras fotos", Classifica.estilo("", true, false, 0, Collections.emptyMap()));
        assertEquals("Mensagens", Classifica.estilo("Bom dia!", true, true, 0, Collections.emptyMap()));
        assertEquals("Documentos e recibos", Classifica.estilo("Comprovante de pagamento pix", true, true, 0, Collections.emptyMap()));
    }

    @Test public void fotoDeCamera() {
        assertTrue(Classifica.deCamera("Câmera", false, 100, 100));
        assertTrue("mandada como documento guarda a marca", Classifica.deCamera("WhatsApp", true, 3000, 4000));
        assertTrue(Classifica.deCamera("WhatsApp, enviada", false, 1200, 1600));
        assertFalse("print", Classifica.deCamera("WhatsApp, enviada", false, 720, 1600));
        assertFalse("montagem quadrada", Classifica.deCamera("WhatsApp, enviada", false, 1080, 1080));
        assertFalse("recebida", Classifica.deCamera("WhatsApp", false, 1200, 1600));
        assertEquals("Print da tela", Achados.origem(new File("/a/DCIM/Screenshots/x.jpg"), "Câmera"));
        assertEquals("WhatsApp, enviada", Achados.origem(new File("/a/WhatsApp/Media/WhatsApp Images/Sent/x.jpg"), "WhatsApp"));
    }

    @Test public void assuntos() {
        Map<String, Float> e = new HashMap<>();
        e.put("Beach", .9f);
        e.put("Dog", .7f);
        assertEquals("Praia", Classifica.assunto("Pessoas", 2, e));
        assertEquals("", Classifica.assunto("Propaganda", 0, e));
        assertEquals("Pessoas", Classifica.assunto("Pessoas", 2, Collections.emptyMap()));
    }

    @Test public void mesENomes() {
        assertEquals("2026-12", Util.mes("IMG-20261205-WA0003.jpg", 0));
        assertEquals("2025-03", Util.mes("Screenshot_2025-03-14.png", 0));
        assertEquals("2023-11", Util.mes("5531999990000.jpg", 1700000000000L));
        assertEquals("a_b.pdf", Util.nomeSeguro("a/b.pdf"));
        assertEquals("arquivo", Util.nomeSeguro("..."));
        assertTrue(Util.nomeSeguro("ç".repeat(400) + ".pdf").getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 180);
    }

    @Test public void convite() {
        Convite c = new Convite("192.168.0.12", 8443, "a".repeat(64), "b".repeat(32));
        assertEquals(c.toString(), Convite.le(c.toString()).toString());
        assertNull(Convite.le("https://exemplo.com"));
        assertNull(Convite.le(null));
    }

    private File zip(String nome, String... partes) throws Exception {
        File f = new File(tmp.getRoot(), nome);
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(f))) {
            for (int i = 0; i < partes.length; i += 2) {
                z.putNextEntry(new ZipEntry(partes[i]));
                z.write(partes[i + 1].getBytes("UTF-8"));
            }
        }
        return f;
    }

    @Test public void previas() throws Exception {
        JSONObject w = Previa.office(zip("a.docx", "word/document.xml",
                "<w:p><w:r><w:t>Plano de </w:t></w:r><w:r><w:t xml:space=\"preserve\">aula &amp; prova</w:t></w:r></w:p><w:p><w:r><w:t>Objetivo: revisar.</w:t></w:r></w:p>", "docProps/app.xml", "<Pages>4</Pages>"));
        assertEquals("Plano de aula & prova", w.getString("titulo"));
        assertEquals("4 páginas", w.getString("info"));
        assertEquals("Objetivo: revisar.", w.getString("texto"));
        JSONObject p = Previa.office(zip("a.pptx", "ppt/slides/slide1.xml", "<a:p><a:r><a:t>Frações</a:t></a:r></a:p>", "ppt/slides/slide2.xml", "<a:p><a:r><a:t>Exemplos</a:t></a:r></a:p>"));
        assertEquals("Frações|2 slides|Slides: Exemplos", p.getString("titulo") + "|" + p.getString("info") + "|" + p.getString("texto"));
        JSONObject x = Previa.office(zip("a.xlsx", "xl/workbook.xml", "<sheet name=\"Notas 7A\" sheetId=\"1\"/>", "xl/sharedStrings.xml", "<si><t>Aluno</t></si><si><t>Nota</t></si>",
                "xl/worksheets/sheet1.xml", "<row r=\"1\"><c r=\"A1\" t=\"s\"><v>0</v></c><c r=\"B1\" t=\"s\"><v>1</v></c></row>"));
        assertEquals("Notas 7A|1 planilha|Colunas: Aluno; Nota", x.getString("titulo") + "|" + x.getString("info") + "|" + x.getString("texto"));
        assertNull(Previa.office(zip("quebrado.docx").renameTo(new File(tmp.getRoot(), "q.docx")) ? tmp.newFile("lixo.docx") : null));
    }
}

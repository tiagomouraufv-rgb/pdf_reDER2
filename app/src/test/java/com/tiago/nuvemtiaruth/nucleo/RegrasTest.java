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
        return Classifica.estilo(texto, rostos, Collections.emptyMap());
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

package com.tiago.nuvemtiaruth.nucleo;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class AchadosTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();
    private File whats, diario;
    private List<Achados.Raiz> raizes;
    private Achados a;
    private final long agora = System.currentTimeMillis();

    @Before public void prepara() throws Exception {
        whats = tmp.newFolder("whats");
        diario = new File(tmp.getRoot(), "a.jsonl");
        raizes = Arrays.asList(new Achados.Raiz(whats, "WhatsApp"));
        a = new Achados(new Diario(diario));
    }

    private File poe(String onde, String texto, long idade) throws Exception {
        File f = new File(whats, onde);
        f.getParentFile().mkdirs();
        Files.write(f.toPath(), texto.getBytes());
        f.setLastModified(agora - idade);
        return f;
    }

    @Test public void separaELembra() throws Exception {
        File um = poe("Images/IMG-1.jpg", "igual", 90000);
        File dois = poe("Images/IMG-2.jpg", "igual", 80000);
        poe("Video/Sent/x.mp4", "meu", 90000);
        poe("Documents/Sent/x.pdf", "meu", 90000);
        poe("Images/.nomedia", "x", 90000);
        poe("Images/chegando.jpg", "novo", 1000);
        poe("Voice Notes/a.opus", "voz", 90000);
        poe("Documents/Prova.pdf", "pdf", 90000);
        a.procura(raizes, false, agora);
        assertEquals(3, a.novos());
        a.muda(Achados.id(um), "visto", true, "estilo", "Outras fotos");
        assertTrue("regra antiga: olha de novo", Achados.faltaOlhar(a.pega(Achados.id(um))));
        a.muda(Achados.id(um), "regra", Achados.REGRA);
        assertFalse(Achados.faltaOlhar(a.pega(Achados.id(um))));
        assertEquals(1, a.grupos(false).get("Separando").size());
        a.comparaIguais(Collections.emptyList());
        assertEquals(1, a.grupos(false).get("Repetidas").size());
        assertEquals("Igual a IMG-1.jpg", a.motivo(Achados.id(dois)));
        a.decide(Arrays.asList(Achados.id(um)), "deixar", false);
        assertEquals(0, a.apaga(Arrays.asList(Achados.id(dois))));
        assertFalse(dois.exists());
        assertTrue(um.exists());
        // fecha e abre: não pergunta de novo, mas "verificar tudo" mostra
        a = new Achados(new Diario(diario));
        a.procura(raizes, false, agora);
        assertEquals(1, a.novos());
        assertEquals(1, a.grupos(true).get("Outras fotos").size());
        // já está na nuvem
        a.comparaIguais(Arrays.asList(new JSONObject().put("tam", 5).put("sha", Util.sha(um))));
        assertEquals("Já está na nuvem", a.motivo(Achados.id(um)));
    }

    @Test public void soTiraDepoisDeConfirmado() throws Exception {
        File f = poe("Images/IMG-1.jpg", "conteudo", 90000);
        String id = Achados.id(f);
        a.procura(raizes, false, agora);
        a.decide(Arrays.asList(id), "enviar", true);
        assertEquals(1, a.fila().size());
        assertTrue(f.exists());
        a.muda(id, "sha", Util.sha(f));
        // sha diferente do confirmado: não apaga
        a.guardado(id, "0");
        assertTrue(f.exists());
        a.decide(Arrays.asList(id), "enviar", true);
        // mudou depois do envio: não apaga
        poe("Images/IMG-1.jpg", "outra coisa", 70000);
        a.guardado(id, a.pega(id).getString("sha"));
        assertTrue(f.exists());
        a.procura(raizes, false, agora);
        assertEquals("mudou, então é novo", 1, a.novos());
        a.decide(Arrays.asList(id), "enviar", true);
        a.muda(id, "sha", Util.sha(f));
        a.guardado(id, Util.sha(f));
        assertFalse(f.exists());
        assertNull(a.pega(id));
    }

    @Test public void pastaForaDoArNaoEsqueceDecisoes() throws Exception {
        poe("Images/IMG-1.jpg", "x", 90000);
        a.procura(raizes, false, agora);
        assertTrue(whats.renameTo(new File(tmp.getRoot(), "longe")));
        a.procura(raizes, false, agora);
        assertEquals(1, a.todos().length);
    }
}

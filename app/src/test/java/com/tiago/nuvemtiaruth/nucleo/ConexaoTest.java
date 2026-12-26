package com.tiago.nuvemtiaruth.nucleo;

import static org.junit.Assert.*;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.nio.file.Files;
import java.security.KeyStore;
import java.util.Random;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.net.ssl.KeyManager;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;

/** Os dois lados de verdade, conversando por TLS dentro do computador. */
public class ConexaoTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();
    private Nuvem nuvem;
    private Servico servico;
    private Http porta, portaPc;
    private Identidade guarda, tia, estranho;

    static final class Identidade {
        final KeyManager[] chaves;
        final String digital;

        Identidade(File pasta, String nome) throws Exception {
            File f = new File(pasta, nome + ".p12");
            Process p = new ProcessBuilder(System.getProperty("java.home") + "/bin/keytool", "-genkeypair", "-alias", "a", "-keyalg", "EC", "-groupname", "secp256r1",
                    "-dname", "CN=" + nome, "-validity", "9000", "-storetype", "PKCS12", "-keystore", f.getPath(), "-storepass", "so-teste").redirectErrorStream(true).start();
            Util.tudo(p.getInputStream(), 1 << 20);
            assertEquals(0, p.waitFor());
            KeyStore k = KeyStore.getInstance("PKCS12");
            try (InputStream in = new FileInputStream(f)) {
                k.load(in, "so-teste".toCharArray());
            }
            KeyManagerFactory kf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            kf.init(k, "so-teste".toCharArray());
            chaves = kf.getKeyManagers();
            digital = Tls.digital(k.getCertificate("a"));
        }
    }

    @Before public void liga() throws Exception {
        guarda = new Identidade(tmp.getRoot(), "guarda");
        tia = new Identidade(tmp.getRoot(), "tia");
        estranho = new Identidade(tmp.getRoot(), "estranho");
        nuvem = new Nuvem(tmp.newFolder("cartao"));
        servico = new Servico(nuvem, new Diario(new File(tmp.getRoot(), "amigos.jsonl")), new Servico.Aparelho() {
            @Override public byte[] miniatura(File f, String tipo) { return new byte[]{1, 2, 3}; }
            @Override public byte[] pagina(String nome) { return nome.getBytes(); }
            @Override public void mudou(String frase) { }
            @Override public String nome() { return "S20 FE"; }
        });
        porta = new Http(Tls.servidor(guarda.chaves), 0, true, servico::app);
        portaPc = new Http(Tls.servidor(guarda.chaves), 0, false, servico::pc);
    }

    @After public void desliga() {
        porta.fecha();
        portaPc.fecha();
    }

    private Cliente cliente(Identidade i) throws Exception {
        return new Cliente("127.0.0.1", porta.numero(), guarda.digital, i.chaves);
    }

    private Cliente conectada() throws Exception {
        Cliente c = cliente(tia);
        c.pareia(servico.novoSegredo(), "Celular da tia");
        return c;
    }

    private File arquivo(String nome, int tam) throws Exception {
        File f = new File(tmp.newFolder(), nome);
        byte[] b = new byte[tam];
        new Random(tam).nextBytes(b);
        Files.write(f.toPath(), b);
        return f;
    }

    private static JSONObject dados(File f, String estilo) throws Exception {
        return new JSONObject().put("nome", f.getName()).put("tam", f.length()).put("sha", Util.sha(f)).put("ms", 1700000000000L).put("estilo", estilo)
                .put("origem", "WhatsApp").put("assunto", "").put("previa", new JSONObject().put("titulo", "Reunião — ção").put("info", "3 páginas").put("texto", "Olá"));
    }

    private static void recusa(int codigo, Chamada c) throws Exception {
        try {
            c.faz();
            fail("devia recusar");
        } catch (Cliente.Recusado r) {
            assertEquals(codigo, r.codigo);
        }
    }

    interface Chamada { void faz() throws Exception; }

    @Test public void desconhecidoNaoEntra() throws Exception {
        Cliente e = cliente(estranho);
        recusa(403, e::lista);
        recusa(403, e::estado);
        recusa(403, () -> e.pareia("0123", "x"));
        String s = servico.novoSegredo();
        cliente(tia).pareia(s, "Tia");
        recusa(403, () -> e.pareia(s, "de novo"));
        recusa(403, e::lista);
        assertEquals(0, cliente(tia).lista().length());
        servico.desconecta(tia.digital);
        recusa(403, () -> cliente(tia).lista());
    }

    @Test public void cincoErrosCancelamOConvite() throws Exception {
        String s = servico.novoSegredo();
        for (int i = 0; i < 5; i++) recusa(403, () -> cliente(estranho).pareia("errado", "x"));
        recusa(403, () -> cliente(tia).pareia(s, "Tia"));
    }

    @Test public void servidorImpostorERecusado() throws Exception {
        conectada();
        // outro aparelho na mesma rede, com outra chave
        Http falso = new Http(Tls.servidor(estranho.chaves), 0, true, p -> Http.Resposta.json(200, new JSONObject()));
        try {
            new Cliente("127.0.0.1", falso.numero(), guarda.digital, tia.chaves).estado();
            fail("aceitou um impostor");
        } catch (Cliente.Recusado r) {
            fail("chegou a conversar com o impostor");
        } catch (IOException certo) {
            assertTrue(certo.toString(), certo instanceof javax.net.ssl.SSLException);
        } finally {
            falso.fecha();
        }
    }

    @Test public void soTls13ComCertificado() throws Exception {
        SSLContext c = SSLContext.getInstance("TLS");
        c.init(tia.chaves, new javax.net.ssl.TrustManager[]{new SemConferir()}, null);
        try (SSLSocket s = (SSLSocket) c.getSocketFactory().createSocket(InetAddress.getLoopbackAddress(), porta.numero())) {
            s.setEnabledProtocols(new String[]{"TLSv1.2"});
            s.startHandshake();
            fail("aceitou TLS 1.2");
        } catch (IOException certo) { }
        c.init(null, new javax.net.ssl.TrustManager[]{new SemConferir()}, null);
        try (SSLSocket s = (SSLSocket) c.getSocketFactory().createSocket(InetAddress.getLoopbackAddress(), porta.numero())) {
            s.startHandshake();
            s.getOutputStream().write("GET /estado HTTP/1.1\r\n\r\n".getBytes());
            assertEquals("respondeu sem certificado", -1, s.getInputStream().read());
        } catch (IOException certo) { }
    }

    /** Só para o teste: um curioso que não confere nada. */
    static final class SemConferir extends javax.net.ssl.X509ExtendedTrustManager {
        public void checkClientTrusted(java.security.cert.X509Certificate[] c, String a) { }
        public void checkServerTrusted(java.security.cert.X509Certificate[] c, String a) { }
        public void checkClientTrusted(java.security.cert.X509Certificate[] c, String a, java.net.Socket s) { }
        public void checkServerTrusted(java.security.cert.X509Certificate[] c, String a, java.net.Socket s) { }
        public void checkClientTrusted(java.security.cert.X509Certificate[] c, String a, javax.net.ssl.SSLEngine s) { }
        public void checkServerTrusted(java.security.cert.X509Certificate[] c, String a, javax.net.ssl.SSLEngine s) { }
        public java.security.cert.X509Certificate[] getAcceptedIssuers() { return new java.security.cert.X509Certificate[0]; }
    }

    @Test public void guardaNaPastaCertaEDevolveIgual() throws Exception {
        Cliente c = conectada();
        File f = arquivo("IMG-20261205-WA0003.jpg", 300000);
        JSONObject o = c.envia(f, dados(f, "Mensagens"), null);
        File g = new File(nuvem.raiz, "Fotos/Mensagens/2026-12 dezembro/IMG-20261205-WA0003.jpg");
        assertTrue(g.isFile());
        assertEquals("Reunião — ção", c.lista().getJSONObject(0).getJSONObject("previa").getString("titulo"));
        ByteArrayOutputStream volta = new ByteArrayOutputStream();
        c.baixa(o.getString("id"), o.getString("sha"), volta, null);
        assertArrayEquals(Files.readAllBytes(f.toPath()), volta.toByteArray());
        assertArrayEquals(new byte[]{1, 2, 3}, c.miniatura(o.getString("id")));
        // o mesmo arquivo de novo não duplica
        assertEquals(o.getString("id"), c.envia(f, dados(f, "Mensagens"), null).getString("id"));
        assertEquals(1, c.lista().length());
        // mesmo nome, conteúdo diferente: ficam os dois
        File h = arquivo("IMG-20261205-WA0003.jpg", 1000);
        c.envia(h, dados(h, "Mensagens"), null);
        assertTrue(new File(g.getParentFile(), "IMG-20261205-WA0003 (2).jpg").isFile());
        // o índice sobrevive a desligar
        assertEquals(2, new Nuvem(nuvem.raiz).lista().length());
    }

    @Test public void continuaDeOndeParou() throws Exception {
        Cliente c = conectada();
        File f = arquivo("VID_20260301_101010.mp4", 6 << 20);
        JSONObject d = dados(f, "Longos");
        try {
            c.envia(f, d, (feito, total) -> feito < 3 << 20);
            fail();
        } catch (Cliente.Parado certo) { }
        long tem = 0;
        for (int i = 0; i < 50 && tem == 0; i++) {
            Thread.sleep(50);
            tem = c.situacao(d.getString("sha"), f.length()).getLong("tem");
        }
        assertTrue("guardou o pedaço: " + tem, tem > 1 << 20 && tem < f.length());
        long[] primeiro = {-1};
        for (int i = 0; ; i++) try {
            c.envia(f, d, (feito, total) -> {
                if (primeiro[0] < 0) primeiro[0] = feito;
                return true;
            });
            break;
        } catch (Cliente.Recusado r) { // o servidor ainda fechava o envio anterior
            if (i > 20) throw r;
            Thread.sleep(100);
        }
        assertTrue(primeiro[0] > 1 << 20);
        assertTrue(new File(nuvem.raiz, "Vídeos/Longos/2026-03 março/VID_20260301_101010.mp4").isFile());
    }

    @Test public void copiaEstragadaNaoEntra() throws Exception {
        Cliente c = conectada();
        File f = arquivo("a.pdf", 5000);
        JSONObject d = dados(f, "").put("sha", Util.sha(new ByteArrayInputStream(new byte[1])));
        recusa(422, () -> c.envia(f, d, null));
        assertEquals(0, c.lista().length());
        assertEquals(0, c.situacao(d.getString("sha"), 1).getLong("tem"));
    }

    @Test public void nomeMaldosoNaoSaiDaPasta() throws Exception {
        Cliente c = conectada();
        File f = arquivo("a.jpg", 10);
        JSONObject o = c.envia(f, dados(f, "../../fora").put("nome", "../../../etc/x.jpg"), null);
        assertTrue(o.getString("onde"), new File(nuvem.raiz, o.getString("onde")).getCanonicalPath().startsWith(new File(nuvem.raiz, "Fotos/Outras fotos").getCanonicalPath()));
        recusa(404, () -> c.miniatura("../../amigos"));
    }

    @Test public void lixeiraOrganizaEFaxina() throws Exception {
        Cliente c = conectada();
        File f = arquivo("foto.jpg", 2000);
        String id = c.envia(f, dados(f, "Propaganda"), null).getString("id");
        c.acao("organiza", id, "estilo", "Pessoas", "assunto", "Praia");
        assertTrue(new File(nuvem.raiz, "Fotos/Pessoas/2023-11 novembro/foto.jpg").isFile());
        c.acao("lixo", id);
        assertFalse(new File(nuvem.raiz, "Fotos/Pessoas/2023-11 novembro/foto.jpg").exists());
        c.acao("restaura", id);
        assertTrue(new File(nuvem.raiz, "Fotos/Pessoas/2023-11 novembro/foto.jpg").isFile());
        c.acao("lixo", id);
        nuvem.faxina(System.currentTimeMillis() + 29 * 24 * 3600000L);
        assertEquals(1, c.lista().length());
        nuvem.faxina(System.currentTimeMillis() + 31 * 24 * 3600000L);
        assertEquals(0, c.lista().length());
    }

    @Test public void diarioCortadoNaoPerdeOResto() throws Exception {
        File f = new File(tmp.getRoot(), "d.jsonl");
        Diario d = new Diario(f);
        d.poe(new JSONObject().put("id", "1"));
        Files.write(f.toPath(), "{\"id\":\"2\",\"no".getBytes(), java.nio.file.StandardOpenOption.APPEND);
        d = new Diario(f);
        d.poe(new JSONObject().put("id", "3"));
        d = new Diario(f);
        assertNotNull(d.pega("1"));
        assertNotNull(d.pega("3"));
        assertEquals(2, d.todos().length);
    }

    // ---------- computador ----------

    private String[] pc(String metodo, String caminho, String corpo, String cookie) throws Exception {
        try (SSLSocket s = (SSLSocket) Tls.cliente(null, guarda.digital).getSocketFactory().createSocket(InetAddress.getLoopbackAddress(), portaPc.numero())) {
            OutputStream o = s.getOutputStream();
            o.write((metodo + " " + caminho + " HTTP/1.1\r\nConnection: close\r\nContent-Length: " + corpo.length() + (cookie == null ? "" : "\r\nCookie: " + cookie) + "\r\n\r\n" + corpo).getBytes());
            o.flush();
            String r = new String(Util.tudo(s.getInputStream(), 1 << 24), "ISO-8859-1");
            int k = r.indexOf("\r\n\r\n");
            return new String[]{r.substring(9, 12), r.substring(0, k), r.substring(k + 4)};
        }
    }

    @Test public void computadorSoComCodigo() throws Exception {
        File f = arquivo("Prova.pdf", 7000);
        conectada().envia(f, dados(f, ""), null);
        assertEquals("200", pc("GET", "/", "", null)[0]);
        assertEquals("403", pc("GET", "/lista", "", null)[0]);
        assertEquals("403", pc("GET", "/tudo.zip", "", "s=abc")[0]);
        assertFalse(servico.pcAberto());
        String cod = servico.abrePc();
        assertEquals("403", pc("POST", "/entrar", "{\"codigo\":\"AAAAAAAA\"}", null)[0]);
        String[] r = pc("POST", "/entrar", "{\"codigo\":\"" + cod.substring(0, 4).toLowerCase() + "-" + cod.substring(4) + "\"}", null);
        assertEquals("200", r[0]);
        String cookie = r[1].replaceAll("(?s).*Set-Cookie: (s=[0-9a-f]+);.*", "$1");
        assertTrue(r[1].contains("Secure; HttpOnly; SameSite=Strict"));
        assertEquals("o código serve uma vez", "403", pc("POST", "/entrar", "{\"codigo\":\"" + cod + "\"}", null)[0]);
        JSONArray l = new JSONArray(pc("GET", "/lista", "", cookie)[2]);
        String id = l.getJSONObject(0).getString("id");
        assertEquals("só leitura", "404", pc("POST", "/lixo?id=" + id, "", cookie)[0]);
        assertArrayEquals(Files.readAllBytes(f.toPath()), pc("GET", "/arquivo?id=" + id, "", cookie)[2].getBytes("ISO-8859-1"));
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(pc("GET", "/tudo.zip?tipo=PDF", "", cookie)[2].getBytes("ISO-8859-1")))) {
            ZipEntry e = z.getNextEntry();
            assertEquals("PDF/2023-11 novembro/Prova.pdf", e.getName());
            assertEquals(Util.sha(f), Util.sha(z));
        }
        servico.fechaPc();
        assertEquals("403", pc("GET", "/lista", "", cookie)[0]);
    }
}

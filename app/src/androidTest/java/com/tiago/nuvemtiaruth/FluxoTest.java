package com.tiago.nuvemtiaruth;

import static org.junit.Assert.*;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.tiago.nuvemtiaruth.nucleo.Convite;
import com.tiago.nuvemtiaruth.nucleo.Util;

import androidx.test.uiautomator.By;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/** O caminho inteiro em um Android simulado: o mesmo aparelho faz os dois papéis, um depois do outro. */
@RunWith(AndroidJUnit4.class)
public class FluxoTest {
    private final Instrumentation in = InstrumentationRegistry.getInstrumentation();
    private final Context c = in.getTargetContext();
    private final File cartao = Environment.getExternalStorageDirectory();
    private final File whats = new File(cartao, "Android/media/com.whatsapp/WhatsApp/Media");
    private MainActivity tela;
    private int foto;

    private String sh(String s) throws Exception {
        try (ParcelFileDescriptor p = in.getUiAutomation().executeShellCommand(s); ParcelFileDescriptor.AutoCloseInputStream i = new ParcelFileDescriptor.AutoCloseInputStream(p)) {
            return new String(Util.tudo(i, 1 << 20));
        }
    }

    private String js(String s) throws Exception {
        ArrayBlockingQueue<String> r = new ArrayBlockingQueue<>(1);
        in.runOnMainSync(() -> tela.web.evaluateJavascript("String(" + s + ")", r::offer));
        String v = r.poll(20, TimeUnit.SECONDS);
        return v == null ? "" : new org.json.JSONTokener(v).nextValue().toString();
    }

    private void ve(String texto) throws Exception {
        for (int i = 0; i < 240; i++) {
            if (js("document.body.innerText").contains(texto)) return;
            Thread.sleep(250);
        }
        captura("faltou");
        fail("não apareceu \"" + texto + "\". Tela: " + js("document.body.innerText"));
    }

    private void toca(String texto) throws Exception {
        ve(texto);
        for (int i = 0; i < 80; i++) {
            if (js("(()=>{const b=[...document.querySelectorAll('button:not([disabled])')].filter(x=>x.innerText.includes(" + JSONObject.quote(texto) + ")).pop();if(!b)return 'nao';b.click();return 'sim'})()").equals("sim")) {
                Thread.sleep(400);
                return;
            }
            Thread.sleep(250);
        }
        fail("sem botão \"" + texto + "\"");
    }

    private void captura(String nome) throws Exception {
        Thread.sleep(700);
        Bitmap b = in.getUiAutomation().takeScreenshot();
        File d = new File(cartao, "Download/Nuvem da Tia Ruth/telas");
        d.mkdirs();
        try (FileOutputStream o = new FileOutputStream(new File(d, String.format("%02d-%s.png", ++foto, nome)))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    private void abre() {
        tela = (MainActivity) in.startActivitySync(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
    }

    private File imagem(String onde, int fundo, String... linhas) throws Exception {
        Bitmap b = Bitmap.createBitmap(900, 900, Bitmap.Config.ARGB_8888);
        Canvas k = new Canvas(b);
        k.drawColor(fundo);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.BLACK);
        p.setTextSize(64);
        for (int i = 0; i < linhas.length; i++) k.drawText(linhas[i], 60, 180 + 110 * i, p);
        File f = new File(whats, onde);
        assertTrue(f.getParent(), f.getParentFile().isDirectory() || f.getParentFile().mkdirs());
        try (FileOutputStream o = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.JPEG, 90, o);
        }
        return velho(f);
    }

    private File produto(File f) throws Exception {
        f.getParentFile().mkdirs();
        Bitmap b = Bitmap.createBitmap(900, 900, Bitmap.Config.ARGB_8888);
        Canvas k = new Canvas(b);
        k.drawColor(Color.rgb(255, 80, 20));
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.rgb(30, 30, 30));
        k.drawRoundRect(200, 150, 640, 700, 60, 60, p);
        p.setColor(Color.WHITE);
        k.drawRect(780, 40, 860, 120, p);
        p.setColor(f.getPath().hashCode() | 0xFF000000); // um ponto diferente em cada uma, para não serem repetidas
        k.drawRect(300, 300, 330, 330, p);
        try (FileOutputStream o = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.JPEG, 90, o);
        }
        return velho(f);
    }

    private File velho(File f) {
        f.setLastModified(System.currentTimeMillis() - 120000);
        return f;
    }

    @Test public void daContaDoRecado() throws Exception {
        sh("appops set " + c.getPackageName() + " MANAGE_EXTERNAL_STORAGE allow");
        sh("dumpsys deviceidle whitelist +" + c.getPackageName());
        if (android.os.Build.VERSION.SDK_INT >= 33) sh("pm grant " + c.getPackageName() + " android.permission.POST_NOTIFICATIONS");
        assertTrue(Central.temAcesso());

        File bomDia = imagem("WhatsApp Images/IMG-20261220-WA0001.jpg", Color.YELLOW, "Bom dia!", "Que Deus abençoe", "a sua semana");
        File oferta = imagem("WhatsApp Images/IMG-20261220-WA0002.jpg", Color.WHITE, "SUPER PROMOÇÃO", "Oferta R$ 12,90", "Compre já", "Frete grátis");
        File recibo = imagem("WhatsApp Images/IMG-20261221-WA0003.jpg", Color.WHITE, "RECIBO", "CPF 000.000.000-00", "Valor total R$ 48,00", "Pagamento em dinheiro");
        File repetida = imagem("WhatsApp Images/IMG-20261222-WA0004.jpg", Color.WHITE, "RECIBO", "CPF 000.000.000-00", "Valor total R$ 48,00", "Pagamento em dinheiro");
        repetida.setLastModified(System.currentTimeMillis() - 60000);
        // anúncio de canal: um objeto no fundo liso, quase sem texto; e a mesma imagem como se fosse da câmera
        File produto = produto(new File(whats, "WhatsApp Images/IMG-20261221-WA0046.jpg"));
        File telegram = produto(new File(cartao, "Pictures/Telegram/photo_5.jpg"));
        telegram.setLastModified(System.currentTimeMillis() - 90000);
        File daCamera = produto(new File(cartao, "DCIM/Camera/20261221_101010.jpg"));
        File pdf = new File(whats, "WhatsApp Documents/Reunião de pais.pdf");
        pdf.getParentFile().mkdirs();
        PdfDocument d = new PdfDocument();
        PdfDocument.Page g = d.startPage(new PdfDocument.PageInfo.Builder(595, 842, 1).create());
        Paint t = new Paint();
        t.setTextSize(24);
        g.getCanvas().drawText("Convite para as famílias", 60, 100, t);
        g.getCanvas().drawText("A reunião será no dia 18, às 19 horas.", 60, 150, t);
        d.finishPage(g);
        try (FileOutputStream o = new FileOutputStream(pdf)) {
            d.writeTo(o);
        }
        velho(pdf);

        // ----- o celular que guarda -----
        abre();
        ve("Qual é este celular?");
        captura("primeira-tela");
        toca("É o que vai guardar");
        toca("Sim, é este");
        ve("Onde guardar?");
        captura("onde-guardar");
        toca("No próprio celular");
        ve("Nuvem ligada");
        captura("nuvem-ligada");
        toca("Conectar um celular");
        ve("Vale por 10 minutos");
        captura("codigo");
        assertTrue(ServidorService.servico.conviteAberto());
        String convite = new Convite(Central.meuIp(), Central.PORTA, Chave.digital(), ServidorService.servico.novoSegredo()).toString();
        toca("Voltar");
        toca("Ver no computador");
        ve("https://");
        captura("computador");
        toca("Terminei");
        convite = new Convite(Central.meuIp(), Central.PORTA, Chave.digital(), ServidorService.servico.novoSegredo()).toString();

        // ----- o celular da tia -----
        Central.ajustes(c).edit().putString("modo", "usa").commit();
        abre();
        ve("Juntar os dois celulares");
        captura("juntar");
        js("leu(" + JSONObject.quote(convite) + ")");
        ve("Oi, tia Ruth!");
        ve("arquivos novos");
        for (int i = 0; i < 240 && (Central.achados(c).novos() < 8 || Analisador.total > 0); i++) Thread.sleep(500);
        captura("inicio");
        toca("Ver o que chegou");
        ve("Repetidas");
        for (JSONObject o : Central.achados(c).todos()) Log.i("FluxoTest", o.toString());
        captura("grupos");
        for (JSONObject o : Central.achados(c).todos()) {
            String n = o.getString("onde");
            if (n.equals(produto.getPath()) || n.equals(telegram.getPath())) assertEquals(n, "Propaganda", o.getString("estilo"));
            if (n.equals(telegram.getPath())) assertEquals("Telegram", o.getString("origem"));
            if (n.equals(daCamera.getPath())) assertEquals(n, "Fotos de câmera", o.getString("estilo"));
        }
        ve("Bom dia e mensagens");
        ve("Promoções e propaganda");
        ve("Fotos de documentos");
        ve("Fotos de câmera");

        // propaganda: apagar de vez, sem ir para a nuvem
        toca("Promoções e propaganda");
        captura("propaganda");
        toca("Apagar");
        captura("apagar");
        toca("Apagar para sempre");
        ve("O que chegou");
        assertFalse(oferta.exists());
        assertFalse(produto.exists());
        assertFalse(telegram.exists());
        assertTrue(daCamera.exists());

        // bom dia: deixar no celular
        toca("Bom dia e mensagens");
        toca("Ver um por um");
        captura("um-por-um");
        toca("Deixar");
        ve("O que chegou");
        assertTrue(bomDia.exists());

        // o resto: guardar e tirar do celular
        js("inicio()||desenha()");
        toca("Guardar tudo");
        toca("Guardar tudo");
        toca("Tirar do celular");
        for (int i = 0; i < 120 && (!Central.achados(c).fila().isEmpty() || Enviador.trabalhando()); i++) Thread.sleep(500);
        assertEquals("fila vazia; erro: " + Enviador.erro, 0, Central.achados(c).fila().size());
        File nuvem = new File(cartao, "Nuvem da Tia Ruth");
        assertTrue(new File(nuvem, "Fotos/Documentos e recibos/2026-12 dezembro/IMG-20261221-WA0003.jpg").isFile());
        assertFalse("propaganda não foi para a nuvem", new File(nuvem, "Fotos/Propaganda").exists());
        assertTrue(new File(nuvem, "PDF/" + Util.pastaMes(Util.mes(pdf.getName(), System.currentTimeMillis())) + "/Reunião de pais.pdf").isFile());
        assertTrue(new File(nuvem, "Fotos/Fotos de câmera/2026-12 dezembro/20261221_101010.jpg").isFile());
        assertFalse(recibo.exists());
        assertFalse(repetida.exists());
        assertFalse(pdf.exists());
        assertTrue(bomDia.exists());

        ve("Tudo em dia");
        toca("Meus arquivos");
        ve("PDF");
        captura("meus-arquivos");
        toca("PDF");
        ve("Convite para as fam");
        captura("pasta-pdf");
        toca("Reunião de pais");
        ve("1 página");
        captura("documento");
        toca("Apagar");
        toca("Mandar para a lixeira");
        ve("Está na lixeira");
        assertEquals(0, new File(nuvem, "PDF").listFiles()[0].listFiles().length);
        toca("Voltar");
        toca("Lixeira");
        toca("Trazer de volta");
        ve("A lixeira está vazia");
        assertEquals(1, new File(nuvem, "PDF").listFiles()[0].listFiles().length);

        // o seletor do Android faz o papel do pendrive: a pasta Documents
        toca("Voltar");
        toca("Copiar para o pendrive");
        captura("pendrive");
        toca("Já encaixei");
        UiDevice u = UiDevice.getInstance(in);
        UiObject2 docs = u.wait(Until.findObject(By.text("Documents")), 15000);
        captura("escolher-pasta");
        assertNotNull("seletor sem a pasta Documents", docs);
        docs.click();
        UiObject2 usar = u.wait(Until.findObject(By.text(Pattern.compile("(?i)use this folder")).enabled(true)), 15000);
        assertNotNull("sem o botão usar esta pasta", usar);
        Thread.sleep(1000);
        u.findObject(By.text(Pattern.compile("(?i)use this folder"))).click();
        u.wait(Until.findObject(By.text(Pattern.compile("(?i)allow"))), 15000).click();
        ve("Pode tirar o pendrive");
        captura("pendrive-pronto");
        File copia = new File(cartao, "Documents/Nuvem da Tia Ruth/Fotos/Documentos e recibos/2026-12 dezembro/IMG-20261221-WA0003.jpg");
        assertEquals(Util.sha(new File(nuvem, "Fotos/Documentos e recibos/2026-12 dezembro/IMG-20261221-WA0003.jpg")), Util.sha(copia));

        // já verificado não volta a aparecer; "ver tudo" mostra
        js("inicio()||desenha()");
        assertEquals(0, Central.achados(c).novos());
        toca("Mais opções");
        ve("Procurar atualização");
        captura("mais-opcoes");
        js("voltar()");
        toca("Ver tudo de novo");
        ve("Bom dia e mensagens");
        assertEquals("", js("document.getElementById('tela').innerText.includes('undefined')?'undefined na tela':''"));
    }
}

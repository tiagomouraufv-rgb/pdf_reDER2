package com.tiago.nuvemtiaruth;

import static org.junit.Assume.assumeNotNull;

import android.content.Context;
import android.content.Intent;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

/** Só roda quando o .github/simulado.sh passa um APK mais novo. A instalação encerra este processo; quem confere é o script. */
@RunWith(AndroidJUnit4.class)
public class AtualizaTest {
    @Test public void instalaPorCima() throws Exception {
        String apk = InstrumentationRegistry.getArguments().getString("apk");
        assumeNotNull(apk);
        Context c = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Central.ajustes(c).edit().putString("marca", "continua-aqui").commit();
        InstrumentationRegistry.getInstrumentation().startActivitySync(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        Thread.sleep(2000);
        Atualizador.instala(c, new File(c.getFilesDir(), apk));
        Thread.sleep(60000);
    }
}

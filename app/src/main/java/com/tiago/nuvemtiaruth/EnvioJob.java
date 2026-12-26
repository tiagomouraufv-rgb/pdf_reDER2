package com.tiago.nuvemtiaruth;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** De tempos em tempos, no Wi-Fi: leva o que ficou esperando e separa o que chegou. Ela não precisa abrir o app. */
public class EnvioJob extends JobService {
    static void agenda(Context c) {
        JobScheduler s = c.getSystemService(JobScheduler.class);
        if (s.getPendingJob(1) != null) return;
        s.schedule(new JobInfo.Builder(1, new ComponentName(c, EnvioJob.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED).setPeriodic(20 * 60 * 1000).setPersisted(true).build());
    }

    @Override public boolean onStartJob(JobParameters p) {
        Central.EQUIPE.execute(() -> {
            Enviador.roda(this);
            Analisador.roda(this);
            jobFinished(p, false);
        });
        return true;
    }

    @Override public boolean onStopJob(JobParameters p) {
        return false; // é periódico: volta sozinho, e o envio continua de onde parou
    }
}

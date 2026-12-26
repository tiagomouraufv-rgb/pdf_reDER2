package com.tiago.nuvemtiaruth.nucleo;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** O que vai dentro do QR code: onde está o celular que guarda, quem ele é e uma senha que só serve uma vez. */
public final class Convite {
    private static final Pattern P = Pattern.compile("TIARUTH1\\|([0-9.]{7,15})\\|(\\d{2,5})\\|([0-9a-f]{64})\\|([0-9a-f]{32})");
    public final String ip, digital, segredo;
    public final int porta;

    public Convite(String ip, int porta, String digital, String segredo) {
        this.ip = ip;
        this.porta = porta;
        this.digital = digital;
        this.segredo = segredo;
    }

    public static Convite le(String s) {
        Matcher m = P.matcher(s == null ? "" : s.trim());
        if (!m.matches()) return null;
        int porta = Integer.parseInt(m.group(2));
        return porta > 65535 ? null : new Convite(m.group(1), porta, m.group(3), m.group(4));
    }

    @Override public String toString() {
        return "TIARUTH1|" + ip + "|" + porta + "|" + digital + "|" + segredo;
    }
}

package com.tiago.nuvemtiaruth;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.media.ExifInterface;
import android.media.MediaMetadataRetriever;
import android.media.ThumbnailUtils;
import android.os.ParcelFileDescriptor;
import android.util.Size;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;

/** Imagens de prévia: foto, um quadro do vídeo ou a primeira página do PDF. */
final class Midia {
    private Midia() {}

    static byte[] miniatura(File f, String tipo, int lado) {
        Bitmap b = imagem(f, tipo, lado);
        if (b == null) return null;
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, 82, o);
        b.recycle();
        return o.toByteArray();
    }

    /** null quando o arquivo não tem imagem ou está estragado. */
    static Bitmap imagem(File f, String tipo, int lado) {
        try {
            switch (tipo) {
                case "Fotos": return ThumbnailUtils.createImageThumbnail(f, new Size(lado, lado), null);
                case "Vídeos": return ThumbnailUtils.createVideoThumbnail(f, new Size(lado, lado), null);
                case "PDF": return pagina(f, lado, null);
                default: return null;
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    static Bitmap pagina(File f, int lado, int[] paginas) throws IOException {
        try (ParcelFileDescriptor d = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY); PdfRenderer r = new PdfRenderer(d)) {
            if (paginas != null) paginas[0] = r.getPageCount();
            try (PdfRenderer.Page p = r.openPage(0)) {
                float e = lado / (float) Math.max(p.getWidth(), p.getHeight());
                Bitmap b = Bitmap.createBitmap(Math.max(1, Math.round(p.getWidth() * e)), Math.max(1, Math.round(p.getHeight() * e)), Bitmap.Config.ARGB_8888);
                new Canvas(b).drawColor(Color.WHITE);
                p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                return b;
            }
        } catch (SecurityException comSenha) {
            throw new IOException("PDF com senha", comSenha);
        }
    }

    /** O arquivo traz a marca ou o modelo da câmera? Aproveita para dizer largura e altura, sem abrir a imagem. */
    static boolean temCamera(File f, int[] lados) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        lados[0] = o.outWidth;
        lados[1] = o.outHeight;
        try {
            ExifInterface e = new ExifInterface(f.getPath());
            return e.getAttribute(ExifInterface.TAG_MAKE) != null || e.getAttribute(ExifInterface.TAG_MODEL) != null;
        } catch (IOException | RuntimeException semDados) {
            return false;
        }
    }

    static int segundos(File f) {
        try (MediaMetadataRetriever m = new MediaMetadataRetriever()) {
            m.setDataSource(f.getPath());
            String s = m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            return s == null ? 0 : (int) (Long.parseLong(s) / 1000);
        } catch (IOException | RuntimeException e) {
            return 0;
        }
    }
}

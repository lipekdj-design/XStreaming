package br.lipe.dropzjogos;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Capas dos jogos, pensadas para TV de pouca memoria: pede a capa ja pequena ao servidor, guarda em
 * disco, mantem so algumas na memoria e desiste de baixar a capa de um quadro que ja saiu da tela.
 */
final class Covers {
    private static final int W = 240, H = 360;
    private final File dir;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final LruCache<String, Bitmap> mem = new LruCache<String, Bitmap>(10 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    /** Pilha: a capa pedida por ultimo (a que esta na tela) sai primeiro. */
    private final ExecutorService pool = new ThreadPoolExecutor(3, 3, 30, TimeUnit.SECONDS,
            new LinkedBlockingDeque<Runnable>() {
                @Override public boolean offer(Runnable r) { return offerFirst(r); }
            });

    Covers(Context c) {
        dir = new File(c.getCacheDir(), "capas");
        dir.mkdirs();
    }

    void show(final ImageView view, final Catalog.Game g) {
        view.setTag(g.id);
        Bitmap cached = mem.get(g.id);
        view.setImageBitmap(cached);
        if (cached != null || g.img.length() == 0) return;
        pool.execute(new Runnable() {
            @Override public void run() {
                if (!g.id.equals(view.getTag())) return; // o quadro ja mostra outro jogo
                final Bitmap b = load(g);
                if (b == null) return;
                mem.put(g.id, b);
                ui.post(new Runnable() {
                    @Override public void run() {
                        if (g.id.equals(view.getTag())) view.setImageBitmap(b);
                    }
                });
            }
        });
    }

    private Bitmap load(Catalog.Game g) {
        File f = new File(dir, g.id + ".jpg");
        try {
            if (!f.exists() || f.length() == 0) download(g.img + "?w=" + W + "&h=" + H + "&format=jpg", f);
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            int sample = 1;
            while (o.outWidth / (sample * 2) >= W) sample *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
            if (b == null) f.delete();
            return b;
        } catch (Throwable e) {
            f.delete();
            return null;
        }
    }

    private static void download(String url, File to) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(10000);
            c.setReadTimeout(20000);
            if (c.getResponseCode() != 200) throw new java.io.IOException("HTTP " + c.getResponseCode());
            InputStream in = c.getInputStream();
            File tmp = new File(to.getPath() + ".tmp");
            FileOutputStream out = new FileOutputStream(tmp);
            try {
                byte[] buf = new byte[16 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            } finally {
                out.close();
                in.close();
            }
            if (!tmp.renameTo(to)) throw new java.io.IOException("rename");
        } finally {
            c.disconnect();
        }
    }
}

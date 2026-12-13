package br.lipe.dropzjogos;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

/**
 * Lista dos jogos que rodam na nuvem do Xbox (Game Pass) no Brasil. Vem do catalogo publico da
 * Microsoft, em pedacos de 100 jogos para caber na memoria da TV, e fica guardada num arquivo
 * pequeno: o app abre na hora e so volta a baixar uma vez por dia.
 */
final class Catalog {
    static final class Game {
        String id, name, cloud, img, key;
    }

    private static final String SIGL_NUVEM = "29a81209-df6f-41fd-a528-2ae6b91f719c";
    private static final String BASE = "https://catalog.gamepass.com/";
    private static final String MARKET = "market=BR&language=pt-BR";
    private static final int LOTE = 100;
    static final long VALIDADE_MS = 20L * 60 * 60 * 1000;

    private Catalog() {}

    private static File file(Context c) {
        return new File(c.getFilesDir(), "catalogo.json");
    }

    /** Quando a lista guardada foi baixada (0 = nunca). */
    static long savedAt(Context c) {
        File f = file(c);
        return f.exists() ? f.lastModified() : 0;
    }

    static List<Game> load(Context c) {
        List<Game> out = new ArrayList<Game>();
        File f = file(c);
        if (!f.exists()) return out;
        try {
            JSONArray a = new JSONArray(new String(readAll(new FileInputStream(f)), "UTF-8"));
            for (int i = 0; i < a.length(); i++) {
                JSONArray g = a.getJSONArray(i);
                out.add(game(g.getString(0), g.getString(1), g.getString(2), g.getString(3)));
            }
        } catch (Exception e) {
            out.clear();
        }
        return out;
    }

    /** Baixa a lista inteira de novo e guarda. Lanca erro se a internet ou o catalogo falhar. */
    static List<Game> refresh(Context c) throws Exception {
        JSONArray sigl = new JSONArray(new String(http(BASE + "sigls/v2?id=" + SIGL_NUVEM + "&" + MARKET, null), "UTF-8"));
        List<String> ids = new ArrayList<String>();
        for (int i = 0; i < sigl.length(); i++) {
            String id = sigl.getJSONObject(i).optString("id");
            if (id.length() > 0) ids.add(id);
        }
        if (ids.isEmpty()) throw new IOException("catalogo vazio");

        List<Game> out = new ArrayList<Game>();
        HashSet<String> seen = new HashSet<String>();
        for (int start = 0; start < ids.size(); start += LOTE) {
            JSONArray lote = new JSONArray();
            for (int i = start; i < Math.min(start + LOTE, ids.size()); i++) lote.put(ids.get(i));
            String body = new JSONObject().put("Products", lote).toString();
            byte[] resp = http(BASE + "v3/products?" + MARKET + "&hydration=RemoteLowJade0", body);
            JSONObject prods = new JSONObject(new String(resp, "UTF-8")).getJSONObject("Products");
            for (int i = 0; i < lote.length(); i++) {
                String id = lote.getString(i);
                JSONObject p = prods.optJSONObject(id);
                if (p == null) continue;
                String cloud = p.optString("XCloudTitleId");
                String name = p.optString("ProductTitle");
                if (cloud.length() == 0 || name.length() == 0 || !seen.add(id)) continue;
                JSONObject poster = p.optJSONObject("Image_Poster");
                if (poster == null) poster = p.optJSONObject("Image_Tile");
                String img = poster == null ? "" : poster.optString("URL");
                if (img.startsWith("//")) img = "https:" + img;
                out.add(game(id, name, cloud, img));
            }
        }
        if (out.isEmpty()) throw new IOException("nenhum jogo de nuvem");

        JSONArray save = new JSONArray();
        for (Game g : out) save.put(new JSONArray().put(g.id).put(g.name).put(g.cloud).put(g.img));
        File tmp = new File(c.getFilesDir(), "catalogo.tmp");
        OutputStream o = new FileOutputStream(tmp);
        try {
            o.write(save.toString().getBytes("UTF-8"));
        } finally {
            o.close();
        }
        if (!tmp.renameTo(file(c))) throw new IOException("nao consegui guardar a lista");
        return out;
    }

    private static Game game(String id, String name, String cloud, String img) {
        Game g = new Game();
        g.id = id;
        g.name = name;
        g.cloud = cloud;
        g.img = img;
        g.key = normalize(name);
        return g;
    }

    /** Minusculas e sem acento, para a busca e a ordem alfabetica. */
    static String normalize(String s) {
        String n = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return n.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", "").replaceAll("\\s+", " ").trim();
    }

    static byte[] http(String url, String jsonBody) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setRequestProperty("Accept", "application/json");
            c.setRequestProperty("ms-cv", "0");
            c.setRequestProperty("calling-app-name", "Xbox Cloud Gaming Web");
            c.setRequestProperty("calling-app-version", "24.17.63");
            if (jsonBody != null) {
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                OutputStream o = c.getOutputStream();
                try {
                    o.write(jsonBody.getBytes("UTF-8"));
                } finally {
                    o.close();
                }
            }
            int code = c.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code);
            return readAll(c.getInputStream());
        } finally {
            c.disconnect();
        }
    }

    static byte[] readAll(InputStream in) throws IOException {
        try {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] buf = new byte[16 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            return o.toByteArray();
        } finally {
            in.close();
        }
    }
}

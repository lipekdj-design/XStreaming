package br.lipe.dropzjogos;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.xstreaming.R;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * DROPZ Jogos: so os jogos que rodam na nuvem do Xbox, numa grade leve. Escolher um jogo ja
 * comeca a transmissao (MainActivity, o motor), sem passar pela biblioteca pesada de la. Favoritos primeiro, depois os jogados por ultimo, depois de A a Z.
 */
public class GamesActivity extends Activity {
    private static final int LILAS = 0xFFB88AF0, FUNDO = 0xFF161616, CARTAO = 0xFF262628, CINZA = 0xFF9A9AA0;
    private static final int COLUNAS = 7, MAX_RECENTES = 12;
    private static final String MOTOR = "com.xstreaming.MainActivity";
    private static final String XS_ABRIR = "com.xstreaming.OPEN_TITLE_DETAIL";

    private final List<Catalog.Game> todos = new ArrayList<Catalog.Game>();
    private final List<Catalog.Game> visiveis = new ArrayList<Catalog.Game>();
    private final Set<String> favoritos = new HashSet<String>();
    private final List<String> recentes = new ArrayList<String>();
    private SharedPreferences prefs;
    private Covers capas;
    private GridView grade;
    private TextView status;
    private EditText busca;
    private Grade adapter;
    private volatile boolean atualizando;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("jogos", MODE_PRIVATE);
        favoritos.addAll(prefs.getStringSet("favoritos", new HashSet<String>()));
        String r = prefs.getString("recentes", "");
        if (r.length() > 0) recentes.addAll(Arrays.asList(r.split(",")));
        capas = new Covers(this);
        setContentView(tela());
        todos.addAll(Catalog.load(this));
        mostrar(null);
        grade.requestFocus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (todos.isEmpty() || System.currentTimeMillis() - Catalog.savedAt(this) > Catalog.VALIDADE_MS) atualizar();
    }

    // ---- tela ----

    private View tela() {
        LinearLayout raiz = new LinearLayout(this);
        raiz.setOrientation(LinearLayout.VERTICAL);
        raiz.setBackgroundColor(FUNDO);
        raiz.setPadding(dp(32), dp(20), dp(32), dp(10));

        LinearLayout topo = new LinearLayout(this);
        topo.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.dropz_logo_header);
        logo.setAdjustViewBounds(true);
        topo.addView(logo, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)));
        TextView nome = texto("JOGOS", 20, LILAS);
        nome.setTypeface(Typeface.DEFAULT_BOLD);
        nome.setLetterSpacing(0.2f);
        nome.setPadding(dp(12), 0, 0, 0);
        topo.addView(nome);
        topo.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        busca = new EditText(this);
        busca.setHint("Buscar jogo");
        busca.setHintTextColor(CINZA);
        busca.setTextColor(Color.WHITE);
        busca.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        busca.setSingleLine(true);
        busca.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        busca.setBackground(caixa());
        busca.setPadding(dp(14), dp(6), dp(14), dp(6));
        busca.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int c, int d) {}
            @Override public void onTextChanged(CharSequence s, int a, int c, int d) {}
            @Override public void afterTextChanged(Editable s) { mostrar(null); }
        });
        busca.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int id, KeyEvent e) {
                grade.requestFocus();
                return false;
            }
        });
        topo.addView(busca, new LinearLayout.LayoutParams(dp(280), ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView botao = texto("Atualizar lista", 14, Color.WHITE);
        botao.setFocusable(true);
        botao.setClickable(true);
        botao.setBackground(caixa());
        botao.setPadding(dp(14), dp(8), dp(14), dp(8));
        botao.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { atualizar(); }
        });
        LinearLayout.LayoutParams lb = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lb.leftMargin = dp(10);
        topo.addView(botao, lb);
        TextView conta = texto("Conta Xbox e ajustes", 14, Color.WHITE);
        conta.setFocusable(true);
        conta.setClickable(true);
        conta.setBackground(caixa());
        conta.setPadding(dp(14), dp(8), dp(14), dp(8));
        conta.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { conta(); }
        });
        LinearLayout.LayoutParams lc = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lc.leftMargin = dp(10);
        topo.addView(conta, lc);
        raiz.addView(topo);

        status = texto("", 12, CINZA);
        status.setPadding(0, dp(6), 0, dp(8));
        raiz.addView(status);

        grade = new GridView(this);
        grade.setNumColumns(COLUNAS);
        grade.setHorizontalSpacing(dp(10));
        grade.setVerticalSpacing(dp(12));
        grade.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grade.setVerticalScrollBarEnabled(false);
        grade.setClipToPadding(false);
        grade.setPadding(dp(3), dp(3), dp(3), dp(3));
        GradientDrawable foco = new GradientDrawable();
        foco.setColor(0x00000000);
        foco.setStroke(dp(3), LILAS);
        foco.setCornerRadius(dp(6));
        grade.setSelector(foco);
        grade.setDrawSelectorOnTop(true);
        adapter = new Grade();
        grade.setAdapter(adapter);
        grade.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) { abrir(visiveis.get(pos)); }
        });
        grade.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override public boolean onItemLongClick(AdapterView<?> p, View v, int pos, long id) {
                favoritar(visiveis.get(pos));
                return true;
            }
        });
        raiz.addView(grade, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView dica = texto("OK abre o jogo   •   segurar OK (ou Menu) marca como favorito", 11, CINZA);
        dica.setPadding(0, dp(6), 0, 0);
        raiz.addView(dica);
        return raiz;
    }

    private TextView texto(String s, int sp, int cor) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(cor);
        return t;
    }

    private Drawable caixa() {
        GradientDrawable normal = new GradientDrawable();
        normal.setColor(CARTAO);
        normal.setCornerRadius(dp(8));
        GradientDrawable focado = new GradientDrawable();
        focado.setColor(CARTAO);
        focado.setCornerRadius(dp(8));
        focado.setStroke(dp(2), LILAS);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] {android.R.attr.state_focused}, focado);
        s.addState(new int[] {}, normal);
        return s;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    // ---- lista ----

    /** Refaz a grade: favoritos, depois jogados por ultimo, depois de A a Z; a busca filtra tudo. */
    private void mostrar(String manterId) {
        String q = Catalog.normalize(busca.getText().toString());
        List<Catalog.Game> lista = new ArrayList<Catalog.Game>();
        for (Catalog.Game g : todos) if (q.length() == 0 || g.key.contains(q)) lista.add(g);
        Collections.sort(lista, new Comparator<Catalog.Game>() {
            @Override public int compare(Catalog.Game a, Catalog.Game b) {
                int ga = grupo(a), gb = grupo(b);
                if (ga != gb) return ga - gb;
                if (ga == 1) return recentes.indexOf(a.id) - recentes.indexOf(b.id);
                return a.key.compareTo(b.key);
            }
        });
        visiveis.clear();
        visiveis.addAll(lista);
        adapter.notifyDataSetChanged();
        if (manterId != null) {
            for (int i = 0; i < visiveis.size(); i++) {
                if (visiveis.get(i).id.equals(manterId)) {
                    grade.setSelection(i);
                    break;
                }
            }
        }
        if (!atualizando) situacao();
    }

    private int grupo(Catalog.Game g) {
        if (favoritos.contains(g.id)) return 0;
        if (recentes.contains(g.id)) return 1;
        return 2;
    }

    private void situacao() {
        if (todos.isEmpty()) {
            status.setText("Sem lista ainda. Confira a internet e escolha Atualizar lista.");
            return;
        }
        String quando = DateFormat.format("dd/MM HH:mm", Catalog.savedAt(this)).toString();
        String filtro = visiveis.size() == todos.size() ? "" : visiveis.size() + " de ";
        status.setText(filtro + todos.size() + " jogos na nuvem   •   lista de " + quando);
    }

    private void atualizar() {
        if (atualizando) return;
        atualizando = true;
        status.setText("Atualizando a lista de jogos…");
        new Thread(new Runnable() {
            @Override public void run() {
                List<Catalog.Game> nova = null;
                String erro = null;
                try {
                    nova = Catalog.refresh(GamesActivity.this);
                } catch (Throwable e) {
                    erro = e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
                }
                final List<Catalog.Game> lista = nova;
                final String falha = erro;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        atualizando = false;
                        if (lista != null) {
                            Catalog.Game sel = selecionado();
                            todos.clear();
                            todos.addAll(lista);
                            mostrar(sel == null ? null : sel.id);
                        } else {
                            situacao();
                            status.setText(status.getText() + "   •   não consegui atualizar (" + falha + ")");
                        }
                    }
                });
            }
        }, "catalogo").start();
    }

    private Catalog.Game selecionado() {
        int pos = grade.getSelectedItemPosition();
        return pos >= 0 && pos < visiveis.size() ? visiveis.get(pos) : null;
    }

    // ---- acoes ----

    private void abrir(Catalog.Game g) {
        Intent i = new Intent(XS_ABRIR);
        i.setClassName(this, MOTOR);
        i.putExtra("productId", g.id);
        i.putExtra("titleId", g.cloud);
        i.putExtra("xCloudTitleId", g.cloud);
        i.putExtra("titleName", g.name);
        i.putExtra("posterUrl", g.img);
        i.putExtra("autoStart", String.valueOf(System.currentTimeMillis()));
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        try {
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "N\u00e3o consegui abrir o jogo.", Toast.LENGTH_LONG).show();
            return;
        }
        recentes.remove(g.id);
        recentes.add(0, g.id);
        while (recentes.size() > MAX_RECENTES) recentes.remove(recentes.size() - 1);
        prefs.edit().putString("recentes", TextUtils.join(",", recentes)).apply();
    }

    /** Telas da conta Xbox e dos ajustes de imagem (o motor de transmissao). */
    private void conta() {
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.setClassName(this, MOTOR);
        startActivity(i);
    }

    private void favoritar(Catalog.Game g) {
        boolean novo = !favoritos.remove(g.id);
        if (novo) favoritos.add(g.id);
        prefs.edit().putStringSet("favoritos", new HashSet<String>(favoritos)).apply();
        Toast.makeText(this, novo ? "Favorito: " + g.name : "Saiu dos favoritos: " + g.name, Toast.LENGTH_SHORT).show();
        mostrar(g.id);
    }

    @Override
    public boolean onKeyUp(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_MENU && grade.hasFocus()) {
            Catalog.Game g = selecionado();
            if (g != null) {
                favoritar(g);
                return true;
            }
        }
        return super.onKeyUp(code, e);
    }

    @Override
    public void onBackPressed() {
        if (busca.getText().length() > 0) {
            busca.setText("");
            grade.requestFocus();
            return;
        }
        super.onBackPressed();
    }

    // ---- grade ----

    private final class Grade extends BaseAdapter {
        @Override public int getCount() { return visiveis.size(); }
        @Override public Object getItem(int p) { return visiveis.get(p); }
        @Override public long getItemId(int p) { return p; }

        @Override
        public View getView(int pos, View v, ViewGroup parent) {
            LinearLayout cartao = (LinearLayout) v;
            if (cartao == null) {
                cartao = new LinearLayout(GamesActivity.this);
                cartao.setOrientation(LinearLayout.VERTICAL);
                ImageView capa = new ImageView(GamesActivity.this);
                capa.setScaleType(ImageView.ScaleType.CENTER_CROP);
                capa.setBackgroundColor(CARTAO);
                cartao.addView(capa);
                TextView nome = texto("", 11, Color.WHITE);
                nome.setLines(2);
                nome.setEllipsize(TextUtils.TruncateAt.END);
                nome.setPadding(dp(2), dp(4), dp(2), 0);
                cartao.addView(nome);
            }
            int largura = grade.getColumnWidth();
            if (largura <= 0) largura = dp(120);
            ImageView capa = (ImageView) cartao.getChildAt(0);
            ViewGroup.LayoutParams lp = capa.getLayoutParams();
            if (lp.height != largura * 3 / 2) {
                capa.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, largura * 3 / 2));
            }
            Catalog.Game g = visiveis.get(pos);
            TextView nome = (TextView) cartao.getChildAt(1);
            boolean fav = favoritos.contains(g.id);
            nome.setText(fav ? "★ " + g.name : g.name);
            nome.setTextColor(fav ? LILAS : Color.WHITE);
            capas.show(capa, g);
            return cartao;
        }
    }
}

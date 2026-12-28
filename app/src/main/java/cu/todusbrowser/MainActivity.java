package cu.todusbrowser;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.ViewGroup;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;

public class MainActivity extends AppCompatActivity {
    private static final String PREFS = "todus";
    private static final String TAG = "MainActivity";

    private static MainActivity instance;
    private static TextView logView;

    private WebView webView;

    public static void appendLog(String msg) {
        Log.d(TAG, msg);
        if (instance != null && logView != null) {
            instance.runOnUiThread(() -> {
                logView.append(msg + "\n");
                if (logView.getParent() instanceof ScrollView) {
                    ScrollView sv = (ScrollView) logView.getParent();
                    sv.post(() -> sv.fullScroll(ScrollView.FOCUS_DOWN));
                }
            });
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        instance = this;

        String phone = getSharedPreferences(PREFS, MODE_PRIVATE)
            .getString("phone", "");

        if (phone.isEmpty()) {
            askPhone();
        } else {
            launch(phone);
        }
    }

    private void askPhone() {
        final EditText input = new EditText(this);
        input.setHint("ej: 53555xxxxx");

        new AlertDialog.Builder(this)
            .setTitle("Tu cuenta ToDus")
            .setMessage("Con esta cuenta la app se conectará a ToDus.")
            .setView(input)
            .setCancelable(false)
            .setPositiveButton("Conectar", (d, w) -> {
                String phone = input.getText().toString().trim();
                if (phone.isEmpty()) {
                    Toast.makeText(this, "Número requerido", Toast.LENGTH_SHORT).show();
                    askPhone();
                    return;
                }
                getSharedPreferences(PREFS, MODE_PRIVATE)
                    .edit().putString("phone", phone).apply();
                launch(phone);
            })
            .setNegativeButton("Salir", (d, w) -> finish())
            .show();
    }

    private void launch(String phone) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutParams(new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));

        webView = new WebView(this);
        LinearLayout.LayoutParams wvLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.65f);
        webView.setLayoutParams(wvLp);

        ScrollView logScroll = new ScrollView(this);
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.35f);
        logScroll.setLayoutParams(scLp);
        logScroll.setBackgroundColor(0xFF1E1E1E);

        logView = new TextView(this);
        logView.setTextColor(0xFF00FF00);
        logView.setTextSize(11);
        logView.setPadding(16, 16, 16, 16);
        logView.setText("=== LOG ToDus ===\n");
        logScroll.addView(logView);

        root.addView(webView);
        root.addView(logScroll);
        setContentView(root);

        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);

        Intent svc = new Intent(this, TodusService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(svc);
        } else {
            startService(svc);
        }
        appendLog("🔌 Servicio ToDus iniciado");

        TodusBridge.init(this, phone);
        appendLog("📡 Conectando a ToDus como " + phone);

        new Thread(() -> {
            int waited = 0;
            while (!TodusBridge.isConnected() && waited < 120) {
                try { Thread.sleep(500); } catch (InterruptedException e) { break; }
                waited++;
            }
            runOnUiThread(() -> {
                if (TodusBridge.isConnected()) {
                    appendLog("✅ Conectado al servidor 5353014198");
                } else {
                    appendLog("⚠️ ToDus no conectó a tiempo");
                    Toast.makeText(this, "⚠️ ToDus no conectó a tiempo",
                                   Toast.LENGTH_LONG).show();
                }
                webView.setWebViewClient(new TodusWebViewClient());
                webView.loadUrl("https://www.google.com");
            });
        }, "todus-wait").start();
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }
}

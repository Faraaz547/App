package app.dualmind.personal;

import android.app.Activity;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.view.*;
import android.webkit.*;
import android.widget.Toast;
import java.io.*;
import java.net.URL;
import java.security.KeyStore;
import java.util.*;
import java.util.concurrent.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;
import static java.nio.charset.StandardCharsets.UTF_8;

public class MainActivity extends Activity {
    private static final String ROOT = "https://appassets.androidplatform.net/";
    private static final String ALIAS = "dualmind-v1";
    private WebView web;
    private ValueCallback<Uri[]> picker;
    private Uri capture;
    private SharedPreferences prefs;
    private final ExecutorService workers = Executors.newFixedThreadPool(4);
    private final Map<Integer,HttpsURLConnection> requests = new ConcurrentHashMap<>();

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("providers", MODE_PRIVATE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        getWindow().setStatusBarColor(0xffedf3ff);
        getWindow().setNavigationBarColor(0xffffffff);
        web = new WebView(this);
        android.widget.FrameLayout frame=new android.widget.FrameLayout(this);
        frame.addView(web);
        setContentView(frame);
        clearCaptures();
        if (android.os.Build.VERSION.SDK_INT >= 35) {
            frame.setOnApplyWindowInsetsListener((v,win)->{
                android.graphics.Insets inset = win.getInsets(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(inset.left,inset.top,inset.right,inset.bottom);
                return WindowInsets.CONSUMED;
            });
        }
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(true);
        s.setSaveFormData(false);
        web.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                String link = req.getUrl().toString();
                if (req.hasGesture() && (link.equals("https://aistudio.google.com/apikey")
                        || link.equals("https://console.groq.com/keys"))) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW,req.getUrl())); }
                    catch (ActivityNotFoundException e) { toast("Install a browser to open this link."); }
                }
                return true;
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest req) {
                String path = req.getUrl().toString();
                if (path.startsWith(ROOT)) {
                    String file = path.substring(ROOT.length());
                    if (file.matches("(index.html|style.css|app.js|api.js|mark.svg|book.svg)")) {
                        String type = file.endsWith(".js") ? "application/javascript"
                                : file.endsWith(".svg") ? "image/svg+xml"
                                : file.endsWith(".css") ? "text/css" : "text/html";
                        try { return new WebResourceResponse(type,"UTF-8",getAssets().open(file)); }
                        catch (IOException ignored) {}
                    }
                }
                return new WebResourceResponse("text/plain","UTF-8",null);
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onJsConfirm(WebView v,String url,String msg,JsResult result) {
                new android.app.AlertDialog.Builder(MainActivity.this).setMessage(msg)
                    .setPositiveButton("Delete",(d,i)->result.confirm())
                    .setNegativeButton("Cancel",(d,i)->result.cancel())
                    .setOnCancelListener(d->result.cancel()).show();
                return true;
            }
            @Override public boolean onShowFileChooser(WebView v,ValueCallback<Uri[]> cb,FileChooserParams params) {
                if (picker!=null) picker.onReceiveValue(null);
                picker=cb;
                Intent intent;
                capture=null;
                if (params.isCaptureEnabled()) {
                    capture=Uri.parse("content://"+PhotoProvider.AUTHORITY+"/shot-"+UUID.randomUUID()+".jpg");
                    intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT,capture);
                    intent.setClipData(ClipData.newRawUri("image",capture));
                    intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } else {
                    intent = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*")
                            .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
                }
                try { startActivityForResult(intent,1); }
                catch (RuntimeException ex) { toast("No compatible app found.");picker=null;cb.onReceiveValue(null); }
                return true;
            }
        });
        web.addJavascriptInterface(new Bridge(),"DualMind");
        web.loadUrl(ROOT+"index.html");
    }

    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if (request!=1 || picker==null) return;
        List<Uri> list=new ArrayList<>();
        if (capture!=null) {
            revokeUriPermission(capture,Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if (result==RESULT_OK) list.add(capture);
            else clearCaptures();
        } else if (result==RESULT_OK && data!=null) {
            ClipData clip=data.getClipData();
            if (clip==null) list.add(data.getData());
            else for(int i=0;i<clip.getItemCount();i++) list.add(clip.getItemAt(i).getUri());
            list.removeIf(u -> u==null || !"content".equals(u.getScheme()) || PhotoProvider.AUTHORITY.equals(u.getAuthority()));
        }
        picker.onReceiveValue(list.isEmpty()?null:list.toArray(new Uri[0]));
        picker=null;
    }
    @Override public void onBackPressed() {
        web.evaluateJavascript("window.handleBack && window.handleBack()",v->{
            if (!"true".equals(v)) finish();
        });
    }
    @Override protected void onDestroy() {
        workers.shutdownNow();
        for (HttpsURLConnection c: requests.values()) c.disconnect();
        web.destroy();
        super.onDestroy();
    }
    private void clearCaptures() {
        File[] photos=getCacheDir().listFiles((dir,name)->name.matches("shot-[a-f0-9-]+[.]jpg"));
        if(photos!=null) for(File photo:photos) photo.delete();
    }
    private void toast(String text) { Toast.makeText(this,text,Toast.LENGTH_LONG).show(); }

    private synchronized SecretKey master() throws Exception {
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(ALIAS)) return (SecretKey)ks.getKey(ALIAS,null);
        KeyGenerator g=KeyGenerator.getInstance("AES","AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return g.generateKey();
    }
    private String credential(String id) throws Exception {
        String[] parts=prefs.getString(id,"").split(":");
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,master(),new GCMParameterSpec(128,Base64.decode(parts[0],Base64.NO_WRAP)));
        cipher.updateAAD(id.getBytes(UTF_8));
        return new String(cipher.doFinal(Base64.decode(parts[1],Base64.NO_WRAP)),UTF_8);
    }
    private void event(int n,int status,String line) {
        String value=line==null?"null":JSONObject.quote(line);
        runOnUiThread(()->{
            if (!isDestroyed()) web.evaluateJavascript("window.onProviderEvent("+n+","+status+","+value+")",null);
        });
    }
    public class Bridge {
        @JavascriptInterface public void discardPhotos() { clearCaptures(); }
        @JavascriptInterface public boolean hasKey(String id) { return prefs.contains(id); }
        @JavascriptInterface public boolean store(String id,String value) {
            if (!id.equals("gemini")&&!id.equals("groq")) return false;
            if (value.isEmpty()) return prefs.edit().remove(id).commit();
            try {
                Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.ENCRYPT_MODE,master());
                cipher.updateAAD(id.getBytes(UTF_8));
                String data=Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP)+":"
                    +Base64.encodeToString(cipher.doFinal(value.getBytes(UTF_8)),Base64.NO_WRAP);
                return prefs.edit().putString(id,data).commit();
            } catch(Exception e) { return false; }
        }
        @JavascriptInterface public void copy(String value) {
            runOnUiThread(()->getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Answer",value)));
        }
        @JavascriptInterface public void cancel(int n) {
            HttpsURLConnection c=requests.remove(n);
            if(c!=null) workers.execute(c::disconnect);
        }
        @JavascriptInterface public void request(int n,String id,String model,String json,boolean catalog) {
            boolean gem=id.equals("gemini");
            if ((catalog && !gem) || (!gem && !id.equals("groq")) || (gem && !catalog && !model.matches("[a-zA-Z0-9_.-]+"))) {
                event(n,400,null);return;
            }
            workers.execute(()->{
                HttpsURLConnection c=null;
                try {
                    String url=catalog?"https://generativelanguage.googleapis.com/v1beta/models?pageSize=1000"
                        :gem?"https://generativelanguage.googleapis.com/v1beta/models/"+model+":streamGenerateContent?alt=sse"
                        :"https://api.groq.com/openai/v1/chat/completions";
                    c=(HttpsURLConnection)new URL(url).openConnection();
                    requests.put(n,c);
                    c.setInstanceFollowRedirects(false);
                    c.setConnectTimeout(15000);c.setReadTimeout(100000);
                    c.setRequestMethod(catalog ? "GET" : "POST");
                    c.setRequestProperty("Content-Type","application/json");
                    c.setRequestProperty(gem?"x-goog-api-key":"Authorization",(gem?"":"Bearer ")+credential(id));
                    if (!catalog) {
                        c.setDoOutput(true);
                        byte[] payload=json.getBytes(UTF_8);
                        c.setFixedLengthStreamingMode(payload.length);
                        try(OutputStream out=c.getOutputStream()){out.write(payload);}
                    }
                    int status=c.getResponseCode();
                    if(status==200) {
                        try(BufferedReader r=new BufferedReader(new InputStreamReader(c.getInputStream(),UTF_8))) {
                            String line;
                            if (catalog) {
                                StringBuilder response=new StringBuilder();
                                while((line=r.readLine())!=null) response.append(line);
                                event(n,200,response.toString());
                            } else {
                                while((line=r.readLine())!=null && requests.containsKey(n))
                                    if(line.startsWith("data:")) event(n,200,line);
                            }
                        }
                    }
                    event(n,status,null);
                } catch(Exception ex) { event(n,0,null); }
                finally { requests.remove(n);if(c!=null)c.disconnect(); }
            });
        }
    }
}

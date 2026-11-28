package hu.codelayer.foresthome;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceError;
import android.webkit.RenderProcessGoneDetail;
import org.json.JSONObject;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.URI;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private WebView web; private Store store;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        try { startApp(); }
        catch(Throwable error) { showFailure("Indítási hiba",error); }
    }
    private void startApp() {
        store=new Store(this);
        android.content.SharedPreferences setup=getSharedPreferences("app-setup",MODE_PRIVATE);
        if(!setup.getBoolean("automatic-sources-enabled-v18",false)) {
            store.restoreAutomaticSourcesForUpgrade();
            setup.edit().putBoolean("automatic-sources-enabled-v18",true).apply();
        }
        getWindow().setStatusBarColor(Color.rgb(13,34,32)); getWindow().setNavigationBarColor(Color.rgb(13,34,32));
        web=new WebView(this); web.getSettings().setJavaScriptEnabled(true); web.getSettings().setDomStorageEnabled(true); web.getSettings().setAllowFileAccess(false);
        web.getSettings().setUserAgentString(web.getSettings().getUserAgentString()+" ErdoOtthon/0.16.0 (+https://codelayer.hu)");
        web.getSettings().setAllowContentAccess(false); web.addJavascriptInterface(new Bridge(),"Native");
        web.setWebViewClient(new WebViewClient(){@Override public boolean shouldOverrideUrlLoading(WebView v, String url){
            if(url.startsWith("file:///android_asset/")) return false;
            if(url.startsWith("https://") || url.startsWith("http://")){ openUrl(url); return true; } return true;
        }
        @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest request){
            return shouldOverrideUrlLoading(v,request.getUrl().toString());
        }
        @Override public void onReceivedError(WebView v, WebResourceRequest request, WebResourceError error) {
            if(request.isForMainFrame()) showFailure("A kezelőfelület nem tölthető be: "+error.getDescription(),null);
        }
        @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail detail) {
            showFailure("A WebView folyamat leállt",null); return true;
        }});
        setContentView(web); web.loadUrl("file:///android_asset/index.html");
        try { MonitorJob.schedule(this); } catch(RuntimeException e) { android.util.Log.w("ForestHome","Scheduler unavailable",e); }
        emit("busy","Hirdetések betöltése… az első frissítés eltarthat fél percig.");
        new Thread(()->{
            if(store.needsInitialRefresh()){
                MonitorJob.refresh(getApplicationContext());
                runOnUiThread(()->{if(web!=null)sendState();});
            }
            MonitorJob.hydrateMissingLocations(getApplicationContext(),20,()->
                    runOnUiThread(()->{if(web!=null)sendState();}));
        },"ForestHome-location-refresh").start();
        new Thread(()->{CrimeData.refreshIfDue(getApplicationContext());runOnUiThread(()->{if(web!=null)sendState();});},"ForestHome-police-refresh").start();
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},41);
    }
    private void showFailure(String title, Throwable error) {
        StringWriter writer=new StringWriter(); if(error!=null) error.printStackTrace(new PrintWriter(writer));
        String details=title+(error==null?"":"\n\n"+writer);
        android.util.Log.e("ForestHome",details);
        LinearLayout box=new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(32,40,32,20);
        TextView text=new TextView(this); text.setText(details+"\n\nKüldd el ezt a szöveget a hibakereséshez."); text.setTextSize(14); text.setTextIsSelectable(true);
        Button retry=new Button(this); retry.setText("Újrapróbálkozás"); retry.setOnClickListener(v->recreate());
        box.addView(text);box.addView(retry);ScrollView scroll=new ScrollView(this);scroll.addView(box);setContentView(scroll);
    }
    @Override protected void onNewIntent(Intent intent){ super.onNewIntent(intent); setIntent(intent); dispatchShare(); }
    private void dispatchShare(){
        Intent in=getIntent(); if(in!=null && Intent.ACTION_SEND.equals(in.getAction())) {
            String text=in.getStringExtra(Intent.EXTRA_TEXT); if(text!=null) {
                java.util.regex.Matcher m=java.util.regex.Pattern.compile("https?://[^\\s<>]+",java.util.regex.Pattern.CASE_INSENSITIVE).matcher(text);
                if(m.find()) {emit("sharedUrl",m.group());emit("sharedDescription",text.replace(m.group(),"").trim());}
            } setIntent(new Intent(this,MainActivity.class));
        }
    }
    private void emit(String event,String value){
        String payload=JSONObject.quote(value==null?"":value); runOnUiThread(()->{if(web!=null) web.evaluateJavascript("window.NativeEvent && window.NativeEvent("+JSONObject.quote(event)+","+payload+")",null);});
    }
    private void sendState(){ try { String json=store.snapshot().toString(); runOnUiThread(()->web.evaluateJavascript("window.receiveState("+json+")",null)); } catch(Exception e){emit("error",e.getMessage());} }
    private void openUrl(String value){ try { URI uri=URI.create(value); if(!"https".equals(uri.getScheme()) && !"http".equals(uri.getScheme())) return;
        startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(value))); } catch(Exception e){emit("error",e.getMessage());} }
    @Override public void onBackPressed(){ if(web!=null && web.canGoBack()) web.goBack(); else super.onBackPressed(); }
    @Override protected void onDestroy(){ if(web!=null) web.destroy(); if(store!=null) store.close(); super.onDestroy(); }

    final class Bridge {
        @JavascriptInterface public void ready(){ runOnUiThread(()->{sendState(); dispatchShare();}); }
        @JavascriptInterface public void getState(){runOnUiThread(()->sendState());}
        @JavascriptInterface public void addSource(String raw){runOnUiThread(()->{
            try { JSONObject o=new JSONObject(raw); String name=o.getString("name").trim(),url=o.getString("url").trim(),type=o.getString("type");
                if(name.isEmpty() || name.length()>100 || !url.startsWith("https://") || !(type.equals("rss")||type.equals("json"))) throw new IllegalArgumentException("Név, HTTPS URL és RSS/JSON típus szükséges");
                store.addSource(name,url,type); sendState();
            } catch(Exception e){emit("error",e.getMessage());}
        });}
        @JavascriptInterface public void addFacebookGroup(String raw){runOnUiThread(()->{
            try {
                JSONObject o=new JSONObject(raw);String name=o.getString("name").trim();
                if(name.isEmpty()||name.length()>100) throw new IllegalArgumentException("Adj meg egy csoportnevet (legfeljebb 100 karakter)");
                URI uri=URI.create(o.getString("url").trim());String host=uri.getHost();String path=uri.getPath();
                if(!"https".equalsIgnoreCase(uri.getScheme())||host==null||!host.toLowerCase(java.util.Locale.ROOT).matches("(www\\.|m\\.|web\\.)?facebook\\.com")||path==null||!path.matches("/groups/[A-Za-z0-9._-]+/?"))
                    throw new IllegalArgumentException("Közvetlen HTTPS Facebook-csoportlink szükséges (facebook.com/groups/…)");
                String canonical="https://www.facebook.com"+path.replaceAll("/$","");
                if(!store.addFacebookGroup(name,canonical)) throw new IllegalArgumentException("Ez a csoport már szerepel a listában");
                sendState();emit("busy","Csoport mentve. A bejegyzések kézzel importálhatók.");
            }catch(Exception e){emit("error",e.getMessage());}
        });}
        @JavascriptInterface public void removeSource(long id){runOnUiThread(()->{store.removeSource(id);sendState();});}
        @JavascriptInterface public void setEnabled(long id,boolean enabled){runOnUiThread(()->{store.setEnabled(id,enabled);sendState();});}
        @JavascriptInterface public void toggleSaved(String url){runOnUiThread(()->{store.toggleSaved(url);sendState();});}
        @JavascriptInterface public void ignoreListing(String url){runOnUiThread(()->{store.setIgnored(url,true);sendState();emit("busy","A hirdetés elrejtve. Az új találatok továbbra is megjelennek.");});}
        @JavascriptInterface public void restoreListing(String url){runOnUiThread(()->{store.setIgnored(url,false);sendState();});}
        @JavascriptInterface public void crimeMap(String url){emit("busy","Rendőrségi eseménypontok betöltése…");Executors.newSingleThreadExecutor().execute(()->{
            try {String payload=store.crimeMap(url).toString();runOnUiThread(()->{if(web!=null)web.evaluateJavascript("window.NativeEvent && window.NativeEvent('crimeMap',"+JSONObject.quote(payload)+")",null);});}
            catch(Exception e){emit("error","Nem sikerült megjeleníteni a rendőrségi pontokat: "+e.getMessage());}
        });}
        @JavascriptInterface public void addManual(String raw){runOnUiThread(()->{
            try { JSONObject o=new JSONObject(raw); String url=o.getString("url").trim();
                if(!url.startsWith("https://") && !url.startsWith("http://")) throw new IllegalArgumentException("Érvényes hirdetési URL szükséges");
                long groupId=o.optLong("groupSourceId",0);
                long sourceId=groupId>0&&store.isFacebookGroup(groupId)?groupId:store.manualSource();
                store.upsert(sourceId,MonitorJob.normalize(o));sendState();
            }catch(Exception e){emit("error",e.getMessage());}
        });}
        @JavascriptInterface public void refreshLocation(String url){emit("busy","Hirdetés helyadatának betöltése…");Executors.newSingleThreadExecutor().execute(()->{
            String message;
            try {message=MonitorJob.hydrateOne(getApplicationContext(),url)?"Helyadat betöltve; a térképek megjelentek.":"Az adatlapon sincs felhasználható helyadat.";}
            catch(Exception e){message="Nem sikerült betölteni a hirdetés helyét: "+e.getMessage();}
            final String result=message;runOnUiThread(()->{sendState();emit("busy",result);});
        });}
        @JavascriptInterface public void refresh(){emit("busy","Frissítés folyamatban"); Executors.newSingleThreadExecutor().execute(()->{
            MonitorJob.refresh(getApplicationContext()); runOnUiThread(()->{sendState(); emit("busy","Frissítés kész. A találatokat és a Források állapotát ellenőrizd.");});
        });}
        @JavascriptInterface public void open(String url){runOnUiThread(()->openUrl(url));}
    }
}

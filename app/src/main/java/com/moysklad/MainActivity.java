package com.moysklad;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.OutputStream;

public class MainActivity extends Activity {
    private static final int SAVE_FILE = 501;
    private static final int PICK_FILE = 502;
    private WebView webView;
    private org.vosk.Model voiceModel;
    private org.vosk.android.SpeechService voiceService;
    private boolean voiceRequested;
    private void voiceEvent(String type, String value) {
        runOnUiThread(() -> { if(webView != null) webView.evaluateJavascript("window.inventoryVoiceEvent && window.inventoryVoiceEvent("+org.json.JSONObject.quote(type)+","+org.json.JSONObject.quote(value)+")", null); });
    }
    private void stopVoice() { voiceRequested=false; if(voiceService!=null){voiceService.stop();voiceService.shutdown();voiceService=null;} voiceEvent("status","Микрофон выключен"); }
    private void startVoice() {
        if(voiceRequested)return;
        if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, 503);return;}
        voiceRequested=true; voiceEvent("status","Подготовка модели…");
        if(voiceModel!=null){listenVoice();return;}
        org.vosk.android.StorageService.unpack(this,"model-ru","model-ru",model->{voiceModel=model;if(voiceRequested)listenVoice();},error->{voiceRequested=false;voiceEvent("status","Ошибка модели: "+error.getMessage());});
    }
    private void listenVoice(){try{
        voiceService=new org.vosk.android.SpeechService(new org.vosk.Recognizer(voiceModel,16000.0f),16000.0f);
        voiceService.startListening(new org.vosk.android.RecognitionListener(){
            public void onPartialResult(String s){}
            public void onResult(String s){try{String t=new org.json.JSONObject(s).optString("text");if(!t.isEmpty()&&voiceRequested)voiceEvent("text",t);}catch(Exception ignored){}}
            public void onFinalResult(String s){}
            public void onError(Exception e){runOnUiThread(()->{stopVoice();voiceEvent("status",e.toString());});}
            public void onTimeout(){runOnUiThread(()->stopVoice());}
        });voiceEvent("status","Слушаю…");
    }catch(Exception e){stopVoice();voiceEvent("status",e.toString());}}
    public class AndroidVoice {
        @JavascriptInterface public void start(){runOnUiThread(()->startVoice());}
        @JavascriptInterface public void stop(){runOnUiThread(()->stopVoice());}
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){super.onRequestPermissionsResult(request,permissions,results);if(request==503){if(results.length>0&&results[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)startVoice();else voiceEvent("status","Нет разрешения на микрофон");}}
    @Override protected void onPause(){stopVoice();super.onPause();}
    private ValueCallback<Uri[]> fileCallback;
    private byte[] pendingBytes;

    public class AndroidFiles {
        @JavascriptInterface
        public void save(String name, String mime, String base64) {
            try {
                byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
                runOnUiThread(() -> {
                    pendingBytes = bytes;
                    Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType(mime);
                    intent.putExtra(Intent.EXTRA_TITLE, name);
                    startActivityForResult(intent, SAVE_FILE);
                });
            } catch (Exception e) {
                runOnUiThread(() -> android.widget.Toast.makeText(MainActivity.this, "Ошибка подготовки файла", android.widget.Toast.LENGTH_LONG).show());
            }
        }
    }

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        webView = new WebView(this);
        webView.setWebViewClient(new WebViewClient());
        webView.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                try {
                    Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType("*/*");
                    intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "text/plain", "application/octet-stream"});
                    startActivityForResult(intent, PICK_FILE);
                } catch (Exception e) {
                    fileCallback.onReceiveValue(null);
                    fileCallback = null;
                    return false;
                }
                return true;
            }
        });
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        webView.addJavascriptInterface(new AndroidFiles(), "AndroidFiles");
        webView.addJavascriptInterface(new AndroidVoice(), "AndroidVoice");
        setContentView(webView);
        webView.loadUrl("file:///android_asset/index.html");
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == PICK_FILE) {
            if (fileCallback != null) {
                Uri uri = result == RESULT_OK && data != null ? data.getData() : null;
                fileCallback.onReceiveValue(uri == null ? null : new Uri[]{uri});
                fileCallback = null;
            }
        } else if (request == SAVE_FILE) {
            if (result == RESULT_OK && data != null && data.getData() != null && pendingBytes != null) {
                try (OutputStream out = getContentResolver().openOutputStream(data.getData())) {
                    if (out != null) out.write(pendingBytes);
                } catch (Exception e) {
                    android.widget.Toast.makeText(this, "Не удалось сохранить файл", android.widget.Toast.LENGTH_LONG).show();
                }
            }
            pendingBytes = null;
        }
    }

    @Override protected void onDestroy() {
        stopVoice();
        if(voiceModel!=null){voiceModel.close();voiceModel=null;}
        if (webView != null) webView.destroy();
        super.onDestroy();
    }
}

package af.hamraz.accounting;
import android.app.Activity;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.print.PrintManager;
import android.util.Base64;
import android.webkit.*;
import android.widget.Toast;
import androidx.core.content.FileProvider;
import androidx.webkit.WebViewAssetLoader;
import java.io.*;
import java.nio.charset.StandardCharsets;
public class MainActivity extends Activity {
 private static final String HOME="https://appassets.androidplatform.net/assets/index.html";
 private WebView web; private byte[] pending; private ValueCallback<Uri[]> pendingImport;
 private static final int EXPORT=61, IMPORT=62;
 @Override public void onCreate(Bundle state){
 super.onCreate(state); getWindow().setStatusBarColor(0xff10243a);getWindow().setNavigationBarColor(0xff10243a);
 web=new WebView(this);setContentView(web); WebSettings s=web.getSettings();
 s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setAllowFileAccess(false);s.setAllowContentAccess(true);s.setJavaScriptCanOpenWindowsAutomatically(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
 WebViewAssetLoader assets=new WebViewAssetLoader.Builder().addPathHandler("/assets/",new WebViewAssetLoader.AssetsPathHandler(this)).build();
 web.setWebViewClient(new WebViewClient(){
 @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest req){WebResourceResponse r=assets.shouldInterceptRequest(req.getUrl());return r!=null?r:new WebResourceResponse("text/plain","UTF-8",403,"Forbidden",java.util.Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));}
 @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest req){return !HOME.equals(req.getUrl().toString());}
 });
 web.setWebChromeClient(new WebChromeClient(){
 @Override public boolean onShowFileChooser(WebView v,ValueCallback<Uri[]> cb,FileChooserParams params){
 if(pendingImport!=null)pendingImport.onReceiveValue(null);pendingImport=cb;
 try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),IMPORT);}catch(Exception e){pendingImport=null;cb.onReceiveValue(null);message("انتخاب پشتیبان ممکن نیست.");}return true;}
 });
 web.addJavascriptInterface(new Bridge(),"HamrazNative");web.loadUrl(HOME);
 }
 private void message(String t){Toast.makeText(this,t,Toast.LENGTH_LONG).show();}
 private void open(Intent i){try{startActivity(i);}catch(Exception e){message("برنامه مقصد در دسترس نیست.");}}
 private void shareText(String t){open(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,t),"اشتراک‌گذاری ویستا"));}
 private void export(byte[] data,String mime,String name){if(pending!=null){message("ابتدا ذخیره قبلی را تکمیل کنید.");return;}pending=data;try{startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime).putExtra(Intent.EXTRA_TITLE,name),EXPORT);}catch(Exception e){pending=null;message("ذخیره فایل ممکن نشد.");}}
 @Override protected void onActivityResult(int req,int result,Intent data){super.onActivityResult(req,result,data);if(req==IMPORT){ValueCallback<Uri[]> cb=pendingImport;pendingImport=null;if(cb!=null)cb.onReceiveValue(result==RESULT_OK&&data!=null&&data.getData()!=null?new Uri[]{data.getData()}:null);return;}if(req!=EXPORT)return;byte[] content=pending;pending=null;if(result!=RESULT_OK||data==null||data.getData()==null||content==null)return;try(OutputStream out=getContentResolver().openOutputStream(data.getData(),"w")){if(out==null)throw new IOException();out.write(content);message("فایل ذخیره شد.");}catch(Exception e){message("ذخیره فایل ناموفق بود.");}}
 private byte[] decodeImage(String t){if(t==null||t.length()>24000000)throw new IllegalArgumentException();return Base64.decode(t,Base64.DEFAULT);}
 private void shareBackupFile(String encrypted){try{File dir=new File(getCacheDir(),"reports");if(!dir.exists()&&!dir.mkdirs())throw new IOException();File f=File.createTempFile("Vista-backup-",".json",dir);try(FileOutputStream o=new FileOutputStream(f)){o.write(encrypted.getBytes(StandardCharsets.UTF_8));}Uri u=FileProvider.getUriForFile(this,getPackageName()+".files",f);Intent i=new Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM,u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);i.setClipData(ClipData.newRawUri("Vista backup",u));open(Intent.createChooser(i,"ارسال پشتیبان رمزدار به تلگرام یا مقصد دلخواه"));}catch(Exception e){message("ارسال پشتیبان ناموفق بود.");}}
 private android.speech.SpeechRecognizer speech;
 private static final int MIC=64;
 private void speechEvent(String kind,String value){if(web!=null)web.evaluateJavascript("window.vistaSpeechResult && window.vistaSpeechResult("+org.json.JSONObject.quote(kind)+","+org.json.JSONObject.quote(value)+")",null);}
 private void closeSpeech(){if(speech!=null){try{speech.cancel();speech.destroy();}catch(Exception ignored){}speech=null;}}
 private void startSpeech(){
  if(android.os.Build.VERSION.SDK_INT<31||!android.speech.SpeechRecognizer.isOnDeviceRecognitionAvailable(this)){speechEvent("error","تبدیل گفتار آفلاین در این گوشی در دسترس نیست؛ فرمان را تایپ کنید.");return;}
  if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},MIC);return;}
  closeSpeech();
  try{
   speech=android.speech.SpeechRecognizer.createOnDeviceSpeechRecognizer(this);
   speech.setRecognitionListener(new android.speech.RecognitionListener(){
    public void onReadyForSpeech(Bundle b){speechEvent("status","صحبت کنید…");}
    public void onBeginningOfSpeech(){}
    public void onRmsChanged(float r){}
    public void onBufferReceived(byte[] b){}
    public void onEndOfSpeech(){speechEvent("status","در حال تبدیل گفتار به متن…");}
    public void onError(int e){closeSpeech();speechEvent("error",e==12||e==13?"مدل فارسی آفلاین در گوشی آماده نیست. زبان فارسی را در سرویس گفتار گوشی نصب کنید یا فرمان را تایپ کنید.":"گفتار دریافت نشد؛ دوباره تلاش کنید یا فرمان را تایپ کنید.");}
    public void onResults(Bundle b){java.util.ArrayList<String> r=b.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);String t=r==null||r.isEmpty()?"":r.get(0);closeSpeech();speechEvent(t.isEmpty()?"error":"text",t.isEmpty()?"متنی دریافت نشد.":t);}
    public void onPartialResults(Bundle b){}
    public void onEvent(int t,Bundle b){}
   });
   Intent i=new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
   i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
   i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE,"fa-IR");
   i.putExtra(android.speech.RecognizerIntent.EXTRA_PREFER_OFFLINE,true);
   i.putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS,1);
   speechEvent("status","آماده‌سازی میکروفون…");speech.startListening(i);
  }catch(Exception e){closeSpeech();speechEvent("error","گفتار آفلاین قابل اجرا نیست؛ فرمان را تایپ کنید.");}
 }
 @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(r==MIC){if(g.length>0&&g[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)startSpeech();else speechEvent("error","اجازه میکروفون داده نشد؛ فرمان را تایپ کنید.");}}
 @Override protected void onPause(){super.onPause();if(speech!=null){closeSpeech();speechEvent("error","ضبط متوقف شد.");}}
 @Override protected void onDestroy(){closeSpeech();super.onDestroy();}
 private LedgerStore ledger;
 private synchronized LedgerStore ledger(){if(ledger==null)ledger=new LedgerStore(this);return ledger;}
 public class Bridge{
 @JavascriptInterface public String readLedger(){try{return ledger().read();}catch(Exception e){try{return new org.json.JSONObject().put("error",true).put("revision",ledger().currentRevision()).toString();}catch(Exception ignored){return "{\"error\":true}";}}}
 @JavascriptInterface public long writeLedger(long expected,String raw){try{return ledger().write(expected,raw);}catch(Exception e){return -2;}}

 @JavascriptInterface public void startVoice(){runOnUiThread(()->startSpeech());}
 @JavascriptInterface public void stopVoice(){runOnUiThread(()->{closeSpeech();speechEvent("error","ضبط متوقف شد.");});}

 @JavascriptInterface public String licenseStatus(){return VistaLicense.status(MainActivity.this);}
 @JavascriptInterface public boolean licenseAllowed(){return VistaLicense.allowed(MainActivity.this);}
 @JavascriptInterface public boolean activateLicense(String code){return VistaLicense.activate(MainActivity.this,code);}

 @JavascriptInterface public String configureBackup(String raw,String pass,int hour,int minute,boolean daily,String token,String chat){try{BackupEngine.configure(MainActivity.this,raw,pass,hour,minute,daily,token,chat);return "ok";}catch(Exception e){return "error";}}
 @JavascriptInterface public void markBackupDirty(){BackupEngine.markDirty(MainActivity.this);}
 @JavascriptInterface public boolean refreshBackup(String raw){return BackupEngine.refresh(MainActivity.this,raw);}
 @JavascriptInterface public String backupStatus(){return BackupEngine.status(MainActivity.this);}
 @JavascriptInterface public String decryptBackup(String raw,String pass){try{return BackupEngine.decrypt(raw,pass);}catch(Exception e){return "";}}
 @JavascriptInterface public void secureBackup(boolean share){runOnUiThread(()->{try{String raw=BackupEngine.snapshot(MainActivity.this);if(share)shareBackupFile(raw);else export(raw.getBytes(StandardCharsets.UTF_8),"application/json","Vista-encrypted-backup.json");}catch(Exception e){message("ابتدا تنظیم پشتیبان رمزدار را تکمیل کنید.");}});}
 @JavascriptInterface public void disableBackup(){BackupEngine.disable(MainActivity.this);}
 @JavascriptInterface public void backupNow(){BackupEngine.sendNow(MainActivity.this);}

 @JavascriptInterface public void share(String t){runOnUiThread(()->shareText(t));}
 @JavascriptInterface public void saveBackup(String t){runOnUiThread(()->export(t.getBytes(StandardCharsets.UTF_8),"application/json","Vista-backup.json"));}
 @JavascriptInterface public void external(String url){runOnUiThread(()->{try{Uri u=Uri.parse(url);if("https".equals(u.getScheme())&&"wa.me".equals(u.getHost()))open(new Intent(Intent.ACTION_VIEW,u));else if("sms".equals(u.getScheme()))open(new Intent(Intent.ACTION_SENDTO,u));else message("لینک غیرمجاز است.");}catch(Exception e){message("لینک معتبر نیست.");}});}
 @JavascriptInterface public void business(String phone,String t){runOnUiThread(()->{if(!phone.matches("[0-9]{7,15}")){message("شماره معتبر نیست.");return;}open(new Intent(Intent.ACTION_VIEW,Uri.parse("https://wa.me/"+phone+"?text="+Uri.encode(t))).setPackage("com.whatsapp.w4b"));});}
 @JavascriptInterface public void shareImage(String encoded){runOnUiThread(()->{try{File dir=new File(getCacheDir(),"reports");if(!dir.exists()&&!dir.mkdirs())throw new IOException();File f=File.createTempFile("Vista-",".png",dir);try(FileOutputStream out=new FileOutputStream(f)){out.write(decodeImage(encoded));}Uri uri=FileProvider.getUriForFile(MainActivity.this,getPackageName()+".files",f);Intent i=new Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);i.setClipData(ClipData.newRawUri("Vista",uri));open(Intent.createChooser(i,"ارسال تصویر ویستا"));}catch(Exception e){message("ارسال تصویر ناموفق بود.");}});}
 @JavascriptInterface public void saveImage(String encoded){runOnUiThread(()->{try{export(decodeImage(encoded),"image/png","Vista-report.png");}catch(Exception e){message("تصویر معتبر نیست.");}});}
 @JavascriptInterface public void printStatement(){runOnUiThread(()->{try{PrintManager pm=(PrintManager)getSystemService(PRINT_SERVICE);pm.print("Vista",web.createPrintDocumentAdapter("Vista"),null);}catch(Exception e){message("چاپ در دسترس نیست.");}});}
 }
}

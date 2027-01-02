package af.hamraz.accounting;
import android.content.*;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import android.util.Base64;
import androidx.work.*;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.TimeUnit;
import javax.crypto.*;
import javax.crypto.spec.*;

public final class BackupEngine {
 private static final String PREF="vista_backup", ALIAS="vista_backup_config_v1", WORK="vista_nightly_backup";
 private static final int ITER=210000, LEGACY_MAX=20*1024*1024, MAX=32*1024*1024, ENVELOPE_MAX=48*1024*1024;
 private static final Object LOCK=new Object();
 private static SharedPreferences prefs(Context c){return c.getSharedPreferences(PREF,Context.MODE_PRIVATE);}
 private static byte[] utf(String s){return s.getBytes(StandardCharsets.UTF_8);}
 private static String b64(byte[] b){return Base64.encodeToString(b,Base64.NO_WRAP);}
 private static byte[] dec(String s){return Base64.decode(s,Base64.DEFAULT);}
 private static byte[] random(int n){byte[] b=new byte[n];new SecureRandom().nextBytes(b);return b;}
 private static SecretKey deviceKey() throws Exception{
  KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
  if(!ks.containsAlias(ALIAS)){KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
   g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build());g.generateKey();}
  return (SecretKey)ks.getKey(ALIAS,null);
 }
 private static String seal(JSONObject j)throws Exception{Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,deviceKey());return b64(c.getIV())+"."+b64(c.doFinal(utf(j.toString())));}
 private static JSONObject config(Context c)throws Exception{String s=prefs(c).getString("config","");if(s.isEmpty())return null;String[] parts=s.split("\\.",2);Cipher ci=Cipher.getInstance("AES/GCM/NoPadding");ci.init(Cipher.DECRYPT_MODE,deviceKey(),new GCMParameterSpec(128,dec(parts[0])));return new JSONObject(new String(ci.doFinal(dec(parts[1])),StandardCharsets.UTF_8));}
 private static SecretKey derived(String password,byte[] salt)throws Exception{
  PBEKeySpec spec=new PBEKeySpec(password.toCharArray(),salt,ITER,256);
  try{return new SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(),"AES");}finally{spec.clearPassword();}
 }
 private static final byte[] AAD=utf("VISTA-BACKUP-3"), AAD4=utf("VISTA-BACKUP-4-GZIP");
 private static byte[] zip(byte[] raw)throws IOException{ByteArrayOutputStream out=new ByteArrayOutputStream();try(java.util.zip.GZIPOutputStream z=new java.util.zip.GZIPOutputStream(out)){z.write(raw);}return out.toByteArray();}
 private static byte[] unzip(byte[] raw)throws IOException{ByteArrayOutputStream out=new ByteArrayOutputStream();try(java.util.zip.GZIPInputStream z=new java.util.zip.GZIPInputStream(new ByteArrayInputStream(raw))){byte[] b=new byte[32768];int n;while((n=z.read(b))!=-1){if(out.size()>MAX-n)throw new IOException("Backup exceeds limit");out.write(b,0,n);}}return out.toByteArray();}
 public static String encrypt(String raw,String password)throws Exception{
  if(Build.VERSION.SDK_INT<26)throw new IllegalArgumentException("Android 8+ required");
  byte[] data=utf(raw);if(data.length>MAX)throw new IllegalArgumentException("size");
  boolean compressed=data.length>LEGACY_MAX;byte[] payload=compressed?zip(data):data;
  byte[] salt=random(16),iv=random(12);Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,derived(password,salt),new GCMParameterSpec(128,iv));c.updateAAD(compressed?AAD4:AAD);
  return new JSONObject().put("version",compressed?4:3).put("format","vista-encrypted").put("kdf","PBKDF2-HMAC-SHA256").put("iterations",ITER).put("salt",b64(salt)).put("iv",b64(iv)).put("data",b64(c.doFinal(payload))).toString();
 }
 public static String decrypt(String envelope,String password)throws Exception{
  if(envelope.length()>ENVELOPE_MAX)throw new IllegalArgumentException("size");
  JSONObject j=new JSONObject(envelope);int version=j.getInt("version");if((version!=3&&version!=4)||!"vista-encrypted".equals(j.getString("format"))||!"PBKDF2-HMAC-SHA256".equals(j.getString("kdf"))||j.getInt("iterations")!=ITER)throw new IllegalArgumentException("format");
  byte[] salt=dec(j.getString("salt")),iv=dec(j.getString("iv"));if(salt.length!=16||iv.length!=12)throw new IllegalArgumentException("size");
  Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,derived(password,salt),new GCMParameterSpec(128,iv));c.updateAAD(version==4?AAD4:AAD);
  byte[] plain=c.doFinal(dec(j.getString("data")));if(version==4)plain=unzip(plain);else if(plain.length>LEGACY_MAX)throw new IllegalArgumentException("size");
  return new String(plain,StandardCharsets.UTF_8);
 }
 private static File dir(Context c)throws IOException{File d=new File(c.getFilesDir(),"encrypted_backups");if(!d.exists()&&!d.mkdirs())throw new IOException();return d;}
 private static void write(File f,byte[] b)throws IOException{AtomicFile a=new AtomicFile(f);FileOutputStream o=a.startWrite();try{o.write(b);a.finishWrite(o);}catch(IOException e){a.failWrite(o);throw e;}}
 private static byte[] read(File f)throws IOException{return new AtomicFile(f).readFully();}
 private static File latest(Context c)throws IOException{return new File(dir(c),"latest.json");}
 public static String configure(Context c,String raw,String password,int hour,int minute,boolean daily,String token,String chat)throws Exception{
  synchronized(LOCK){
   if(Build.VERSION.SDK_INT<26)throw new IllegalArgumentException("Android 8+ required");
   if(password.length()<12||password.length()>200||hour<0||hour>23||minute<0||minute>59)throw new IllegalArgumentException("password/time");
   token=token.trim();chat=chat.trim();
   if(!(token.isEmpty()&&chat.isEmpty())&&(!daily||!token.matches("[0-9]{5,16}:[A-Za-z0-9_-]{20,100}")||!chat.matches("(-?[0-9]{1,20}|@[A-Za-z0-9_]{5,32})")))throw new IllegalArgumentException("telegram");
   String encrypted=encrypt(raw,password);JSONObject j=new JSONObject().put("password",password).put("hour",hour).put("minute",minute).put("daily",daily).put("token",token).put("chat",chat);
   String sealed=seal(j);write(latest(c),utf(encrypted));if(!prefs(c).edit().putString("config",sealed).putBoolean("stale",false).remove("last").remove("lastTime").putString("status","ready").commit())throw new IOException();
   WorkManager wm=WorkManager.getInstance(c);
   if(daily)wm.enqueueUniquePeriodicWork(WORK,ExistingPeriodicWorkPolicy.UPDATE,new PeriodicWorkRequest.Builder(NightlyWorker.class,15,TimeUnit.MINUTES).build());else wm.cancelUniqueWork(WORK);
   return encrypted;
  }
 }
 public static void markDirty(Context c){synchronized(LOCK){if(prefs(c).contains("config"))prefs(c).edit().putBoolean("stale",true).commit();}}
 public static boolean refresh(Context c,String raw){
  synchronized(LOCK){try{JSONObject j=config(c);if(j==null)return true;write(latest(c),utf(encrypt(raw,j.getString("password"))));prefs(c).edit().putBoolean("stale",false).apply();return true;}catch(Exception e){prefs(c).edit().putBoolean("stale",true).apply();return false;}}
 }
 public static String snapshot(Context c)throws Exception{synchronized(LOCK){if(config(c)==null||prefs(c).getBoolean("stale",false))throw new IOException();return new String(read(latest(c)),StandardCharsets.UTF_8);}}
 public static String status(Context c){synchronized(LOCK){try{JSONObject j=config(c);if(j==null)return "{}";return new JSONObject().put("configured",true).put("daily",j.getBoolean("daily")).put("hour",j.getInt("hour")).put("minute",j.getInt("minute")).put("telegram",!j.getString("token").isEmpty()).put("status",prefs(c).getString("status","ready")).put("lastTime",prefs(c).getLong("lastTime",0)).put("stale",prefs(c).getBoolean("stale",false)).toString();}catch(Exception e){return "{\"error\":true}";}}}
 public static void disable(Context c){synchronized(LOCK){WorkManager.getInstance(c).cancelUniqueWork(WORK);prefs(c).edit().clear().commit();try{latest(c).delete();}catch(Exception ignored){}}}
 public static void sendNow(Context c){WorkManager.getInstance(c).enqueueUniqueWork("vista_backup_now",ExistingWorkPolicy.KEEP,new OneTimeWorkRequest.Builder(NightlyWorker.class).setInputData(new Data.Builder().putBoolean("force",true).build()).build());}
 public static class NightlyWorker extends Worker {
  public NightlyWorker(Context c,WorkerParameters p){super(c,p);}
  @Override public Result doWork(){Context c=getApplicationContext();String day,token,chat,configId;byte[] data;
   try{synchronized(LOCK){
    JSONObject j=config(c);if(j==null||!j.getBoolean("daily"))return Result.success();
    Calendar now=Calendar.getInstance();day=new SimpleDateFormat("yyyy-MM-dd",Locale.US).format(now.getTime());boolean force=getInputData().getBoolean("force",false);
    if(!force&&(now.get(Calendar.HOUR_OF_DAY)*60+now.get(Calendar.MINUTE)<j.getInt("hour")*60+j.getInt("minute")||day.equals(prefs(c).getString("last",""))))return Result.success();
    if(prefs(c).getBoolean("stale",false)){prefs(c).edit().putString("status","stale").apply();return Result.success();}
    data=read(latest(c));File d=dir(c);write(new File(d,"night-"+day+".json"),data);
    File[] old=d.listFiles((f,n)->n.startsWith("night-")&&n.endsWith(".json"));if(old!=null){Arrays.sort(old,Comparator.comparing(File::getName));for(int i=0;i<old.length-14;i++)old[i].delete();}
    token=j.getString("token");chat=j.getString("chat");configId=prefs(c).getString("config","");
   }
   if(isStopped())return Result.success();
   if(!token.isEmpty())sendTelegram(token,chat,data,day);
   synchronized(LOCK){if(configId.equals(prefs(c).getString("config","")))prefs(c).edit().putString("last",day).putLong("lastTime",System.currentTimeMillis()).putString("status",token.isEmpty()?"local":"sent").apply();}
   return Result.success();
   }catch(Exception e){prefs(c).edit().putString("status","failed").apply();return Result.retry();}
  }
 }
 private static void sendTelegram(String token,String chat,byte[] data,String day)throws Exception{
  String boundary="Vista"+UUID.randomUUID().toString().replace("-","");
  URL url=new URL("https://api.telegram.org/bot"+token+"/sendDocument");HttpURLConnection h=(HttpURLConnection)url.openConnection();h.setInstanceFollowRedirects(false);h.setConnectTimeout(20000);h.setReadTimeout(30000);h.setRequestMethod("POST");h.setDoOutput(true);h.setRequestProperty("Content-Type","multipart/form-data; boundary="+boundary);
  byte[] pre=utf("--"+boundary+"\r\nContent-Disposition: form-data; name=\"chat_id\"\r\n\r\n"+chat+"\r\n--"+boundary+"\r\nContent-Disposition: form-data; name=\"document\"; filename=\"Vista-"+day+".json\"\r\nContent-Type: application/json\r\n\r\n");
  byte[] post=utf("\r\n--"+boundary+"--\r\n");h.setFixedLengthStreamingMode(pre.length+data.length+post.length);
  try{try(OutputStream o=h.getOutputStream()){o.write(pre);o.write(data);o.write(post);}if(h.getResponseCode()!=200)throw new IOException("Telegram request failed");try(InputStream in=h.getInputStream()){ByteArrayOutputStream b=new ByteArrayOutputStream();byte[] buf=new byte[2048];int n;while((n=in.read(buf))!=-1){if(b.size()+n>1024*1024)throw new IOException();b.write(buf,0,n);}if(!new JSONObject(b.toString("UTF-8")).optBoolean("ok",false))throw new IOException();}}finally{h.disconnect();}
 }
}

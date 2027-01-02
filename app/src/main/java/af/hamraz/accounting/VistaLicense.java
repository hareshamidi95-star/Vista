package af.hamraz.accounting;
import android.content.*;
import android.provider.Settings;
import android.util.Base64;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.util.Locale;
public final class VistaLicense {
 private static final long DAY=86400000L, TRIAL=14*DAY;
 private static final String PUB="MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEAK8S09IQllk+VKwYf/nUglJQneUb/uG6MBmYelV/wSo+vkbTnjAcVFpNVRlz4tWg5g9zad2s/6IrczxK50INAg==";
 private static final Object LOCK=new Object();
 private static SharedPreferences prefs(Context c){return c.getSharedPreferences("vista_license_v1",Context.MODE_PRIVATE);}
 static String device(Context c)throws Exception{
  String a=Settings.Secure.getString(c.getContentResolver(),Settings.Secure.ANDROID_ID);
  if(a==null||a.isEmpty())throw new IllegalStateException("device");
  byte[] h=MessageDigest.getInstance("SHA-256").digest(("VISTA1|"+c.getPackageName()+"|"+a).getBytes(StandardCharsets.UTF_8));
  StringBuilder b=new StringBuilder();for(int i=0;i<12;i++)b.append(String.format(Locale.US,"%02X",h[i]&255));return b.toString();
 }
 static long verify(String code,String device)throws Exception{
  if(code==null||code.length()>512)throw new IllegalArgumentException();
  String[] p=code.trim().split("\\.",-1);
  if(p.length!=3||!"V1".equals(p[0])||!p[1].matches("[0-9]{1,16}")||!p[2].matches("[A-Za-z0-9_-]{50,150}"))throw new IllegalArgumentException();
  long end=Long.parseLong(p[1]);if(end<0||end>4102444800000L)throw new IllegalArgumentException();
  PublicKey pk=KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(Base64.decode(PUB,Base64.DEFAULT)));
  Signature v=Signature.getInstance("SHA256withECDSA");v.initVerify(pk);v.update(("VISTA1|"+device+"|"+end).getBytes(StandardCharsets.UTF_8));
  if(!v.verify(Base64.decode(p[2],Base64.URL_SAFE|Base64.NO_WRAP|Base64.NO_PADDING)))throw new SecurityException();
  return end;
 }
 public static String status(Context c){synchronized(LOCK){try{
  SharedPreferences p=prefs(c);long now=System.currentTimeMillis(),start=p.getLong("start",0),seen=p.getLong("seen",0);
  if(start==0){start=now;if(!p.edit().putLong("start",start).putLong("seen",now).commit())throw new IllegalStateException();}
  boolean rollback=now+300000L<seen;if(now>seen&&!p.edit().putLong("seen",now).commit())throw new IllegalStateException();
  String dev=device(c),code=p.getString("code","");long expiry=start+TRIAL;boolean valid=false;String type="trial";
  if(!code.isEmpty()){try{expiry=verify(code,dev);type=expiry==0?"permanent":"annual";valid=expiry==0||(!rollback&&now<expiry);}catch(Exception e){type="invalid";}}
  else valid=!rollback&&now<expiry;
  if(rollback&&expiry!=0)type="clock";
  return new JSONObject().put("device",dev).put("allowed",valid).put("type",type).put("expiry",expiry).put("remaining",expiry==0?0:Math.max(0,(expiry-now+DAY-1)/DAY)).toString();
 }catch(Exception e){return "{\"allowed\":false,\"type\":\"error\"}";}}}
 public static boolean allowed(Context c){try{return new JSONObject(status(c)).optBoolean("allowed",false);}catch(Exception e){return false;}}
 public static boolean activate(Context c,String code){synchronized(LOCK){try{long end=verify(code,device(c));long now=System.currentTimeMillis();if(end!=0&&(end<=now||now+300000L<prefs(c).getLong("seen",0)))return false;String current=prefs(c).getString("code","");if(!current.isEmpty()){try{long prior=verify(current,device(c));if(prior==0&&end!=0)return false;if(prior>now&&end!=0&&end<prior)return false;}catch(Exception ignored){}}
 return prefs(c).edit().putString("code",code.trim()).commit();}catch(Exception e){return false;}}}
}

package af.vista.owner;
import android.app.Activity;
import android.os.Bundle;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.*;
import android.widget.*;
import android.text.InputType;
import android.util.Base64;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import org.json.JSONObject;
import java.util.Arrays;
import java.util.Locale;

public class OwnerActivity extends Activity {
 private static final String PUBLIC_KEY="MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEAK8S09IQllk+VKwYf/nUglJQneUb/uG6MBmYelV/wSo+vkbTnjAcVFpNVRlz4tWg5g9zad2s/6IrczxK50INAg==";
 private static final int IMPORT=42,NAVY=0xff153b53;
 private EditText password,device,result; private Spinner plan; private TextView status,keyStatus; private Button issue,copy,share; private LinearLayout body; private String envelope="";
 private android.content.SharedPreferences prefs(){return getSharedPreferences("owner",MODE_PRIVATE);}
 private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
 private TextView label(String t,int size){TextView v=new TextView(this);v.setText(t);v.setTextSize(size);v.setTextColor(NAVY);v.setPadding(0,dp(12),0,dp(4));body.addView(v);return v;}
 private EditText field(String hint,int type){EditText e=new EditText(this);e.setHint(hint);e.setInputType(type);e.setTextDirection(View.TEXT_DIRECTION_LTR);e.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);e.setTextSize(16);e.setSingleLine(true);body.addView(e,new LinearLayout.LayoutParams(-1,-2));return e;}
 private Button button(String title,View.OnClickListener action){Button b=new Button(this);b.setText(title);b.setAllCaps(false);b.setTextColor(Color.WHITE);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(NAVY));b.setOnClickListener(action);body.addView(b,new LinearLayout.LayoutParams(-1,dp(54)));return b;}
 @Override public void onCreate(Bundle b){super.onCreate(b);getWindow().setStatusBarColor(NAVY);getWindow().setNavigationBarColor(NAVY);ScrollView scroll=new ScrollView(this);body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(20),dp(16),dp(20),dp(24));body.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);body.setBackgroundColor(0xfff2f5f7);scroll.addView(body);setContentView(scroll);
 TextView title=label("ویستا | پنل فروش",25);title.setTypeface(null,Typeface.BOLD);label("صدور کد آفلاین فقط برای صاحب ویستا. کلید و رمز خصوصی را برای مشتری نفرستید.",14);
 envelope=prefs().getString("encrypted_key","");keyStatus=label("",14);refreshKey();
 button("انتخاب فایل کلید خصوصی (.vkey)",v->{try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),IMPORT);}catch(Exception e){status.setText("انتخاب فایل ممکن نیست.");}});
 label("رمز خصوصی پنل",15);password=field("رمز فایل کلید",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
 label("شناسه موبایل مشتری",15);device=field("۲۴ رقم شناسه از تنظیمات ویستا",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);device.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(48)});
 label("مدت اعتبار",15);plan=new Spinner(this);ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"یک‌ساله (۳۶۵ روز)","دائمی"});plan.setAdapter(adapter);body.addView(plan,new LinearLayout.LayoutParams(-1,dp(48)));
 issue=button("تولید کد فعال‌سازی",v->generate());status=label("",14);
 label("کد ارسالی به مشتری",15);result=new EditText(this);result.setTextDirection(View.TEXT_DIRECTION_LTR);result.setTextIsSelectable(true);result.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);result.setKeyListener(null);result.setMinLines(3);body.addView(result,new LinearLayout.LayoutParams(-1,-2));
 copy=button("کپی کد",v->{String s=result.getText().toString();if(s.isEmpty())return;((ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Vista license",s));status.setText("کد کپی شد.");});
 share=button("ارسال کد به واتساپ / تلگرام",v->{String s=result.getText().toString();if(s.isEmpty())return;startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,s),"ارسال کد ویستا"));});
 copy.setEnabled(false);share.setEnabled(false);label("مشتری: تنظیمات ویستا ← فعال‌سازی ← وارد کردن کد. کلید رمزدار و رمز را در محل جداگانه پشتیبان بگیرید.",13);}
 private void refreshKey(){keyStatus.setText(envelope.isEmpty()?"ابتدا فایل کلید را وارد کنید.":"فایل کلید رمزدار وارد شده است.");}
 @Override protected void onActivityResult(int req,int res,Intent d){super.onActivityResult(req,res,d);if(req!=IMPORT||res!=RESULT_OK||d==null||d.getData()==null)return;try(InputStream in=getContentResolver().openInputStream(d.getData())){if(in==null)throw new IOException();ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1){out.write(buf,0,n);if(out.size()>16000)throw new IOException();}String s=new String(out.toByteArray(),StandardCharsets.UTF_8);parse(s);if(!prefs().edit().putString("encrypted_key",s).commit())throw new IOException();envelope=s;refreshKey();status.setText("کلید رمزدار ذخیره شد.");}catch(Exception e){status.setText("فایل کلید معتبر نیست.");}}
 private static byte[] decode(String s){return Base64.decode(s,Base64.DEFAULT);}
 private static JSONObject parse(String s)throws Exception{JSONObject j=new JSONObject(s);if(!"vista-owner-v1".equals(j.getString("format"))||j.getInt("iterations")!=240000||decode(j.getString("salt")).length!=16||decode(j.getString("iv")).length!=12||decode(j.getString("data")).length>2048||decode(j.getString("data")).length<64)throw new GeneralSecurityException();return j;}
 private static String sign(String env,char[] pass,String dev,long end)throws Exception{JSONObject j=parse(env);PBEKeySpec spec=new PBEKeySpec(pass,decode(j.getString("salt")),240000,256);byte[] key=null,pk=null;try{key=SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,decode(j.getString("iv"))));c.updateAAD("VISTA-OWNER-V1".getBytes(StandardCharsets.UTF_8));pk=c.doFinal(decode(j.getString("data")));PrivateKey privateKey=KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(pk));byte[] msg=("VISTA1|"+dev+"|"+end).getBytes(StandardCharsets.UTF_8);Signature signer=Signature.getInstance("SHA256withECDSA");signer.initSign(privateKey);signer.update(msg);byte[] sig=signer.sign();PublicKey publicKey=KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(decode(PUBLIC_KEY)));Signature verifier=Signature.getInstance("SHA256withECDSA");verifier.initVerify(publicKey);verifier.update(msg);if(!verifier.verify(sig))throw new GeneralSecurityException("key mismatch");return "V1."+end+"."+Base64.encodeToString(sig,Base64.URL_SAFE|Base64.NO_WRAP|Base64.NO_PADDING);}finally{spec.clearPassword();if(key!=null)Arrays.fill(key,(byte)0);if(pk!=null)Arrays.fill(pk,(byte)0);Arrays.fill(pass,'\0');}}
 private void generate(){String dev=device.getText().toString().trim().replaceAll("[\\s-]","").toUpperCase(Locale.US);if(envelope.isEmpty()){status.setText("کلید خصوصی را وارد کنید.");return;}if(!dev.matches("[0-9A-F]{24}")){status.setText("شناسه باید ۲۴ رقم معتبر باشد.");return;}char[] pass=password.getText().toString().toCharArray();if(pass.length==0){status.setText("رمز خصوصی را وارد کنید.");return;}password.setText("");String env=envelope;long end=plan.getSelectedItemPosition()==1?0:System.currentTimeMillis()+365L*86400000L;issue.setEnabled(false);copy.setEnabled(false);share.setEnabled(false);result.setText("");status.setText("تولید کد...");new Thread(()->{try{String code=sign(env,pass,dev,end);runOnUiThread(()->{result.setText(code);status.setText("کد آماده ارسال است.");copy.setEnabled(true);share.setEnabled(true);issue.setEnabled(true);});}catch(Exception e){Arrays.fill(pass,'\0');runOnUiThread(()->{status.setText("رمز اشتباه است یا کلید با نسخه ویستا مطابقت ندارد.");issue.setEnabled(true);});}}).start();}
}

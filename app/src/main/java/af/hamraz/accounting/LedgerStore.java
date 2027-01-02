package af.hamraz.accounting;
import android.content.Context;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.json.JSONObject;

/** Atomic, revision-checked local ledger snapshots. Chunks avoid CursorWindow's per-row limit. */
public final class LedgerStore extends SQLiteOpenHelper {
 private static final int CHUNK=32768;
 LedgerStore(Context c){super(c.getApplicationContext(),"vista_ledger.db",null,1);}
 @Override public void onConfigure(SQLiteDatabase d){super.onConfigure(d);d.execSQL("PRAGMA synchronous=FULL");}
 @Override public void onCreate(SQLiteDatabase d){
  d.execSQL("CREATE TABLE ledger_meta (id INTEGER PRIMARY KEY CHECK(id=1), revision INTEGER NOT NULL, chars INTEGER NOT NULL, sha TEXT NOT NULL)");
  d.execSQL("CREATE TABLE ledger_chunks (seq INTEGER PRIMARY KEY, data TEXT NOT NULL)");
 }
 @Override public void onUpgrade(SQLiteDatabase d,int oldVersion,int newVersion){throw new IllegalStateException("Unsupported ledger schema");}
 private static String hash(String raw)throws Exception{
  byte[] h=MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
  StringBuilder b=new StringBuilder(64);for(byte v:h){int n=v&255;b.append(Character.forDigit(n>>>4,16));b.append(Character.forDigit(n&15,16));}return b.toString();
 }
 private static long revision(SQLiteDatabase d){try(Cursor c=d.rawQuery("SELECT revision FROM ledger_meta WHERE id=1",null)){return c.moveToFirst()?c.getLong(0):0;}}
 public synchronized long currentRevision(){return revision(getReadableDatabase());}
 public synchronized String read()throws Exception{
  SQLiteDatabase d=getReadableDatabase();d.beginTransaction();
  try{
   long rev;int chars;String sha;
   try(Cursor c=d.rawQuery("SELECT revision,chars,sha FROM ledger_meta WHERE id=1",null)){
    if(!c.moveToFirst()){try(Cursor q=d.rawQuery("SELECT COUNT(*) FROM ledger_chunks",null)){if(!q.moveToFirst()||q.getLong(0)!=0)throw new IllegalStateException("Missing ledger metadata");}d.setTransactionSuccessful();return new JSONObject().put("revision",0).put("raw",JSONObject.NULL).toString();}
    rev=c.getLong(0);chars=c.getInt(1);sha=c.getString(2);
   }
   if(rev<=0||chars<2)throw new IllegalStateException("Invalid ledger metadata");
   StringBuilder b=new StringBuilder(Math.min(chars,1048576));int i=0;
   try(Cursor c=d.rawQuery("SELECT seq,data FROM ledger_chunks ORDER BY seq",null)){while(c.moveToNext()){if(c.getInt(0)!=i++)throw new IllegalStateException("Missing ledger chunk");b.append(c.getString(1));if(b.length()>chars)throw new IllegalStateException("Ledger length mismatch");}}
   String raw=b.toString();if(raw.length()!=chars||!hash(raw).equals(sha))throw new IllegalStateException("Ledger checksum mismatch");
   String out=new JSONObject().put("revision",rev).put("raw",raw).toString();d.setTransactionSuccessful();return out;
  }finally{d.endTransaction();}
 }
 public synchronized long write(long expected,String raw)throws Exception{
  if(expected<0||raw==null||raw.length()<2)throw new IllegalArgumentException("Invalid snapshot");
  JSONObject data=new JSONObject(raw);
  data.getJSONArray("customers");data.getJSONArray("tx");data.getJSONArray("currencies");
  String sha=hash(raw);SQLiteDatabase d=getWritableDatabase();d.beginTransaction();
  try{
   if(revision(d)!=expected)return -1;
   int seq=0;
   for(int start=0;start<raw.length();){
    int end=Math.min(raw.length(),start+CHUNK);if(end<raw.length()&&Character.isHighSurrogate(raw.charAt(end-1)))end--;
    String part=raw.substring(start,end);String current=null;
    try(Cursor c=d.rawQuery("SELECT data FROM ledger_chunks WHERE seq=?",new String[]{Integer.toString(seq)})){if(c.moveToFirst())current=c.getString(0);}
    if(!part.equals(current)){ContentValues v=new ContentValues();v.put("seq",seq);v.put("data",part);if(d.insertWithOnConflict("ledger_chunks",null,v,SQLiteDatabase.CONFLICT_REPLACE)==-1)throw new IllegalStateException("Ledger write failed");}
    seq++;start=end;
   }
   d.delete("ledger_chunks","seq>=?",new String[]{Integer.toString(seq)});
   if(expected==Long.MAX_VALUE)throw new IllegalStateException("Revision overflow");long next=expected+1;ContentValues m=new ContentValues();m.put("id",1);m.put("revision",next);m.put("chars",raw.length());m.put("sha",sha);if(d.insertWithOnConflict("ledger_meta",null,m,SQLiteDatabase.CONFLICT_REPLACE)==-1)throw new IllegalStateException("Ledger metadata write failed");
   d.setTransactionSuccessful();return next;
  }finally{d.endTransaction();}
 }
}

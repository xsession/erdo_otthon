package hu.codelayer.foresthome;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class Store extends SQLiteOpenHelper {
    private final Context appContext;
    Store(Context context) { super(context, "foresthome.db", null, 7); appContext=context.getApplicationContext(); }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE sources (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, url TEXT NOT NULL UNIQUE, type TEXT NOT NULL, enabled INTEGER NOT NULL DEFAULT 1, last_sync INTEGER DEFAULT 0, status TEXT DEFAULT 'Még nem frissült')");
        db.execSQL("CREATE TABLE listings (url TEXT PRIMARY KEY, source_id INTEGER NOT NULL, title TEXT, district TEXT, kind TEXT, price INTEGER, area REAL, rooms REAL, forest TEXT, walk_minutes INTEGER, evidence TEXT, active_at TEXT, description TEXT, first_seen INTEGER, last_seen INTEGER, saved INTEGER DEFAULT 0, ignored INTEGER DEFAULT 0, FOREIGN KEY(source_id) REFERENCES sources(id))");
        addFeatureColumns(db);
        addMapColumns(db);
        addLocationColumns(db);
        seedSources(db);
    }
    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if(oldVersion<2) seedSources(db);
        if(oldVersion<3) addFeatureColumns(db);
        if(oldVersion<4) addMapColumns(db);
        if(oldVersion<5) addLocationColumns(db);
        if(oldVersion<6) db.execSQL("ALTER TABLE listings ADD COLUMN ignored INTEGER NOT NULL DEFAULT 0");
        if(oldVersion<7) seedSources(db);
    }
    private void addFeatureColumns(SQLiteDatabase db) {
        db.execSQL("ALTER TABLE listings ADD COLUMN heating TEXT");
        for(String column:new String[]{"air_conditioning","furnished","storage","terrace","garden_view"})
            db.execSQL("ALTER TABLE listings ADD COLUMN "+column+" INTEGER");
    }
    private void addMapColumns(SQLiteDatabase db) {
        db.execSQL("ALTER TABLE listings ADD COLUMN latitude REAL");
        db.execSQL("ALTER TABLE listings ADD COLUMN longitude REAL");
        db.execSQL("ALTER TABLE listings ADD COLUMN location_label TEXT");
    }
    private void addLocationColumns(SQLiteDatabase db) {
        db.execSQL("ALTER TABLE listings ADD COLUMN location_precision TEXT");
        db.execSQL("ALTER TABLE listings ADD COLUMN location_bounds TEXT");
        db.execSQL("ALTER TABLE listings ADD COLUMN location_address TEXT");
    }
    private void seedSources(SQLiteDatabase db) {
        for(String[] source:new String[][] {
                {"Költözzbe · kiadó lakás","https://koltozzbe.hu/kiado-lakas-alberlet-budapest?p2=250000&a1=60&r1=3","koltozzbe"},
                {"Költözzbe · kiadó ház","https://koltozzbe.hu/kiado-haz-alberlet-budapest?p2=250000&a1=60&r1=3","koltozzbe"},
                {"Költözzbe · eladó lakás","https://koltozzbe.hu/elado-lakas-budapest?p2=80000000&a1=60&r1=3","koltozzbe"},
                {"ingatlan.com · Budapest kiadó","https://ingatlan.com/budapest/kiado","portal"},
                {"Zenga · Budapest kiadó","https://www.zenga.hu/budapest+kiado+ingatlan","portal"},
                {"Jófogás · Budapest ingatlan","https://ingatlan.jofogas.hu/budapest/ingatlan?q=kiado","portal"},
                {"megveszLAK · Budapest kiadó lakás","https://megveszlak.hu/kiado-lakas-budapest","portal"},
                {"Albérlet.hu · Budapest","https://www.alberlet.hu/kiado_alberlet/budapest","portal"},
                {"Otthontérkép · Budapest kiadó","https://otthonterkep.hu/kiado+ingatlan/budapest","portal"},
                {"Ingatlanok.hu · Budapest kiadó lakás","https://ingatlanok.hu/kiado/lakas/budapest","portal"},
                {"megveszLAK · Budapest albérlet 250 ezer alatt","https://megveszlak.hu/alberlet-budapest-250ezerig","portal"},
                {"megveszLAK · Budapest albérlet tulajdonostól","https://megveszlak.hu/alberlet-budapest-maganszemelytol","portal"},
                {"megveszLAK · Olcsó albérlet Budapest","https://megveszlak.hu/olcso-alberlet-budapest","portal"},
                {"megveszLAK · XVII. kerület albérlet","https://megveszlak.hu/alberlet-budapest-xvii-kerulet","portal"},
                {"megveszLAK · Vecsés albérlet","https://megveszlak.hu/alberlet-vecses","portal"},
                {"megveszLAK · Gyál albérlet","https://megveszlak.hu/alberlet-gyal","portal"},
                {"megveszLAK · Üllő albérlet","https://megveszlak.hu/alberlet-ullo","portal"},
                {"megveszLAK · Gyömrő albérlet","https://megveszlak.hu/alberlet-gyomro","portal"},
                {"megveszLAK · Monor albérlet","https://megveszlak.hu/alberlet-monor","portal"}
        }) {
            ContentValues v=new ContentValues();v.put("name",source[0]);v.put("url",source[1]);v.put("type",source[2]);
            db.insertWithOnConflict("sources",null,v,SQLiteDatabase.CONFLICT_IGNORE);
        }
    }

    synchronized void restoreAutomaticSourcesForUpgrade() {
        SQLiteDatabase db=getWritableDatabase();
        seedSources(db);
        ContentValues values=new ContentValues();values.put("enabled",1);values.put("last_sync",0);values.put("status","Újraengedélyezve · frissítés indul");
        db.update("sources",values,"type NOT IN ('facebook','manual')",null);
    }

    synchronized JSONObject snapshot() throws JSONException {
        JSONObject out = new JSONObject(); JSONArray sources = new JSONArray(), listings = new JSONArray();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT id,name,url,type,enabled,last_sync,status FROM sources ORDER BY id DESC", null)) {
            while(c.moveToNext()) sources.put(new JSONObject().put("id",c.getInt(0)).put("name",c.getString(1)).put("url",c.getString(2)).put("type",c.getString(3)).put("enabled",c.getInt(4)==1).put("lastSync",c.getLong(5)).put("status",c.getString(6)));
        }
        CrimeData crime=CrimeData.get(appContext);
        NearbyData nearby=NearbyData.get(appContext);
        out.put("crimeData",crime==null?JSONObject.NULL:crime.metadata());
        out.put("nearbyData",nearby==null?JSONObject.NULL:nearby.metadata());
        try (Cursor c = getReadableDatabase().rawQuery("SELECT url,source_id,title,district,kind,price,area,rooms,forest,walk_minutes,evidence,active_at,description,first_seen,last_seen,saved,heating,air_conditioning,furnished,storage,terrace,garden_view,latitude,longitude,location_label,location_precision,location_bounds,location_address,ignored FROM listings ORDER BY first_seen DESC LIMIT 1000", null)) {
            while(c.moveToNext()) {
                JSONObject item = new JSONObject().put("url",c.getString(0)).put("sourceId",c.getInt(1)).put("title",c.getString(2)).put("district",c.getString(3)).put("kind",c.getString(4)).put("priceHuf",c.isNull(5)?JSONObject.NULL:c.getLong(5)).put("areaM2",c.isNull(6)?JSONObject.NULL:c.getDouble(6)).put("rooms",c.isNull(7)?JSONObject.NULL:c.getDouble(7)).put("forest",c.getString(8)).put("forestWalkMinutes",c.isNull(9)?JSONObject.NULL:c.getInt(9)).put("forestEvidence",c.getString(10)).put("activeVerifiedAt",c.getString(11)).put("description",c.getString(12)).put("firstSeen",c.getLong(13)).put("lastSeen",c.getLong(14)).put("saved",c.getInt(15)==1)
                    .put("heating",c.isNull(16)?JSONObject.NULL:c.getString(16)).put("ignored",c.getInt(28)==1);
                String[] features={"airConditioning","furnished","storage","terrace","gardenView"};
                for(int j=0;j<features.length;j++) item.put(features[j],c.isNull(17+j)?JSONObject.NULL:c.getInt(17+j)==1);
                item.put("latitude",c.isNull(22)?JSONObject.NULL:c.getDouble(22)).put("longitude",c.isNull(23)?JSONObject.NULL:c.getDouble(23)).put("locationLabel",c.getString(24)).put("locationPrecision",c.getString(25))
                    .put("locationBounds",c.getString(26)).put("locationAddress",c.getString(27));
                if(!c.isNull(22)&&!c.isNull(23)) {
                    if(crime!=null)item.put("crimeSummary",crime.summary(c.getDouble(22),c.getDouble(23)));
                    if(nearby!=null)item.put("nearby",nearby.near(c.getDouble(22),c.getDouble(23)));
                }
                listings.put(item);
            }
        }
        return out.put("sources",sources).put("listings",listings);
    }

    synchronized void addSource(String name, String url, String type) {
        ContentValues v = new ContentValues(); v.put("name",name); v.put("url",url); v.put("type",type);
        getWritableDatabase().insertWithOnConflict("sources",null,v,SQLiteDatabase.CONFLICT_IGNORE);
    }
    synchronized boolean addFacebookGroup(String name, String url) {
        ContentValues v=new ContentValues();v.put("name",name);v.put("url",url);v.put("type","facebook");
        v.put("status","Kézi import · nincs automatikus figyelés");
        return getWritableDatabase().insertWithOnConflict("sources",null,v,SQLiteDatabase.CONFLICT_IGNORE)!=-1;
    }
    synchronized boolean isFacebookGroup(long id) {
        try(Cursor c=getReadableDatabase().rawQuery("SELECT COUNT(*) FROM sources WHERE id=? AND type='facebook'",new String[]{String.valueOf(id)})) {
            return c.moveToFirst()&&c.getInt(0)>0;
        }
    }
    synchronized void setEnabled(long id, boolean enabled) {
        ContentValues v = new ContentValues(); v.put("enabled",enabled?1:0);
        getWritableDatabase().update("sources",v,"id=?",new String[]{String.valueOf(id)});
    }
    synchronized void removeSource(long id) {
        SQLiteDatabase db=getWritableDatabase(); db.beginTransaction();
        try { db.delete("listings","source_id=?",new String[]{String.valueOf(id)}); db.delete("sources","id=?",new String[]{String.valueOf(id)}); db.setTransactionSuccessful(); }
        finally { db.endTransaction(); }
    }
    synchronized JSONArray enabledSources() throws JSONException {
        JSONArray a=new JSONArray();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT id,name,url,type,last_sync,status FROM sources WHERE enabled=1 AND type NOT IN ('facebook','manual')",null)) {
            while(c.moveToNext()) a.put(new JSONObject().put("id",c.getLong(0)).put("name",c.getString(1)).put("url",c.getString(2)).put("type",c.getString(3)).put("lastSync",c.getLong(4)).put("status",c.getString(5)));
        } return a;
    }
    synchronized boolean needsInitialRefresh() {
        try(Cursor pending=getReadableDatabase().rawQuery("SELECT COUNT(*) FROM sources WHERE enabled=1 AND type NOT IN ('facebook','manual') AND last_sync=0",null);
            Cursor empty=getReadableDatabase().rawQuery("SELECT COUNT(*) FROM listings",null);
            Cursor enabled=getReadableDatabase().rawQuery("SELECT COUNT(*) FROM sources WHERE enabled=1 AND type NOT IN ('facebook','manual')",null)) {
            return (pending.moveToFirst()&&pending.getInt(0)>0)
                    || (empty.moveToFirst()&&empty.getInt(0)==0&&enabled.moveToFirst()&&enabled.getInt(0)>0);
        }
    }
    synchronized void sourceStatus(long id, String status) {
        ContentValues v=new ContentValues(); v.put("status",status); v.put("last_sync",System.currentTimeMillis());
        getWritableDatabase().update("sources",v,"id=?",new String[]{String.valueOf(id)});
    }
    synchronized boolean contains(String url) {
        try(Cursor c=getReadableDatabase().rawQuery("SELECT 1 FROM listings WHERE url=?",new String[]{url})) {return c.moveToFirst();}
    }
    synchronized int upsert(long sourceId, JSONObject item) {
        String url=item.optString("url",""); if(!url.startsWith("https://") && !url.startsWith("http://")) return 0;
        SQLiteDatabase db=getWritableDatabase(); int saved=0,ignored=0; long first=System.currentTimeMillis(); boolean exists=false;
        try(Cursor c=db.rawQuery("SELECT saved,first_seen,ignored FROM listings WHERE url=?",new String[]{url})) {
            if(c.moveToFirst()){ exists=true; saved=c.getInt(0); first=c.getLong(1); ignored=c.getInt(2); }
        }
        ContentValues v=new ContentValues(); v.put("url",url); v.put("source_id",sourceId);
        for(String key:new String[]{"title","district","kind","forest","forestEvidence","activeVerifiedAt","description"}) {
            String column=key.equals("forestEvidence")?"evidence":key.equals("activeVerifiedAt")?"active_at":key;
            v.put(column,item.isNull(key)?"":item.optString(key,""));
        }
        for(String key:new String[]{"priceHuf","areaM2","rooms","forestWalkMinutes"}) {
            String column=key.equals("priceHuf")?"price":key.equals("areaM2")?"area":key.equals("forestWalkMinutes")?"walk_minutes":key;
            Object value=item.opt(key); if(value instanceof Number) v.put(column,((Number)value).doubleValue()); else v.putNull(column);
        }
        Object latitude=item.opt("latitude"),longitude=item.opt("longitude");
        if(latitude instanceof Number&&longitude instanceof Number&&((Number)latitude).doubleValue()>=47.3&&((Number)latitude).doubleValue()<=47.7&&((Number)longitude).doubleValue()>=18.8&&((Number)longitude).doubleValue()<=19.4) {
            v.put("latitude",((Number)latitude).doubleValue());v.put("longitude",((Number)longitude).doubleValue());
        }else {v.putNull("latitude");v.putNull("longitude");}
        v.put("location_label",item.optString("locationLabel",""));
        v.put("location_precision",item.optString("locationPrecision",""));
        v.put("location_bounds",item.optString("locationBounds",""));
        v.put("location_address",item.optString("locationAddress",""));
        String heating=item.optString("heating","");
        if(heating.matches("gas|district|electric|heatpump|other")) v.put("heating",heating);
        else v.putNull("heating");
        String[] featureKeys={"airConditioning","furnished","storage","terrace","gardenView"};
        String[] featureColumns={"air_conditioning","furnished","storage","terrace","garden_view"};
        for(int j=0;j<featureKeys.length;j++) {
            Object value=item.opt(featureKeys[j]);
            if(value instanceof Boolean) v.put(featureColumns[j],((Boolean)value)?1:0);
            else v.putNull(featureColumns[j]);
        }
        v.put("first_seen",first); v.put("last_seen",System.currentTimeMillis()); v.put("saved",saved); v.put("ignored",ignored);
        db.insertWithOnConflict("listings",null,v,SQLiteDatabase.CONFLICT_REPLACE); return exists?0:1;
    }
    synchronized void toggleSaved(String url) { getWritableDatabase().execSQL("UPDATE listings SET saved=1-saved WHERE url=?",new Object[]{url}); }
    synchronized void setIgnored(String url,boolean ignored) { getWritableDatabase().execSQL("UPDATE listings SET ignored=? WHERE url=?",new Object[]{ignored?1:0,url}); }
    synchronized JSONObject crimeMap(String url) throws JSONException {
        double lat,lon;
        try(Cursor c=getReadableDatabase().rawQuery("SELECT latitude,longitude FROM listings WHERE url=? AND latitude IS NOT NULL AND longitude IS NOT NULL",new String[]{url})) {
            if(!c.moveToFirst())return new JSONObject().put("available",false).put("message","Ehhez a hirdetéshez nincs térképi helyadat.");
            lat=c.getDouble(0);lon=c.getDouble(1);
        }
        CrimeData data=CrimeData.get(appContext);
        if(data==null)return new JSONObject().put("available",false).put("message","A rendőrségi adatsor nem érhető el ezen az eszközön.");
        return data.eventsNear(lat,lon).put("url",url);
    }
    synchronized long manualSource() {
        addSource("Saját import","local://manual","manual");
        try(Cursor c=getReadableDatabase().rawQuery("SELECT id FROM sources WHERE url='local://manual'",null)) { return c.moveToFirst()?c.getLong(0):0; }
    }
}

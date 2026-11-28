package hu.codelayer.foresthome;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.location.Address;
import android.location.Geocoder;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import android.content.pm.PackageManager;
import android.os.Build;
import org.json.JSONArray;
import org.json.JSONObject;
import java.time.OffsetDateTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.Executors;

public final class MonitorJob extends JobService {
    static void schedule(Context context) {
        JobInfo job=new JobInfo.Builder(701,new ComponentName(context,MonitorJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(false)
                .setPeriodic(6*60*60*1000L).build();
        ((JobScheduler)context.getSystemService(JOB_SCHEDULER_SERVICE)).schedule(job);
    }
    @Override public boolean onStartJob(JobParameters params) {
        Executors.newSingleThreadExecutor().execute(()->{
            int newMatches=refresh(getApplicationContext()); if(newMatches>0) notifyMatches(newMatches);
            jobFinished(params,false);
        }); return true;
    }
    @Override public boolean onStopJob(JobParameters params) { return true; }

    static int refresh(Context context) {
        Store store=new Store(context); int newMatches=0;
        try {
            JSONArray sources=store.enabledSources();
            for(int i=0;i<sources.length();i++) {
                JSONObject source=sources.getJSONObject(i); String type=source.getString("type"); if(type.equals("manual")) continue;
                if("portal".equals(type)&&source.optString("status","").contains("HTTP 429")
                        &&System.currentTimeMillis()-source.optLong("lastSync")<60*60*1000L)continue;
                long id=source.getLong("id");
                try {
                    JSONArray entries=FeedReader.fetch(source.getString("url"),type); int accepted=0;
                    int detailed=0,detailErrors=0;
                    if(type.equals("koltozzbe")) {
                        ExecutorService pool=Executors.newFixedThreadPool(4);
                        try {
                            ArrayList<Future<Boolean>> tasks=new ArrayList<>();
                            for(int j=0;j<entries.length();j++) {
                                JSONObject raw=entries.optJSONObject(j);if(raw==null)continue;
                                tasks.add(pool.submit(()->FeedReader.enrichKoltozzbe(raw)));
                            }
                            for(Future<Boolean> task:tasks) {
                                try {if(task.get())detailed++;else detailErrors++;}
                                catch(Exception e){detailErrors++;}
                            }
                        } finally {pool.shutdownNow();}
                    }
                    for(int j=0;j<entries.length();j++) {
                        JSONObject raw=entries.optJSONObject(j); if(raw==null) continue;
                        JSONObject item=normalize(raw);
                        if(!item.optString("url").startsWith("http")) continue;
                        resolveExactAddress(context,item);
                        LocationResolver.apply(context,item,false);
                        if(type.equals("koltozzbe")&&!item.optBoolean("_detailLoaded",false)&&store.contains(item.optString("url"))) {accepted++;continue;}
                        accepted++; int added=store.upsert(id,item);
                        if(added>0 && matches(item)) newMatches++;
                    }
                    String detailStatus=type.equals("koltozzbe")?" · "+detailed+" leírás"+(detailErrors>0?" · "+detailErrors+" nem olvasható":""):"";
                    store.sourceStatus(id,"OK · "+accepted+" hirdetés"+detailStatus);
                } catch(Exception e) { store.sourceStatus(id,"Hiba: "+e.getClass().getSimpleName()+" · "+e.getMessage()); }
            }
        } catch(Exception ignored) { } finally { store.close(); }
        return newMatches;
    }
    /** Reloads only existing portal listings that still have no location, keeping every saved flag. */
    static int hydrateMissingLocations(Context context,int max,Runnable onUpdated) {
        int updated=0;
        try(Store store=new Store(context)) {
            JSONObject snapshot=store.snapshot();JSONArray sources=snapshot.getJSONArray("sources"),listings=snapshot.getJSONArray("listings");
            Set<Integer> portalIds=new HashSet<>();
            for(int i=0;i<sources.length();i++){JSONObject source=sources.getJSONObject(i);if("koltozzbe".equals(source.optString("type")))portalIds.add(source.optInt("id"));}
            android.content.SharedPreferences attempts=context.getSharedPreferences("location-attempts-v2",MODE_PRIVATE);
            long now=System.currentTimeMillis();int attempted=0;
            for(int i=0;i<listings.length()&&attempted<max;i++) {
                JSONObject item=listings.getJSONObject(i);String url=item.optString("url","");
                if(!portalIds.contains(item.optInt("sourceId"))||!item.isNull("latitude"))continue;
                if(LocationResolver.apply(context,item,false)) {store.upsert(item.getLong("sourceId"),item);updated++;if(onUpdated!=null)onUpdated.run();continue;}
                if(now-attempts.getLong(url,0)<12*60*60*1000L)continue;
                attempted++;attempts.edit().putLong(url,now).apply();
                try {
                    if(FeedReader.enrichKoltozzbe(item)) {
                        resolveExactAddress(context,item);
                        LocationResolver.apply(context,item);
                        store.upsert(item.getLong("sourceId"),item);
                        if(!item.isNull("latitude")){updated++;if(onUpdated!=null)onUpdated.run();}
                    }
                } catch(Exception e){android.util.Log.w("ForestHome","Location retry failed for "+url,e);}
            }
        }catch(Exception e){android.util.Log.w("ForestHome","Location hydration failed",e);}
        return updated;
    }
    static boolean hydrateOne(Context context,String url) throws Exception {
        try(Store store=new Store(context)) {
            JSONObject snapshot=store.snapshot();JSONArray sources=snapshot.getJSONArray("sources"),listings=snapshot.getJSONArray("listings");
            Set<Integer> portalIds=new HashSet<>();
            for(int i=0;i<sources.length();i++){JSONObject source=sources.getJSONObject(i);if("koltozzbe".equals(source.optString("type")))portalIds.add(source.optInt("id"));}
            for(int i=0;i<listings.length();i++) {
                JSONObject item=listings.getJSONObject(i);
                if(!url.equals(item.optString("url")))continue;
                if(!portalIds.contains(item.optInt("sourceId")))throw new IllegalArgumentException("Ez nem támogatott portálhirdetés");
                if(!FeedReader.enrichKoltozzbe(item))throw new IllegalStateException("Az adatlapból sem a leírás, sem a hely nem olvasható le");
                resolveExactAddress(context,item);
                LocationResolver.apply(context,item);
                store.upsert(item.getLong("sourceId"),item);
                return !item.isNull("latitude");
            }
        }
        throw new IllegalArgumentException("A hirdetés nem található");
    }
    private static void resolveExactAddress(Context context,JSONObject item) {
        String address=item.optString("locationAddress","");
        if(address.isEmpty()||"point".equals(item.optString("locationPrecision"))||!Geocoder.isPresent())return;
        // Only a street with house number can be resolved as an address; neighborhood names never become precise pins.
        if(!Pattern.compile("(?iu)(?:utca|út|tér|körút|sétány|köz|sor|dűlő|lépcső)\\s+\\d+[a-z]?(?:[./ -]|$)").matcher(address).find())return;
        String cacheKey="geo:"+address.toLowerCase(Locale.ROOT);
        String cached=context.getSharedPreferences("address-geo",MODE_PRIVATE).getString(cacheKey,"");
        try {
            double lat,lon;
            if(!cached.isEmpty()) {String[] pair=cached.split(",");lat=Double.parseDouble(pair[0]);lon=Double.parseDouble(pair[1]);}
            else {
                List<Address> found=new Geocoder(context,Locale.forLanguageTag("hu-HU")).getFromLocationName(address,1,47.3,18.8,47.7,19.4);
                if(found==null||found.isEmpty()||!found.get(0).hasLatitude()||!found.get(0).hasLongitude())return;
                lat=found.get(0).getLatitude();lon=found.get(0).getLongitude();
                context.getSharedPreferences("address-geo",MODE_PRIVATE).edit().putString(cacheKey,lat+","+lon).apply();
            }
            if(lat<47.3||lat>47.7||lon<18.8||lon>19.4)return;
            item.put("latitude",lat).put("longitude",lon).put("locationPrecision","point")
                .put("locationBounds","").put("locationLabel",address+" · cím alapján becsült pont (ellenőrizendő)");
        }catch(Exception ignored){/* The marked area remains available if device geocoding fails. */}
    }
    static JSONObject normalize(JSONObject input) throws Exception {
        JSONObject item=new JSONObject(input.toString());
        if(item.optString("title").isEmpty()) item.put("title",item.optString("name","Hirdetés"));
        if(item.optString("url").isEmpty()) item.put("url",item.optString("link",""));
        String text=item.optString("description","");
        ListingDetails d=ListingDetails.fromDescription(text.substring(0,Math.min(text.length(),12000)));
        if(item.isNull("areaM2")&&d.areaM2!=null)item.put("areaM2",d.areaM2);
        if(item.isNull("rooms")&&d.rooms!=null)item.put("rooms",d.rooms);
        if(item.optString("heating","").isEmpty()&&!d.heating.isEmpty())item.put("heating",d.heating);
        if(item.isNull("airConditioning")&&d.airConditioning!=null)item.put("airConditioning",d.airConditioning);
        if(item.isNull("furnished")&&d.furnished!=null)item.put("furnished",d.furnished);
        if(item.isNull("storage")&&d.storage!=null)item.put("storage",d.storage);
        if(item.isNull("terrace")&&d.terrace!=null)item.put("terrace",d.terrace);
        if(item.isNull("gardenView")&&d.gardenView!=null)item.put("gardenView",d.gardenView);
        // Unstated size, price, forest distance, and activity are not fabricated from free text.
        return item;
    }
    static boolean matches(JSONObject item) {
        if(!"rent".equals(item.optString("kind"))) return false;
        if(!(item.opt("priceHuf") instanceof Number) || !(item.opt("areaM2") instanceof Number) || !(item.opt("rooms") instanceof Number)) return false;
        if(item.optDouble("priceHuf")>250000 || item.optDouble("areaM2")<60 || item.optDouble("rooms")<2.5) return false;
        if(item.optString("forest").trim().isEmpty() || !(item.opt("forestWalkMinutes") instanceof Number) || item.optString("forestEvidence").trim().isEmpty()) return false;
        try {
            Instant verified=OffsetDateTime.parse(item.optString("activeVerifiedAt")).toInstant();
            Instant now=Instant.now();
            return !verified.isAfter(now.plusSeconds(3600)) && !verified.isBefore(now.minusSeconds(7*86400));
        } catch(Exception e) { return false; }
    }
    private void notifyMatches(int count) {
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) return;
        NotificationManager nm=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel("newhomes","Új hirdetések",NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent pi=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        nm.notify(701,new android.app.Notification.Builder(this,"newhomes").setSmallIcon(android.R.drawable.ic_menu_search)
                .setContentTitle(count+" új erdőközeli bérlemény").setContentText("Nyisd meg a találati listát").setContentIntent(pi).setAutoCancel(true).build());
    }
}

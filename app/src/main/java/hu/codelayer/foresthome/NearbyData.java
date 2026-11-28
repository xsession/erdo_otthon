package hu.codelayer.foresthome;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.zip.GZIPInputStream;

/** Bundled BKK GTFS stop/route and OSM shopping point snapshot. */
final class NearbyData {
    private static volatile NearbyData current;
    private static final class Place {
        final String kind,name,detail;final double lat,lon;
        Place(String kind,double lat,double lon,String name,String detail){this.kind=kind;this.lat=lat;this.lon=lon;this.name=name;this.detail=detail;}
    }
    private static final class Match {
        final Place place;final int meters;
        Match(Place place,int meters){this.place=place;this.meters=meters;}
    }
    private final ArrayList<Place> places=new ArrayList<>();
    private NearbyData(Context context) throws Exception {
        try(BufferedReader in=new BufferedReader(new InputStreamReader(new GZIPInputStream(context.getAssets().open("budapest-nearby.tsv.gz")),StandardCharsets.UTF_8))) {
            in.readLine();String line;while((line=in.readLine())!=null) {
                String[] p=line.split("\\t",5);if(p.length!=5)continue;
                try{places.add(new Place(p[0],Double.parseDouble(p[1]),Double.parseDouble(p[2]),p[3],p[4]));}catch(NumberFormatException ignored){}
            }
        }
        if(places.isEmpty())throw new IllegalStateException("Hiányzó környéki adatok");
    }
    static NearbyData get(Context context) {
        NearbyData found=current;if(found!=null)return found;
        synchronized(NearbyData.class) {
            if(current==null)try{current=new NearbyData(context);}catch(Exception e){android.util.Log.w("ForestHome","Nearby data unavailable",e);}
            return current;
        }
    }
    JSONObject metadata() throws JSONException {
        return new JSONObject().put("transitSource","BKK GTFS, 2852.20261117")
                .put("transitValidTo","2027-01-01").put("shoppingSource","OpenStreetMap")
                .put("shoppingRetrieved","2026-11-17");
    }
    JSONObject near(double lat,double lon) throws JSONException {
        ArrayList<Match> transit=new ArrayList<>(),shops=new ArrayList<>();double cos=Math.cos(lat*Math.PI/180);
        for(Place p:places) {
            double north=(p.lat-lat)*111_200,east=(p.lon-lon)*111_200*cos;
            int meters=(int)Math.round(Math.hypot(north,east));
            if(p.kind.equals("T")&&meters<=1000)transit.add(new Match(p,meters));
            if(p.kind.equals("S")&&meters<=1200)shops.add(new Match(p,meters));
        }
        transit.sort(Comparator.comparingInt(m->m.meters));shops.sort(Comparator.comparingInt(m->m.meters));
        return new JSONObject().put("transit",top(transit,5,true)).put("shopping",top(shops,5,false));
    }
    private JSONArray top(ArrayList<Match> matches,int limit,boolean dedupeName) throws JSONException {
        JSONArray out=new JSONArray();HashSet<String> seen=new HashSet<>();
        for(Match m:matches) {
            String key=m.place.name.toLowerCase(java.util.Locale.ROOT);
            if(dedupeName&&!seen.add(key))continue;
            String detail=m.place.detail;
            if(dedupeName) {
                LinkedHashSet<String> lines=new LinkedHashSet<>();
                for(Match another:matches)if(another.place.name.equalsIgnoreCase(m.place.name)&&Math.abs(another.meters-m.meters)<=250)
                    for(String line:another.place.detail.split(", "))if(!line.isEmpty())lines.add(line);
                ArrayList<String> brief=new ArrayList<>();for(String line:lines){brief.add(line);if(brief.size()>=12)break;}
                detail=String.join(", ",brief);
            }
            out.put(new JSONObject().put("name",m.place.name).put("detail",detail)
                    .put("distanceM",m.meters).put("latitude",m.place.lat).put("longitude",m.place.lon));
            if(out.length()>=limit)break;
        }
        return out;
    }
}

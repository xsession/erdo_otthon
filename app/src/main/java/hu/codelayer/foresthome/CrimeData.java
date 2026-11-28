package hu.codelayer.foresthome;

import android.content.Context;
import android.util.JsonReader;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Official police 365-day point layer, limited locally to the Budapest bounding box. */
final class CrimeData {
    private static final String API="https://terkep.police.hu/api/odata/v1/Crime('CRIME_365_ALL_CRIME')?$format=json";
    private static final String[] CATEGORIES={"Egyéb közterületi bűncselekmény","Tulajdon elleni szabálysértés","Személy elleni erőszakos cselekmény","Lopás","Garázdaság, rendbontás","Rongálás","Lakásbetörés","Betöréses lopás","Gépkocsilopás / önkényes elvétel","Rablás, kifosztás","Gépkocsifeltörés"};
    private static final String[] RAW={"egyéb közterületen elkövetett bűncselekmény","tulajdon elleni szabálysértés","személy elleni erőszakos cselekmény","lopás","garázdaság, rendbontás","rongálás","lakásbetörés","betöréses lopás","gépkocsi lopás, jármű önkényes elvétele","rablás, kifosztás","gépkocsifeltörés"};
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("yyyy.MM.dd");
    private static final DateTimeFormatter MONTH=DateTimeFormatter.ofPattern("MMM yy",new Locale("hu"));
    private static volatile CrimeData current;
    private static final class Point {
        final double lat,lon;final long date;final int category;
        Point(double lat,double lon,long date,int category){this.lat=lat;this.lon=lon;this.date=date;this.category=category;}
    }
    private final ArrayList<Point> points=new ArrayList<>();
    private String retrieved="",first="",last="";
    private CrimeData(InputStream input) throws Exception {
        try(BufferedReader reader=new BufferedReader(new InputStreamReader(new GZIPInputStream(input),StandardCharsets.UTF_8))) {
            String header=reader.readLine();if(header==null||!header.startsWith("#"))throw new IllegalStateException("Hiányzó adatfejléc");
            for(String part:header.substring(1).split(";")) {
                String[] pair=part.split("=",2);if(pair.length!=2)continue;
                if(pair[0].equals("retrieved"))retrieved=pair[1];
                if(pair[0].equals("first"))first=pair[1];
                if(pair[0].equals("last"))last=pair[1];
            }
            String line;while((line=reader.readLine())!=null) {
                String[] p=line.split(",");if(p.length!=4)continue;
                try {points.add(new Point(Double.parseDouble(p[0]),Double.parseDouble(p[1]),LocalDate.parse(p[2],DATE).toEpochDay(),Integer.parseInt(p[3])));}
                catch(Exception ignored) { }
            }
        }
        if(points.isEmpty()||retrieved.isEmpty())throw new IllegalStateException("Üres rendőrségi adatkészlet");
    }
    static CrimeData get(Context context) {
        CrimeData found=current;if(found!=null)return found;
        synchronized(CrimeData.class) {
            if(current!=null)return current;
            File file=new File(context.getFilesDir(),"budapest-crime-365.csv.gz");
            try {if(file.exists())current=new CrimeData(new FileInputStream(file));}
            catch(Exception ignored){file.delete();}
            if(current==null)try {current=new CrimeData(context.getAssets().open("budapest-crime-365.csv.gz"));}
            catch(Exception e){android.util.Log.w("ForestHome","Police data unavailable",e);}
            return current;
        }
    }
    JSONObject metadata() throws JSONException {
        boolean stale=stale();
        return new JSONObject().put("source","Rendőrségi Térképtár · CRIME_365_ALL_CRIME")
                .put("url","https://terkep.police.hu/portal/bunugyi")
                .put("retrieved",retrieved).put("first",first).put("last",last)
                .put("radiusM",1000).put("eventCountBudapestBox",points.size()).put("stale",stale);
    }
    private boolean stale(){try{return LocalDate.parse(last,DATE).isBefore(LocalDate.now().minusDays(60));}catch(Exception e){return true;}}
    JSONObject summary(double lat,double lon) throws JSONException {
        int[] counts=new int[CATEGORIES.length];int all=0;
        LocalDate start=LocalDate.now().minusDays(364);long cutoff=start.toEpochDay();
        YearMonth firstMonth=YearMonth.from(start),lastMonth;
        try { lastMonth=YearMonth.from(LocalDate.parse(last,DATE)); }
        catch(Exception e) { lastMonth=YearMonth.from(LocalDate.now()); }
        if(lastMonth.isBefore(firstMonth))lastMonth=firstMonth;
        ArrayList<YearMonth> months=new ArrayList<>();Map<YearMonth,Integer> monthCounts=new HashMap<>();
        for(YearMonth m=firstMonth;!m.isAfter(lastMonth);m=m.plusMonths(1)){months.add(m);monthCounts.put(m,0);}
        double rad=Math.PI/180,cos=Math.cos(lat*rad);
        for(Point p:points) {
            if(p.date<cutoff||p.category<0||p.category>=counts.length)continue;
            double north=(p.lat-lat)*111_200,east=(p.lon-lon)*111_200*cos;
            if(north*north+east*east<=1_000_000){counts[p.category]++;all++;YearMonth month=YearMonth.from(LocalDate.ofEpochDay(p.date));monthCounts.put(month,monthCounts.getOrDefault(month,0)+1);}
        }
        JSONArray categories=new JSONArray();
        for(int i=0;i<counts.length;i++)if(counts[i]>0)categories.put(new JSONObject().put("name",CATEGORIES[i]).put("count",counts[i]));
        JSONArray monthly=new JSONArray();
        for(YearMonth month:months)monthly.put(new JSONObject().put("month",month.toString()).put("label",MONTH.format(month.atDay(1))).put("count",monthCounts.get(month)));
        JSONObject trend=trend(months,monthCounts);
        return new JSONObject().put("count",all).put("categories",categories).put("monthly",monthly)
                .put("trend",trend.getString("label")).put("trendComparison",trend.getString("comparison"))
                .put("trendPercent",trend.isNull("percent")?JSONObject.NULL:trend.getInt("percent"))
                .put("first",first.compareTo(start.format(DATE))>0?first:start.format(DATE))
                .put("last",last).put("retrieved",retrieved).put("stale",stale());
    }
    private JSONObject trend(ArrayList<YearMonth> months,Map<YearMonth,Integer> counts) throws JSONException {
        YearMonth latestCovered;
        try { latestCovered=YearMonth.from(LocalDate.parse(last,DATE)).minusMonths(1); }
        catch(Exception e) { return new JSONObject().put("label","nem megítélhető").put("comparison","").put("percent",JSONObject.NULL); }
        int end=months.indexOf(latestCovered);
        if(end<5)return new JSONObject().put("label","nincs elég adat").put("comparison","legalább hat teljes hónap szükséges").put("percent",JSONObject.NULL);
        int recent=0,previous=0;
        for(int i=end-2;i<=end;i++)recent+=counts.getOrDefault(months.get(i),0);
        for(int i=end-5;i<=end-3;i++)previous+=counts.getOrDefault(months.get(i),0);
        String label;Integer percent=null;
        if(previous==0){label=recent==0?"nagyjából változatlan":"emelkedő";}
        else {percent=Math.round((recent-previous)*100f/previous);label=percent>10?"emelkedő":percent< -10?"csökkenő":"nagyjából változatlan";}
        String comparison=months.get(end-5).getMonthValue()+"/"+months.get(end-5).getYear()+"–"+months.get(end-3).getMonthValue()+"/"+months.get(end-3).getYear()
                +" → "+months.get(end-2).getMonthValue()+"/"+months.get(end-2).getYear()+"–"+months.get(end).getMonthValue()+"/"+months.get(end).getYear();
        return new JSONObject().put("label",label).put("comparison",comparison).put("percent",percent==null?JSONObject.NULL:percent);
    }
    JSONObject eventsNear(double lat,double lon) throws JSONException {
        LocalDate start=LocalDate.now().minusDays(364);long cutoff=start.toEpochDay();
        double rad=Math.PI/180,cos=Math.cos(lat*rad);ArrayList<Point> found=new ArrayList<>();int total=0;
        for(Point p:points){
            if(p.date<cutoff||p.category<0||p.category>=CATEGORIES.length)continue;
            double north=(p.lat-lat)*111_200,east=(p.lon-lon)*111_200*cos;
            if(north*north+east*east<=1_000_000){total++;found.add(p);}
        }
        found.sort(Comparator.comparingLong((Point p)->p.date).reversed());
        boolean truncated=found.size()>500;if(truncated)found=new ArrayList<>(found.subList(0,500));
        JSONArray events=new JSONArray();for(Point p:found)events.put(new JSONObject().put("latitude",p.lat).put("longitude",p.lon).put("date",LocalDate.ofEpochDay(p.date).format(DATE)).put("category",CATEGORIES[p.category]));
        return new JSONObject().put("available",true).put("latitude",lat).put("longitude",lon).put("count",total).put("plotted",found.size()).put("truncated",truncated).put("first",first).put("last",last).put("retrieved",retrieved).put("events",events);
    }
    static void refreshIfDue(Context context) {
        CrimeData old=get(context);if(old==null)return;
        try {if(!LocalDate.parse(old.retrieved).isBefore(LocalDate.now().minusDays(7)))return;}
        catch(Exception ignored) { }
        File dest=new File(context.getFilesDir(),"budapest-crime-365.csv.gz");
        File tmp=new File(context.getFilesDir(),"budapest-crime-365.csv.gz.tmp");
        HttpURLConnection c=null;
        try {
            c=(HttpURLConnection)new URL(API).openConnection();c.setConnectTimeout(15000);c.setReadTimeout(60000);
            c.setRequestProperty("Accept","application/json");c.setRequestProperty("User-Agent","ErdoOtthon/0.7 (+https://codelayer.hu)");
            if(c.getResponseCode()!=200)throw new IllegalStateException("HTTP "+c.getResponseCode());
            int count=0;String min="9999.99.99",max="0000.00.00";
            try(JsonReader reader=new JsonReader(new InputStreamReader(c.getInputStream(),StandardCharsets.UTF_8));
                BufferedWriter out=new BufferedWriter(new OutputStreamWriter(new GZIPOutputStream(new FileOutputStream(tmp)),StandardCharsets.UTF_8))) {
                out.write("#retrieved="+LocalDate.now()+";first=PLACEHOLDER;last=PLACEHOLDER\n");
                reader.beginObject();while(reader.hasNext()) {
                    if(!reader.nextName().equals("data")){reader.skipValue();continue;}
                    reader.beginArray();while(reader.hasNext()) {
                        String date="",info="",latText="",lonText="";
                        reader.beginObject();while(reader.hasNext()) {
                            String field=reader.nextName();
                            if(field.equals("shortInfo"))date=reader.nextString();
                            else if(field.equals("longInfo"))info=reader.nextString();
                            else if(field.equals("lat"))latText=reader.nextString();
                            else if(field.equals("lon"))lonText=reader.nextString();
                            else reader.skipValue();
                        }reader.endObject();
                        try {
                            double lat=Double.parseDouble(latText),lon=Double.parseDouble(lonText);
                            if(lat<47.3||lat>47.7||lon<18.8||lon>19.4||date.length()!=10)continue;
                            int end=info.indexOf("\\r\\n");if(end<0)end=info.indexOf("\r\n");
                            String category=end<0?info:info.substring(0,end);int index=-1;
                            for(int i=0;i<RAW.length;i++)if(RAW[i].equals(category)){index=i;break;}
                            if(index<0)continue;
                            out.write(String.format(java.util.Locale.ROOT,"%.6f,%.6f,%s,%d\n",lat,lon,date,index));count++;
                            if(date.compareTo(min)<0)min=date;if(date.compareTo(max)>0)max=date;
                        }catch(Exception ignored) { }
                    }reader.endArray();
                }reader.endObject();
            }
            if(count<1000)throw new IllegalStateException("Túl kevés rendőrségi pont");
            // Header must contain the actual date span; rewrite by streaming to a second temporary file.
            File complete=new File(context.getFilesDir(),"budapest-crime-365.csv.gz.complete");
            try(BufferedReader in=new BufferedReader(new InputStreamReader(new GZIPInputStream(new FileInputStream(tmp)),StandardCharsets.UTF_8));
                BufferedWriter out=new BufferedWriter(new OutputStreamWriter(new GZIPOutputStream(new FileOutputStream(complete)),StandardCharsets.UTF_8))) {
                in.readLine();out.write("#retrieved="+LocalDate.now()+";first="+min+";last="+max+"\n");
                String line;while((line=in.readLine())!=null){out.write(line);out.newLine();}
            }
            CrimeData updated=new CrimeData(new FileInputStream(complete));
            Files.move(complete.toPath(),dest.toPath(),StandardCopyOption.REPLACE_EXISTING);
            current=updated;
        }catch(Exception e){android.util.Log.w("ForestHome","Police data refresh failed",e);}
        finally {if(c!=null)c.disconnect();tmp.delete();new File(context.getFilesDir(),"budapest-crime-365.csv.gz.complete").delete();}
    }
}

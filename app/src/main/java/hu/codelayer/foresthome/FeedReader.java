package hu.codelayer.foresthome;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

final class FeedReader {
    static JSONArray fetch(String address, String type) throws Exception {
        URL url=new URL(address); if(!"https".equalsIgnoreCase(url.getProtocol())) throw new IllegalArgumentException("Csak HTTPS adatfolyam engedélyezett");
        HttpURLConnection c=(HttpURLConnection)url.openConnection(); c.setConnectTimeout(12000); c.setReadTimeout(16000);
        c.setRequestProperty("Accept",type.equals("koltozzbe")||type.equals("portal")?"text/html,application/xhtml+xml;q=0.9,*/*;q=0.5":"application/json, application/rss+xml, application/atom+xml, application/xml");
        c.setRequestProperty("User-Agent","ErdoOtthon/0.15.2 (+personal listing reader)");
        try {
            int responseCode=c.getResponseCode();
            if(responseCode==429) {
                String retry=c.getHeaderField("Retry-After");
                throw new IllegalStateException("HTTP 429 · A portál ideiglenesen korlátozta a kéréseket"+(retry==null?"":" · Retry-After: "+retry));
            }
            if(responseCode!=200) throw new IllegalStateException("HTTP "+responseCode);
            if(!"https".equalsIgnoreCase(c.getURL().getProtocol())) throw new IllegalStateException("Nem biztonságos átirányítás");
            try(InputStream stream=c.getInputStream(); ByteArrayOutputStream output=new ByteArrayOutputStream()) {
                byte[] b=new byte[8192]; int n; while((n=stream.read(b))!=-1){ output.write(b,0,n); if(output.size()>2_000_000) throw new IllegalStateException("Az adatfolyam túl nagy"); }
                byte[] bytes=output.toByteArray();
                if(type.equals("json")) return json(new String(bytes, StandardCharsets.UTF_8));
                if(type.equals("koltozzbe")) return koltozzbe(new String(bytes, StandardCharsets.UTF_8),address);
                if(type.equals("portal")) return portal(new String(bytes, StandardCharsets.UTF_8),c.getURL().toString());
                return xml(bytes);
            }
        } finally { c.disconnect(); }
    }
    static JSONArray json(String input) throws JSONException {
        String s=input.trim(); if(s.startsWith("[")) return new JSONArray(s);
        JSONObject root=new JSONObject(s); JSONArray a=root.optJSONArray("listings"); if(a==null) a=root.optJSONArray("items");
        if(a==null) throw new JSONException("Hiányzó listings/items tömb"); return a;
    }
    private static String match(String text,String regex) {
        Matcher m=Pattern.compile(regex,Pattern.CASE_INSENSITIVE|Pattern.DOTALL).matcher(text);
        return m.find()?m.group(1).trim():"";
    }
    private static String plain(String html) {
        String s=html.replaceAll("(?is)<(script|style)\\b[^>]*>.*?</\\1>"," ")
                .replaceAll("(?i)<br\\s*/?>"," ").replaceAll("(?s)<(?:(?:\"[^\"]*\")|(?:'[^']*')|[^'\">])*>"," ")
                .replace("&nbsp;"," ").replace("&#160;"," ").replace("&amp;","&")
                .replace("&quot;","\"").replace("&apos;","'").replace("&#39;","'")
                .replace("&aacute;","á").replace("&eacute;","é").replace("&iacute;","í")
                .replace("&oacute;","ó").replace("&ouml;","ö").replace("&uacute;","ú")
                .replace("&uuml;","ü").replace("&Aacute;","Á").replace("&Eacute;","É")
                .replace("&Iacute;","Í").replace("&Oacute;","Ó").replace("&Ouml;","Ö")
                .replace("&Uacute;","Ú").replace("&Uuml;","Ü");
        Matcher entity=Pattern.compile("&#(x[0-9a-fA-F]+|[0-9]+);").matcher(s);StringBuffer out=new StringBuffer();
        while(entity.find())try {String n=entity.group(1);int cp=n.startsWith("x")?Integer.parseInt(n.substring(1),16):Integer.parseInt(n);
            entity.appendReplacement(out,Matcher.quoteReplacement(Character.isValidCodePoint(cp)?new String(Character.toChars(cp)):""));
        }catch(NumberFormatException e){entity.appendReplacement(out,Matcher.quoteReplacement(entity.group()));}
        entity.appendTail(out);return out.toString().replaceAll("\\s+"," ").trim();
    }

    /** Reads public, server-rendered listing cards from the portals shown in the Sources tab. */
    static JSONArray portal(String html,String pageUrl) throws JSONException {
        final URL page;
        try { page=new URL(pageUrl); } catch(Exception e) { throw new JSONException("Érvénytelen portál URL"); }
        if(!"https".equalsIgnoreCase(page.getProtocol()))throw new JSONException("A portál átirányítása nem HTTPS-re mutat");
        String host=page.getHost().toLowerCase(Locale.ROOT);String apex=portalApex(host);
        if(apex.isEmpty())throw new JSONException("Nem támogatott portál: "+host);
        boolean sale=pageUrl.toLowerCase(Locale.ROOT).matches(".*(elado|elad%C3%B3|eladó).*" );
        JSONArray out=new JSONArray();Set<String> seen=new HashSet<>();
        if("ingatlan.com".equals(apex))parseIngatlanCom(html,pageUrl,sale,out,seen);
        else if("megveszlak.hu".equals(apex))parseMegveszlak(html,pageUrl,sale,out,seen);
        else if("alberlet.hu".equals(apex))parseAlberlet(html,pageUrl,sale,out,seen);
        else if("otthonterkep.hu".equals(apex))parseOtthonterkep(html,pageUrl,sale,out,seen);
        else if("ingatlanok.hu".equals(apex))parseIngatlanok(html,pageUrl,sale,out,seen);
        else if("zenga.hu".equals(apex))parseZenga(html,pageUrl,sale,out,seen);
        else if("jofogas.hu".equals(apex))parseJofogas(html,pageUrl,sale,out,seen);
        if(out.length()==0) {
            if("zenga.hu".equals(apex)&&html.length()<30000&&Pattern.compile("(?i)<app-root|<base href|runtime\\.[a-z0-9]+\\.js").matcher(html).find())
                throw new JSONException("A Zenga kereső JavaScriptes alkalmazásvázat adott vissza, hirdetéskártyák nélkül");
            throw new JSONException("A portál válaszában nem találhatók feldolgozható hirdetéskártyák; lehet, hogy a portál formátuma megváltozott");
        }
        return out;
    }

    private static String portalApex(String host) {
        for(String apex:new String[]{"ingatlan.com","zenga.hu","jofogas.hu","megveszlak.hu","alberlet.hu","otthonterkep.hu","ingatlanok.hu"})
            if(host.equals(apex)||host.endsWith("."+apex))return apex;
        return "";
    }
    private static String attribute(String tag,String name) {
        return match(tag,"(?i)\\b"+Pattern.quote(name)+"\\s*=\\s*[\\\"']([^\\\"']*)[\\\"']");
    }
    private static String classValue(String block,String className) {
        Matcher m=Pattern.compile("(?is)<([a-z][a-z0-9]*)\\b[^>]*class=[\\\"'][^\\\"']*\\b"+Pattern.quote(className)+"\\b[^\\\"']*[\\\"'][^>]*>(.*?)</\\1\\s*>").matcher(block);
        return m.find()?m.group(2):"";
    }
    private static String absoluteListingUrl(String pageUrl,String href) {
        if(href==null||href.trim().isEmpty())return "";
        try {
            URL page=new URL(pageUrl),target=new URL(page,plain(href).replace("&amp;","&"));
            if(!"https".equalsIgnoreCase(target.getProtocol())||!portalApex(target.getHost().toLowerCase(Locale.ROOT)).equals(portalApex(page.getHost().toLowerCase(Locale.ROOT))))return "";
            return target.toString();
        }catch(Exception e){return "";}
    }
    private static Double number(String text) {
        String n=match(plain(text),"([0-9]{1,4}(?:[.,][0-9]+)?)");
        if(n.isEmpty())return null;try{return Double.parseDouble(n.replace(',','.'));}catch(NumberFormatException e){return null;}
    }
    private static Long price(String text) {
        String s=plain(text).toLowerCase(Locale.ROOT);String n=match(s,"([0-9][0-9\\s\\u00a0.,]*)");if(n.isEmpty())return null;
        boolean million=s.contains("millió")||s.matches("(?s).*\\b[mM]\\s*ft.*");
        boolean thousand=!million&&(s.contains("ezer")||s.matches("(?s).*\\b[eE]\\s*ft.*"));
        String digits=n.replaceAll("[\\s\\u00a0]","");
        double value;
        try {
            if(million||thousand) {
                digits=digits.replace(".","").replace(',','.');value=Double.parseDouble(digits)*(million?1000000d:1000d);
            } else {digits=digits.replaceAll("[.,]","");value=Double.parseDouble(digits);}
            return value>0&&value<Long.MAX_VALUE?(long)Math.round(value):null;
        }catch(NumberFormatException e){return null;}
    }
    private static String district(String text) {
        String d=match(text,"(?iu)Budapest\\s*,?\\s*((?:[IVXLCDM]{1,5}|[0-9]{1,2})\\.?\\s*ker(?:ület)?\\.?)");
        return d.isEmpty()?"":"Budapest "+d.replaceAll("(?iu)ker\\.?$","kerület");
    }
    private static String locationAddress(String text,String district) {
        if(district.isEmpty())return "";
        String body=plain(text);
        Matcher street=Pattern.compile("(?iu)((?:[\\p{L}0-9.'-]+\\s+){0,5}(?:utca|út|tér|körút|sétány|köz|sor|dűlő|lépcső)\\s+\\d{1,3}[a-z]?(?:[-/]\\d{1,3}[a-z]?)?)(?=[.,;]|\\s+Budapest\\b|\\s+(?:Alapterület|Méret|Szobák|Szobaszám)\\b|$)").matcher(body);
        if(street.find())return district+", "+street.group(1).trim();
        Matcher neighborhood=Pattern.compile(RegexCompat.unicodeWordBoundaries("(?iu)\\b(Csillag-?hegy|Csillagtelep(?:en)?|Békásmegyer|Római(?:\\s|-)?fürdő|Kaszásdűlő|Óbuda|Vérhalm(?:on)?|Újlipótváros|Gazdagrét|Kelenföld|Albertfalva|Hűvösvölgy|Pesthidegkút|Cinkota|Mátyásföld|Rákoskeresztúr|Rákosliget|Rákoscsaba|Rákoshegy|Rákoskert|Angyalföld|Zugló|Kispest|Pesterzsébet|Soroksár)\\b")).matcher(body);
        if(neighborhood.find())return district+", "+neighborhood.group(1).replaceAll("(?iu)csillag-hegy","Csillaghegy").replaceAll("(?iu)csillagtelepen","Csillagtelep").replaceAll("(?iu)Vérhalmon","Vérhalom");
        return "";
    }
    private static void addPortalItem(JSONArray out,Set<String> seen,String pageUrl,String href,String title,String locationText,
                                      String kind,String priceText,String areaText,String roomText,String description) {
        String link=absoluteListingUrl(pageUrl,href);if(link.isEmpty()||!seen.add(link)||out.length()>=100)return;
        String body=plain(locationText+" "+title+" "+description);String areaPlace=district(body);
        String location=locationAddress(body,areaPlace);
        Double area=number(areaText),rooms=number(roomText);Long amount=price(priceText);
        try {
            String cleanTitle=plain(title);if(cleanTitle.isEmpty()||cleanTitle.matches("(?iu)ingatlan kép|kép|(?:kiadó|eladó) ingatlan"))cleanTitle=("sale".equals(kind)?"Eladó":"Kiadó")+" ingatlan"+(areaPlace.isEmpty()?"":" · "+areaPlace);
            JSONObject item=new JSONObject().put("url",link).put("title",cleanTitle)
                    .put("district",areaPlace).put("locationAddress",location).put("kind",kind)
                    .put("priceHuf",amount==null?JSONObject.NULL:amount).put("areaM2",area==null?JSONObject.NULL:area)
                    .put("rooms",rooms==null?JSONObject.NULL:rooms).put("description",plain(description).substring(0,Math.min(plain(description).length(),8000)))
                    .put("forest","").put("forestEvidence","").put("activeVerifiedAt","");
            out.put(item);
        }catch(JSONException ignored){}
    }

    private static void parseIngatlanCom(String html,String pageUrl,boolean sale,JSONArray out,Set<String> seen) {
        Matcher starts=Pattern.compile("(?is)<a\\b[^>]*class=[\\\"'][^\\\"']*\\blisting-card\\b[^\\\"']*[\\\"'][^>]*>").matcher(html);
        while(starts.find()&&out.length()<100){int close=html.indexOf("</a>",starts.end());if(close<0||close-starts.start()>30000)continue;String block=html.substring(starts.start(),close+4),tag=starts.group();
            String text=plain(block),href=attribute(tag,"href");String address=match(text,"(?iu)(Budapest\\s*,?\\s*(?:[IVXLCDM]{1,5}|[0-9]{1,2})\\.?\\s*ker(?:ület)?\\.?[^;|]*?)(?=\\s+(?:Alapterület|Méret|Szobák|Szobaszám)\\b|$)");
            String title=plain(match(block,"(?is)<img\\b[^>]*alt=[\\\"']([^\\\"']+)[\\\"']"));if(title.isEmpty())title=(sale?"Eladó":"Kiadó")+" ingatlan";
            String priceText=classValue(block,"me-2");if(priceText.isEmpty())priceText=match(block,"(?is)<span[^>]*>([0-9][0-9\\s.,]*\\s*(?:E\\s*)?Ft\\s*/?\\s*(?:hó|ho)?)</span>");
            String areaText=match(text,"(?iu)Alapterület\\s+([0-9]+(?:[,.][0-9]+)?)\\s*m");
            String roomText=match(text,"(?iu)Szobák\\s+([0-9]+(?:[,.][0-9]+)?)");
            addPortalItem(out,seen,pageUrl,href,title,address,sale?"sale":"rent",priceText,areaText,roomText,text);
        }
    }
    private static void parseMegveszlak(String html,String pageUrl,boolean sale,JSONArray out,Set<String> seen) {
        Matcher starts=Pattern.compile("(?is)<a\\b[^>]*class=[\\\"'][^\\\"']*\\bhirdetesopen\\b[^\\\"']*[\\\"'][^>]*>").matcher(html);
        while(starts.find()&&out.length()<100){int close=html.indexOf("</a>",starts.end());if(close<0||close-starts.start()>20000)continue;String block=html.substring(starts.start(),close+4);
            String text=plain(block),title=plain(classValue(block,"hirdetes_item_cim")),href=attribute(starts.group(),"href");
            String priceText=classValue(block,"hirdetes_item_ar");String areaText=match(text,"(?iu)Alapterület:?\\s+([0-9]+(?:[,.][0-9]+)?)\\s*m");
            String roomText=match(text,"(?iu)Szobaszám:?\\s+([0-9]+(?:[,.][0-9]+)?(?:\\s*\\+\\s*[0-9]+\\s*f(?:él|el))?)");
            Double parsedRooms=rooms(roomText);String normalizedRooms=parsedRooms==null?roomText:String.valueOf(parsedRooms);
            addPortalItem(out,seen,pageUrl,href,title,title+" "+text,sale?"sale":"rent",priceText,areaText,normalizedRooms,text);
        }
    }
    private static Double rooms(String text) {
        Matcher m=Pattern.compile("([0-9]+(?:[,.][0-9]+)?)(?:\\s*\\+\\s*([0-9]+)\\s*f(?:él|el))?",Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE).matcher(plain(text));
        if(!m.find())return null;double total=Double.parseDouble(m.group(1).replace(',','.'));
        if(m.group(2)!=null)total+=Integer.parseInt(m.group(2))*.5;return total;
    }
    private static void parseAlberlet(String html,String pageUrl,boolean sale,JSONArray out,Set<String> seen) {
        Matcher starts=Pattern.compile("(?is)<div\\s+class=[\\\"']advert[\\\"'][^>]*>").matcher(html);
        while(starts.find()&&out.length()<100){int next=html.indexOf("<div class=\"advert\"",starts.end());int end=next<0?Math.min(html.length(),starts.start()+25000):next;if(end-starts.start()>25000)end=starts.start()+25000;String block=html.substring(starts.start(),end);
            String href=match(block,"(?is)<a\\b[^>]*href=[\\\"']([^\\\"']+)[\\\"'][^>]*class=[\\\"'][^\\\"']*item\\b");
            if(href.isEmpty())href=match(block,"(?is)<a\\b[^>]*href=[\\\"']([^\\\"']*kiado-alberlet[^\\\"']*)[\\\"']");
            String text=plain(block),title=match(block,"(?is)<a\\b[^>]*href=[\\\"'][^\\\"']*kiado-alberlet[^\\\"']*[\\\"'][^>]*>(.*?)</a>");title=plain(title);
            if(title.isEmpty())title="Kiadó ingatlan";
            String address=plain(classValue(block,"address")),priceText=classValue(block,"price");if(priceText.isEmpty())priceText=match(text,"([0-9][0-9\\s.,]*\\s*Ft/hó)");
            String areaText=match(text,"(?iu)([0-9]+(?:[,.][0-9]+)?)\\s*m\\s*(?:2|²)");String roomText=match(text,"(?iu)([0-9]+(?:[,.][0-9]+)?)\\s*szoba");
            addPortalItem(out,seen,pageUrl,href,title,address+" "+text,sale?"sale":"rent",priceText,areaText,roomText,text);
        }
    }
    private static void parseOtthonterkep(String html,String pageUrl,boolean sale,JSONArray out,Set<String> seen) {
        Matcher starts=Pattern.compile("(?is)<div\\b[^>]*class=[\\\"'][^\\\"']*\\bcard\\s+property\\b[^\\\"']*[\\\"'][^>]*>").matcher(html);
        while(starts.find()&&out.length()<100){int next=html.indexOf("<div class=\"card property",starts.end());int end=next<0?Math.min(html.length(),starts.start()+30000):next;if(end-starts.start()>30000)end=starts.start()+30000;String block=html.substring(starts.start(),end);
            String href=match(block,"(?is)<a\\b[^>]*href=[\\\"']([^\\\"']*/ingatlan/[^\\\"']+)[\\\"']"),title=plain(classValue(block,"card-header-link"));
            String text=plain(block),priceText=classValue(block,"fw-price"),areaText=match(text,"(?iu)Alapterület:?\\s*([0-9]+(?:[,.][0-9]+)?)\\s*m");
            String roomText=match(text,"(?iu)Szobaszám:?\\s*([0-9]+(?:[,.][0-9]+)?)");
            addPortalItem(out,seen,pageUrl,href,title,title+" "+text,sale?"sale":"rent",priceText,areaText,roomText,text);
        }
    }
    private static void parseIngatlanok(String html,String pageUrl,boolean sale,JSONArray out,Set<String> seen) {
        Matcher starts=Pattern.compile("(?is)<div\\b[^>]*class=[\\\"'][^\\\"']*\\bestate-list-item\\b[^\\\"']*[\\\"'][^>]*>").matcher(html);
        while(starts.find()&&out.length()<100){int next=html.indexOf("<div class=\"col-md-6 col-lg-6 estate-list-item",starts.end());int end=next<0?Math.min(html.length(),starts.start()+30000):next;if(end-starts.start()>30000)end=starts.start()+30000;String block=html.substring(starts.start(),end),tag=starts.group();
            String href=attribute(tag,"data-original-url");if(href.isEmpty())href=match(tag,"(?is)location\\.href\\s*=\\s*[\\\"']([^\\\"']+)[\\\"']");
            String text=plain(block),title=plain(match(block,"(?is)<(?:h[1-6]|a)\\b[^>]*>(Kiadó|Eladó)\\s+.*?</(?:h[1-6]|a)>"));
            if(title.isEmpty())title=match(text,"(?iu)((?:Kiadó|Eladó)\\s+(?:lakás|ház|ingatlan)[^.:]{0,100})");title=plain(title);
            String priceText=classValue(block,"fp_price");if(priceText.isEmpty())priceText=match(text,"([0-9][0-9\\s.,]*\\s*Ft)");
            String areaText=match(text,"(?iu)(?:Méret|Alapterület):?\\s*([0-9]+(?:[,.][0-9]+)?)\\s*m");String roomText=match(text,"(?iu)Szobák:?\\s*([0-9]+(?:[,.][0-9]+)?)");
            addPortalItem(out,seen,pageUrl,href,title,href+" "+text,sale?"sale":"rent",priceText,areaText,roomText,text);
        }
    }
    private static void parseZenga(String html,String pageUrl,boolean sale,JSONArray out,Set<String> seen) {
        Matcher starts=Pattern.compile("(?is)<(?:article|div)\\b[^>]*class=[\\\"'][^\\\"']*(?:advert|listing|property|result)[^\\\"']*[\\\"'][^>]*>").matcher(html);
        while(starts.find()&&out.length()<100){int next=html.indexOf("<article",starts.end());if(next<0)next=html.indexOf("<div",starts.end());int end=next<0?Math.min(html.length(),starts.start()+25000):next;String block=html.substring(starts.start(),Math.min(end,starts.start()+25000));
            String href=match(block,"(?is)<a\\b[^>]*href=[\\\"']([^\\\"']+)[\\\"']"),text=plain(block),title=match(text,"(?iu)((?:Kiadó|Eladó)\\s+(?:lakás|ház|ingatlan)[^0-9]{0,100})");
            String priceText=match(text,"([0-9][0-9\\s.,]*\\s*(?:E\\s*)?Ft(?:/hó)?)");String areaText=match(text,"(?iu)([0-9]+(?:[,.][0-9]+)?)\\s*m\\s*(?:2|²)");String roomText=match(text,"(?iu)([0-9]+(?:[,.][0-9]+)?)\\s*szoba");
            addPortalItem(out,seen,pageUrl,href,title,""+text,sale?"sale":"rent",priceText,areaText,roomText,text);
        }
    }
    private static void parseJofogas(String html,String pageUrl,boolean sale,JSONArray out,Set<String> seen) {
        Matcher starts=Pattern.compile("(?is)<(?:article|li|div)\\b[^>]*class=[\\\"'][^\\\"']*(?:ad-list-item|listing|listing-item|item)[^\\\"']*[\\\"'][^>]*>").matcher(html);
        while(starts.find()&&out.length()<100){int next=html.indexOf("<",starts.end());if(next<0||next-starts.start()>20000)continue;int end=html.indexOf("</",next);if(end<0)continue;String block=html.substring(starts.start(),Math.min(html.length(),starts.start()+15000));
            String href=match(block,"(?is)<a\\b[^>]*href=[\\\"']([^\\\"']+)[\\\"']"),text=plain(block),title=match(text,"(?iu)((?:Kiadó|Eladó)\\s+(?:lakás|ház|ingatlan)[^0-9]{0,100})");
            String priceText=match(text,"([0-9][0-9\\s.,]*\\s*(?:E\\s*)?Ft(?:/hó)?)"),areaText=match(text,"(?iu)([0-9]+(?:[,.][0-9]+)?)\\s*m\\s*(?:2|²)"),roomText=match(text,"(?iu)([0-9]+(?:[,.][0-9]+)?)\\s*szoba");
            addPortalItem(out,seen,pageUrl,href,title,text,sale?"sale":"rent",priceText,areaText,roomText,text);
        }
    }
    private static Boolean explicitFeature(String text,String positive,String negative) {
        boolean yes=Pattern.compile(RegexCompat.unicodeWordBoundaries(positive),Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE).matcher(text).find();
        boolean no=Pattern.compile(RegexCompat.unicodeWordBoundaries(negative),Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE).matcher(text).find();
        return yes==no?null:yes;
    }
    private static String heating(String text) {
        if(text.matches("(?is).*(hőszivattyús? fűtés|hőszivattyúval fűtött).*")) return "heatpump";
        if(text.matches("(?is).*(távfűtés|távhő).*")) return "district";
        if(text.matches("(?is).*(elektromos fűtés|villanyfűtés|fűtőpanel).*")) return "electric";
        if(text.matches("(?is).*(gázcirkó|gázkazán|gázkonvektor|gázfűtés).*")) return "gas";
        return "";
    }
    static JSONArray koltozzbe(String html,String pageUrl) throws JSONException {
        if(!pageUrl.startsWith("https://koltozzbe.hu/")) throw new JSONException("Ismeretlen portál URL");
        boolean sale=pageUrl.contains("/elado-"); JSONArray output=new JSONArray();
        Matcher cards=Pattern.compile("<div class=\"listing-card\\b[^>]*>(.*?)</a>",Pattern.CASE_INSENSITIVE|Pattern.DOTALL).matcher(html);
        int cardCount=0;
        while(cards.find() && output.length()<100) {
            cardCount++;
            String block=cards.group(1),href=match(block,"<a\\s+href=\"([^\"]+)\"");
            if(!href.startsWith("/") || href.startsWith("//") || !href.contains("/h")) continue;
            String title=plain(match(block,"<a\\s+href=\"[^\"]+\"[^>]*title=\"([^\"]+)\""));
            String priceText=match(block,"<div class=\"item-type h2\"[^>]*>\\s*([0-9\\s,.]+\\s*[EM]\\s*Ft)");
            String areaText=match(block,"class=\"listing-size[^\"]*\"[^>]*>\\s*([0-9,.]+)");
            String roomText=plain(match(block,"class=\"listing-rooms[^\"]*\"[^>]*>(.*?)</div>"));
            if(priceText.isEmpty()) continue;
            try {
                double priceNumber=Double.parseDouble(priceText.replaceAll("(?i)\\s*[EM]\\s*Ft.*","").replace(" ","").replace(',','.'));
                long price=Math.round(priceNumber*(priceText.toUpperCase().contains("M FT")?1000000:1000));
                Double area=areaText.isEmpty()?null:Double.parseDouble(areaText.replace(',','.'));
                Matcher rooms=Pattern.compile("(\\d+)\\s*(?:\\+\\s*(\\d+))?").matcher(roomText);
                Double roomCount=rooms.find()?Double.parseDouble(rooms.group(1))+(rooms.group(2)==null?0:Double.parseDouble(rooms.group(2))*.5):null;
                if((area!=null&&area<60) || (roomCount!=null&&roomCount<2.5) || (!sale&&price>250000)) continue;
                String snippet=plain(match(block,"<p[^>]*>(.*?)</p>"));
                String location=plain(match(block,"<div class=\"item-price[^\"]*\"[^>]*>(.*?)</div>"));
                String district=match(location,"Budapest,\\s*([IVXLCDM]+\\.\\s*kerület)");
                String combined=title+" "+snippet;
                String forest=match(combined,"(Farkas-erdő|Péterhalmi-erdő|Kamaraerdő|Cinkotai-kiserdő|Hűvösvölgy|Naplás-tó)");
                JSONObject item=new JSONObject().put("url","https://koltozzbe.hu"+href).put("title",title)
                    .put("district",district).put("kind",sale?"sale":"rent").put("priceHuf",price)
                    .put("areaM2",area==null?JSONObject.NULL:area).put("rooms",roomCount==null?JSONObject.NULL:roomCount).put("forest",forest)
                    .put("description",location+" · "+snippet).put("forestEvidence","").put("activeVerifiedAt","")
                    .put("heating",heating(combined))
                    .put("airConditioning",explicitFeature(combined,"\\b(klímával|klímás|légkondicionált)\\b","\\b(klíma nélkül|nincs klíma|klíma nélküli)\\b"))
                    .put("furnished",explicitFeature(combined,"\\b(bútorozott|bútorozva)\\b","\\b(bútorozatlan|bútor nélkül|nem bútorozott)\\b"))
                    .put("storage",explicitFeature(combined,"\\b(saját tároló|tárolóval|tároló tartozik)\\b","\\b(nincs tároló|tároló nélkül)\\b"))
                    .put("terrace",explicitFeature(combined,"\\b(teraszos|terasszal|erkélyes|erkéllyel)\\b","\\b(nincs erkély|nincs terasz|erkély nélkül|terasz nélkül)\\b"))
                    .put("gardenView",explicitFeature(combined,"\\b(kertre néző|kertre néz)\\b","\\b(nem kertre néző|nem kertre néz)\\b"));
                output.put(item);
            } catch(NumberFormatException ignored) { }
        }
        if(output.length()==0) {
            if(cardCount==0)throw new JSONException("A portál válasza nem tartalmaz hirdetési kártyákat; lehet üres találati oldal vagy megváltozott oldalformátum");
            throw new JSONException(cardCount+" hirdetési kártya érkezett, de egyik sem volt feldolgozható az ár/alapterület mezőkből");
        }
        return output;
    }
    static boolean enrichKoltozzbe(JSONObject item) throws Exception {
        URL url=new URL(item.getString("url"));
        if(!"https".equalsIgnoreCase(url.getProtocol())||!"koltozzbe.hu".equalsIgnoreCase(url.getHost())||!url.getPath().matches("/[^?#]+/h[0-9]+"))
            throw new IllegalArgumentException("Érvénytelen Költözzbe hirdetéslink");
        HttpURLConnection c=(HttpURLConnection)url.openConnection();c.setConnectTimeout(10000);c.setReadTimeout(12000);
        c.setRequestProperty("Accept","text/html, */*");c.setRequestProperty("User-Agent","ForestHome/0.8 (+personal listing reader)");
        try {
            if(c.getResponseCode()!=200)throw new IllegalStateException("HTTP "+c.getResponseCode());
            if(!"https".equalsIgnoreCase(c.getURL().getProtocol())||!"koltozzbe.hu".equalsIgnoreCase(c.getURL().getHost()))
                throw new IllegalStateException("Ismeretlen átirányítás");
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            try(InputStream stream=c.getInputStream()) {
                byte[] b=new byte[8192];int n;while((n=stream.read(b))!=-1){out.write(b,0,n);if(out.size()>600_000)throw new IllegalStateException("A hirdetésoldal túl nagy");}
            }
            ListingDetails d=ListingDetails.parse(out.toString(StandardCharsets.UTF_8.name()));
            if(d.description.isEmpty() && d.latitude==null)return false;
            if(!d.description.isEmpty())item.put("description",d.description.length()>12000?d.description.substring(0,12000):d.description);
            if(item.isNull("areaM2")&&d.areaM2!=null)item.put("areaM2",d.areaM2);
            if(item.isNull("rooms")&&d.rooms!=null)item.put("rooms",d.rooms);
            if(!d.heating.isEmpty())item.put("heating",d.heating);
            if(d.airConditioning!=null)item.put("airConditioning",d.airConditioning);
            if(d.furnished!=null)item.put("furnished",d.furnished);
            if(d.storage!=null)item.put("storage",d.storage);
            if(d.terrace!=null)item.put("terrace",d.terrace);
            if(d.gardenView!=null)item.put("gardenView",d.gardenView);
            if(d.latitude!=null&&d.longitude!=null) {
                item.put("latitude",d.latitude).put("longitude",d.longitude).put("locationLabel",d.locationLabel)
                    .put("locationPrecision",d.locationPrecision).put("locationBounds",d.locationBounds);
            }
            if(!d.locationAddress.isEmpty())item.put("locationAddress",d.locationAddress);
            item.put("_detailLoaded",true);
            return true;
        } finally {c.disconnect();}
    }
    static JSONArray xml(byte[] bytes) throws Exception {
        DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
        f.setFeature("http://xml.org/sax/features/external-general-entities",false);
        f.setFeature("http://xml.org/sax/features/external-parameter-entities",false);
        f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING,true); f.setExpandEntityReferences(false); f.setXIncludeAware(false);
        Document d=f.newDocumentBuilder().parse(new ByteArrayInputStream(bytes));
        NodeList nodes=d.getElementsByTagName("item"); if(nodes.getLength()==0) nodes=d.getElementsByTagName("entry");
        JSONArray out=new JSONArray();
        for(int i=0;i<Math.min(nodes.getLength(),500);i++) {
            Element e=(Element)nodes.item(i); String link=tag(e,"link");
            if(link.isEmpty()) { NodeList links=e.getElementsByTagName("link"); if(links.getLength()>0) link=((Element)links.item(0)).getAttribute("href"); }
            JSONObject item=new JSONObject().put("url",link).put("title",tag(e,"title")).put("description",tag(e,"description").isEmpty()?tag(e,"summary"):tag(e,"description"));
            out.put(item);
        } return out;
    }
    private static String tag(Element e,String name){ NodeList n=e.getElementsByTagName(name); return n.getLength()>0?n.item(0).getTextContent().trim():""; }
}

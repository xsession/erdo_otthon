package hu.codelayer.foresthome;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Extracts only facts explicitly stated in the listing's own description. */
final class ListingDetails {
    String description="";
    String heating="";
    Double areaM2, rooms;
    Double latitude, longitude;
    String locationLabel="", locationPrecision="", locationAddress="", locationBounds="";
    Boolean airConditioning, furnished, storage, terrace, gardenView;

    private static String first(String input,String regex) {
        Matcher m=Pattern.compile(regex,Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE|Pattern.DOTALL).matcher(input);
        return m.find()?m.group(1):"";
    }
    private static String plain(String html) {
        String s=html.replaceAll("(?is)<(script|style)\\b[^>]*>.*?</\\1>"," ")
                .replaceAll("(?i)<br\\s*/?>","\n").replaceAll("(?i)</p>","\n")
                .replaceAll("<[^>]+>"," ").replace("&nbsp;"," ").replace("&amp;","&")
                .replace("&quot;","\"").replace("&apos;","'").replace("&#39;","'")
                .replace("&ouml;","ö").replace("&uuml;","ü").replace("&aacute;","á")
                .replace("&eacute;","é").replace("&oacute;","ó").replace("&iacute;","í")
                .replace("&uacute;","ú").replace("&Ouml;","Ö").replace("&Uuml;","Ü")
                .replaceAll("[ \\t]+"," ").replaceAll("\\n\\s*\\n+","\n").trim();
        Matcher entity=Pattern.compile("&#(x[0-9a-fA-F]+|[0-9]+);").matcher(s);
        StringBuffer out=new StringBuffer();
        while(entity.find()) {
            try { String n=entity.group(1);int cp=n.startsWith("x")?Integer.parseInt(n.substring(1),16):Integer.parseInt(n);
                entity.appendReplacement(out,Matcher.quoteReplacement(Character.isValidCodePoint(cp)?new String(Character.toChars(cp)):""));
            } catch(NumberFormatException e){entity.appendReplacement(out,Matcher.quoteReplacement(entity.group()));}
        }
        entity.appendTail(out);return out.toString();
    }
    private static Boolean explicit(String text,String positive,String negative) {
        Pattern negativePattern=Pattern.compile(RegexCompat.unicodeWordBoundaries(negative),Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);
        boolean no=negativePattern.matcher(text).find();
        boolean yes=Pattern.compile(RegexCompat.unicodeWordBoundaries(positive),Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE).matcher(negativePattern.matcher(text).replaceAll(" ")).find();
        return yes==no?null:yes;
    }
    static ListingDetails parse(String html) {
        String body=first(html,"<p\\s+class=\"[^\"]*\\bdescription\\b[^\"]*\"[^>]*>(.*?)</p>");
        ListingDetails d=fromDescription(body,html);
        d.locationAddress=plain(first(html,"<strong>\\s*Cím:\\s*</strong>\\s*(.*?)</p>"));
        boolean numberedStreet=Pattern.compile("(?iu)(?:utca|út|tér|körút|sétány|köz|sor|dűlő|lépcső)\\s+\\d+[a-z]?(?:[./ -]|$)").matcher(d.locationAddress).find();
        boolean neighborhoodOnly=d.locationAddress.matches("(?iu)^\\s*Budapest\\s*,?\\s*[IVXLCDM]+\\.?\\s*kerület\\s*,\\s*[^,]+\\s*$")
                && !numberedStreet && !Pattern.compile(RegexCompat.unicodeWordBoundaries("(?iu)\\b(utca|út|tér|körút|sétány|köz|sor|dűlő|lépcső)\\b")).matcher(d.locationAddress).find();
        Matcher point=Pattern.compile("mymap\\.setView\\(new L\\.LatLng\\(\\s*(47\\.\\d+)\\s*,\\s*(1[89]\\.\\d+)\\s*\\)",Pattern.CASE_INSENSITIVE).matcher(html);
        if(point.find()&&!neighborhoodOnly) {
            d.latitude=Double.parseDouble(point.group(1));d.longitude=Double.parseDouble(point.group(2));
            d.locationPrecision="point";
            d.locationLabel=(numberedStreet?"Cím: ":"A portál térképi pontja · ")+d.locationAddress+(numberedStreet?" · portálpont (ellenőrizendő)":"");
        } else {
            // A Költözzbe területi poligonja néha egész kerületet fed le, még ha a cím városrészt nevez is meg.
            if(d.locationAddress.matches(RegexCompat.unicodeWordBoundaries("(?iu).*\\bCsillag-?hegy\\b.*"))) {
                d.latitude=47.5861629;d.longitude=19.0507049;
                d.locationBounds="47.5755704,19.0252812,47.6066859,19.0728392";
                d.locationPrecision="area";d.locationLabel="Csillaghegy városrész · területi közelítés";
            } else {
                Matcher polygon=Pattern.compile("(?s)var geoJson\\s*=\\s*\\{.*?\"coordinates\"\\s*:\\s*(\\[.*?\\])\\s*\\}\\s*\\};").matcher(html);
                if(polygon.find()) {
                    Matcher xy=Pattern.compile("\\[\\s*(1[89]\\.\\d+)\\s*,\\s*(47\\.\\d+)\\s*\\]").matcher(polygon.group(1));
                    double south=90,north=-90,west=180,east=-180;
                    while(xy.find()){double lon=Double.parseDouble(xy.group(1)),lat=Double.parseDouble(xy.group(2));south=Math.min(south,lat);north=Math.max(north,lat);west=Math.min(west,lon);east=Math.max(east,lon);}
                    if(south<90 && south>47.3 && north<47.7 && west>18.8 && east<19.4) {
                        d.latitude=(south+north)/2;d.longitude=(west+east)/2;
                        d.locationBounds=south+","+west+","+north+","+east;
                        d.locationPrecision="area";d.locationLabel=d.locationAddress+" · portál által jelölt terület (közelítés)";
                    }
                }
            }
        }
        return d;
    }
    static ListingDetails fromDescription(String input) {return fromDescription(input,"");}
    private static ListingDetails fromDescription(String input,String detailHtml) {
        ListingDetails d=new ListingDetails();
        d.description=plain(input);
        if(d.description.isEmpty())return d;
        String text=d.description;
        Matcher area=Pattern.compile(RegexCompat.unicodeWordBoundaries("(?iu)\\b(\\d{2,3}(?:[,.]\\d+)?)\\s*(?:m²|m2|nm)(?:-es)?\\b")).matcher(text);
        while(area.find()) {
            String near=text.substring(area.end(),Math.min(text.length(),area.end()+90)).toLowerCase(java.util.Locale.ROOT);
            if(!near.matches(RegexCompat.unicodeWordBoundaries("(?si).*\\b(lakás|ház|ingatlan|otthon)\\b.*")))continue;
            double n=Double.parseDouble(area.group(1).replace(',','.'));if(n>=20&&n<=500){d.areaM2=n;break;}
        }
        Matcher room=Pattern.compile(RegexCompat.unicodeWordBoundaries("(?iu)\\b(\\d+)\\s*(?:\\+\\s*(\\d+))?\\s*(fél)?szob(?:ás|a)\\b")).matcher(text);
        if(room.find()) d.rooms=Double.parseDouble(room.group(1))+(room.group(2)==null?0:Double.parseDouble(room.group(2))*(room.group(3)==null?1:.5));
        if(Pattern.compile(RegexCompat.unicodeWordBoundaries("\\b(hőszivattyús? fűtés|hőszivattyúval fűtött)\\b"),Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE).matcher(text).find()) d.heating="heatpump";
        else if(Pattern.compile(RegexCompat.unicodeWordBoundaries("\\b(távfűtés|távhő)\\b"),Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE).matcher(text).find()) d.heating="district";
        else if(Pattern.compile(RegexCompat.unicodeWordBoundaries("\\b(elektromos fűtés|villanyfűtés|fűtőpanel)\\b"),Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE).matcher(text).find()) d.heating="electric";
        else if(Pattern.compile(RegexCompat.unicodeWordBoundaries("\\b(gázcirkó|gázkazán|gázkonvektor|gázfűtés|cirkó fűtés|gázkonvektoros)\\b"),Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE).matcher(text).find()) d.heating="gas";
        else {
            String field=plain(first(detailHtml,"<strong>Fűtés:</strong>\\s*<span>(.*?)</span>"));
            if(!field.isEmpty()&&!field.equalsIgnoreCase("Nem adta meg a hirdető")) {
                if(field.matches("(?i).*gáz.*"))d.heating="gas";
                else if(field.matches("(?i).*táv.*"))d.heating="district";
                else if(field.matches("(?i).*elektromos.*"))d.heating="electric";
                else if(field.matches("(?i).*hőszivattyú.*"))d.heating="heatpump";
                else if(field.equalsIgnoreCase("Egyéb"))d.heating="other";
            }
        }
        d.airConditioning=explicit(text,"\\b(klímás|klímával|klíma van|klímaberendezés|légkondicionált|hűtő-fűtő klíma)\\b","\\b(nincs klíma|klíma nincs|klíma nélkül|klíma nélküli|nem klimatizált)\\b");
        d.furnished=explicit(text,"\\b(bútorozott|bútorozva|berendezett)\\b","\\b(bútorozatlan|bútor nélkül|nem bútorozott|nem berendezett)\\b");
        d.storage=explicit(text,"\\b(saját tároló|tárolóval|tároló tartozik|külön tároló)\\b","\\b(nincs tároló|tároló nélkül)\\b");
        d.terrace=explicit(text,"\\b(teraszos|terasszal|terasz tartozik|erkélyes|erkéllyel|erkély tartozik)\\b","\\b(nincs erkély|nincs terasz|erkély nélkül|terasz nélkül)\\b");
        d.gardenView=explicit(text,"\\b(kertre néző|kertre néz)\\b","\\b(nem kertre néző|nem kertre néz)\\b");
        return d;
    }
}

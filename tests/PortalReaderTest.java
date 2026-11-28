package hu.codelayer.foresthome;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Small contract tests for the public portal HTML cards consumed by FeedReader. */
public final class PortalReaderTest {
    private static void equal(Object expected,Object actual,String label) {
        if(expected==null?actual!=null:!expected.equals(actual))
            throw new AssertionError(label+": expected "+expected+", got "+actual);
    }
    private static void number(double expected,JSONObject item,String field) {
        if(item.isNull(field)||Math.abs(expected-item.optDouble(field))>0.001)
            throw new AssertionError(field+": expected "+expected+", got "+item.optString(field));
    }
    private static JSONObject first(String html,String url)throws Exception {
        JSONArray result=FeedReader.portal(html,url);
        if(result.length()!=1)throw new AssertionError(url+": expected one card, got "+result.length());
        return result.getJSONObject(0);
    }
    public static void main(String[] args)throws Exception {
        JSONObject ingatlan=first("<a href=\"/123\" class=\"listing-card\"><img alt=\"Kiadó lakás\"><span class=\"fw-bold fs-5 me-2\">195 000 Ft/hó</span>Budapest III. kerület, Csillag-hegy <span>Alapterület</span><b>61 m<sup>2</sup></b><span>Szobák</span><b>3</b></a>","https://ingatlan.com/budapest/kiado");
        equal("https://ingatlan.com/123",ingatlan.optString("url"),"ingatlan.com URL");
        equal("Budapest III. kerület, Csillaghegy",ingatlan.optString("locationAddress"),"ingatlan.com area");
        number(195000,ingatlan,"priceHuf");number(61,ingatlan,"areaM2");number(3,ingatlan,"rooms");

        JSONObject megveszlak=first("<a href=\"/hirdetes/kiado-lakas-budapest-3-kerulet-124\" class=\"noclick hirdetesopen\"><div class=\"hirdetes_item_ar\">220 000 Ft/Hó</div><div class=\"hirdetes_item_cim\">Kiadó lakás Budapest III. kerület</div><div>Alapterület: 61 m2</div><div>Szobaszám: 2 + 1 fél</div></a>","https://megveszlak.hu/kiado-lakas-budapest");
        number(220000,megveszlak,"priceHuf");number(61,megveszlak,"areaM2");number(2.5,megveszlak,"rooms");

        JSONObject alberlet=first("<div class=\"advert\"><div class=\"advert-data\"><a href=\"/kiado-alberlet/budapest-III-kerulet-csillaghegy-utca-12-61m2-3-szoba_456\" class=\"item\"></a><span class=\"price\">195 000</span> Ft/hó 61 m<sup>2</sup><div class=\"rooms mb-1\">3 szoba</div><div class=\"address\">Csillaghegy utca 12. Budapest, III. kerület</div></div></div>","https://www.alberlet.hu/kiado_alberlet/budapest");
        number(195000,alberlet,"priceHuf");number(61,alberlet,"areaM2");number(3,alberlet,"rooms");

        JSONObject otthonterkep=first("<div class=\"card property mb-2\"><a href=\"https://otthonterkep.hu/ingatlan/kiado+lakas/budapest-iii-kerulet/csillaghegy/123\" class=\"card-header-link\">Budapest III. kerület Csillaghegy</a><h4 class=\"fw-price\">195 000 Ft</h4><div>Alapterület: 61.00m<sup>2</sup></div><div>Szobaszám: 3</div></div>","https://otthonterkep.hu/kiado+ingatlan/budapest");
        number(195000,otthonterkep,"priceHuf");number(61,otthonterkep,"areaM2");number(3,otthonterkep,"rooms");

        JSONObject ingatlanok=first("<div class=\"col-md-6 col-lg-6 estate-list-item\" data-original-url=\"https://ingatlanok.hu/alberlet/kiado/lakas/123\"><div class=\"fp_price\">195 000 Ft</div><h3>Kiadó lakás Budapest III. kerület</h3><div>Méret: 61 m<sup>2</sup></div><div>Szobák: 3</div></div>","https://ingatlanok.hu/kiado/lakas/budapest");
        number(195000,ingatlanok,"priceHuf");number(61,ingatlanok,"areaM2");number(3,ingatlanok,"rooms");

        try {FeedReader.portal("<html><app-root></app-root><script src=\"runtime.ab12.js\"></script></html>","https://www.zenga.hu/budapest+kiado+ingatlan");throw new AssertionError("Zenga app shell must be reported as a source error");}
        catch(JSONException expected) {if(!expected.getMessage().contains("JavaScriptes"))throw expected;}
        System.out.println("5 portal card parsers and JavaScript-shell error handling passed");
    }
}

package hu.codelayer.foresthome;

import android.content.Context;
import android.location.Address;
import android.location.Geocoder;
import org.json.JSONObject;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Area-only fallback from an explicit location field, never from an ambiguous prose snippet. */
final class LocationResolver {
    private static final Pattern NEIGHBORHOOD=Pattern.compile("(?iu)^\\s*Budapest\\s*,?\\s*([IVXLCDM]+)\\.?\\s*kerület\\s*,\\s*([^,]+?)\\s*$",Pattern.UNICODE_CASE);
    private static final Pattern STREET=Pattern.compile(RegexCompat.unicodeWordBoundaries("(?iu)\\b(utca|út|tér|körút|sétány|köz|sor|dűlő|lépcső)\\b"));
    private LocationResolver() {}
    static boolean apply(Context context,JSONObject item) {return apply(context,item,true);}
    static boolean apply(Context context,JSONObject item,boolean allowGeocoder) {
        if("point".equals(item.optString("locationPrecision")))return false;
        String address=item.optString("locationAddress","");
        Matcher m=NEIGHBORHOOD.matcher(address);if(!m.matches())return false;
        String name=m.group(2).trim();if(name.isEmpty()||STREET.matcher(name).find())return false;
        try {
            if("III".equalsIgnoreCase(m.group(1))&&"Csillaghegy".equalsIgnoreCase(name.replace("-",""))) {
                set(item,47.5861629,19.0507049,"47.5755704,19.0252812,47.6066859,19.0728392","Csillaghegy városrész · közelítő terület");
                return true;
            }
            if(!allowGeocoder||!Geocoder.isPresent())return false;
            List<Address> found=new Geocoder(context,Locale.forLanguageTag("hu-HU"))
                    .getFromLocationName("Budapest, "+m.group(1)+". kerület, "+name,1,47.3,18.8,47.7,19.4);
            if(found==null||found.isEmpty()||!found.get(0).hasLatitude()||!found.get(0).hasLongitude())return false;
            double lat=found.get(0).getLatitude(),lon=found.get(0).getLongitude();
            if(lat<47.3||lat>47.7||lon<18.8||lon>19.4)return false;
            // If the portal supplied a district polygon, reject a geocoder answer in a different district.
            String[] portal=item.optString("locationBounds","").split(",");
            if(portal.length==4) {
                double south=Double.parseDouble(portal[0]),west=Double.parseDouble(portal[1]),north=Double.parseDouble(portal[2]),east=Double.parseDouble(portal[3]);
                if(lat<south||lat>north||lon<west||lon>east)return false;
            }
            // The device geocoder provides a representative point, not the official neighborhood boundary.
            set(item,lat,lon,(lat-.007)+","+(lon-.012)+","+(lat+.007)+","+(lon+.012),name+" városrész · becsült környék (nem telekhatár)");
            return true;
        }catch(Exception ignored){return false;}
    }
    private static void set(JSONObject item,double lat,double lon,String bounds,String label)throws Exception {
        item.put("latitude",lat).put("longitude",lon).put("locationBounds",bounds)
                .put("locationPrecision","area").put("locationLabel",label);
    }
}

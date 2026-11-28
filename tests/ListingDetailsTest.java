package hu.codelayer.foresthome;

public final class ListingDetailsTest {
    private static void check(boolean condition,String label) {
        if(!condition)throw new AssertionError(label);
    }
    public static void main(String[] args) {
        String html="<strong>Fűtés:</strong><span>Egyéb<br></span>"+
                "<script>mymap.setView(new L.LatLng(47.5101170, 19.1304610), 15.5);</script>"+
                "<p class=\"prop-copy description minimize\">"+
                "A lakás berendezett és gépesített.<br>Fűtés: Gázkonvektoros fűtés.<br>"+
                "Erkélyes szoba, kertre néző ablakkal. Nincs tároló. Klímával felszerelt."+
                "</p><p class=\"prop-copy\">Szomszédos hirdetés: bútorozatlan</p>";
        ListingDetails d=ListingDetails.parse(html);
        check(d.description.contains("Gázkonvektoros"),"description extracted");
        check(!d.description.contains("Szomszédos"),"unrelated text excluded");
        check("gas".equals(d.heating),"prose overrides generic heating");
        check(Boolean.TRUE.equals(d.furnished),"furnished in prose");
        check(Boolean.TRUE.equals(d.airConditioning),"air conditioning in prose");
        check(Boolean.TRUE.equals(d.terrace),"balcony in prose");
        check(Boolean.TRUE.equals(d.gardenView),"garden view in prose");
        check(Boolean.FALSE.equals(d.storage),"explicit absence of storage");
        check(Double.valueOf(47.510117).equals(d.latitude)&&Double.valueOf(19.130461).equals(d.longitude),"listing map point");
        check(Double.valueOf(70).equals(ListingDetails.fromDescription("Kiadó 70 m²-es, 3 szobás lakás.").areaM2),"area in prose");
        check(Double.valueOf(3).equals(ListingDetails.fromDescription("Kiadó 70 m²-es, 3 szobás lakás.").rooms),"rooms in prose");
        check(ListingDetails.fromDescription("40 m² terasz, kényelmes udvar.").areaM2==null,"terrace size is not home area");
        ListingDetails absent=ListingDetails.parse("<p class=\"prop-copy description\">Nem bútorozott. A kert közös használatú.</p>");
        check(Boolean.FALSE.equals(absent.furnished),"negative furnishing");
        check(absent.gardenView==null,"garden access is not garden view");
        check(ListingDetails.parse("<h2>Más hirdetések</h2>").description.isEmpty(),"missing description");
        String csillag="<p class=\"mb-1\"><strong>Cím:</strong> Budapest, III. kerület, Csillaghegy</p>"+
            "<p class=\"prop-copy description\">Kiadó ház az erdő mellett.</p>"+
            "<script>var geoJson = {\"geometry\": {\"type\": \"Polygon\",\"coordinates\": [[[18.98,47.57],[19.08,47.60],[18.98,47.57]]]} }; layer = L.geoJSON(geoJson);</script>";
        ListingDetails area=ListingDetails.parse(csillag);
        check("area".equals(area.locationPrecision),"neighborhood precision");
        check("Csillaghegy városrész · területi közelítés".equals(area.locationLabel),"named neighborhood overrides broad portal polygon");
        check(Math.abs(area.latitude-47.5861629)<0.00001,"Csillaghegy center");
        ListingDetails hyphen=ListingDetails.parse(csillag.replace("Csillaghegy","Csillag-hegy")
                .replace("</p><p class=\"prop-copy description\">", "</p><script>mymap.setView(new L.LatLng(47.51,19.01),13);</script><p class=\"prop-copy description\">"));
        check("area".equals(hyphen.locationPrecision)&&Math.abs(hyphen.latitude-47.5861629)<0.00001,"neighborhood beats approximate portal point");
        String marked=csillag.replace("Csillaghegy","Óbuda");
        ListingDetails polygon=ListingDetails.parse(marked);
        check("area".equals(polygon.locationPrecision)&&polygon.locationBounds.startsWith("47.57,18.98"),"portal polygon bounds");
        String exact=html.replace("<strong>Fűtés:","<p><strong>Cím:</strong> Budapest, XIV. kerület, Fogarasi út 10.</p><strong>Fűtés:");
        check("point".equals(ListingDetails.parse(exact).locationPrecision),"address with portal point");
        System.out.println("21 description and location assertions passed");
    }
}

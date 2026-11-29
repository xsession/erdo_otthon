# ErdőOtthon web — Docker

A projekt Android alkalmazásának böngészőben használható változata. A felület tartalmazza a keresési és ingatlanszűrőket, mentett és elrejtett hirdetéseket, forráskezelést, kézi Facebook/import funkciót, világos/sötét témát, hirdetésenkénti környéktérképeket, Budapest áttekintő térképet, közösségi közlekedési és üzletpontokat, valamint az elérhető rendőrségi eseményadatok havi idősorát és térképi pontjait.

## Indítás Docker Compose-szal

1. Docker Engine és Docker Compose szükséges.
2. Másold a mintát `.env` néven, és adj meg egy saját, hosszú jelszót:

   ```sh
   cp .env.example .env
   ```

3. Indítsd el a szolgáltatást:

   ```sh
   docker compose up -d --build
   ```

4. Nyisd meg a `http://localhost:8080` címet. A böngésző Basic Auth ablakában add meg az `.env`-ben beállított jelszót; a felhasználónév tetszőleges.

A konténer ellenőrző végpontja a `/health`. Az adatbázis a `erdo-otthon-data` nevű Docker volume-ban marad meg frissítés és újraindítás után. Leállítás: `docker compose down`; a tartós adatot is törlő `docker compose down -v` parancsot csak akkor használd, ha valóban ki akarod üríteni a mentett adatbázist.

## Szerverre telepítés

Alapból a szolgáltatás csak a gép helyi interfészén (`127.0.0.1`) érhető el. Nyilvános szerveren állítsd a `WEB_BIND=0.0.0.0` értéket, és tedd HTTPS-t biztosító reverse proxy mögé. A proxy továbbítsa a `Host` fejlécet, a hitelesítést pedig hagyja az alkalmazásnál. Egyetlen közös jelszó védi az egész adatbázist; több felhasználó nem kap külön fiókot vagy elkülönített listát.

Frissítés után a `docker compose up -d --build` újraépíti és újraindítja a webalkalmazást, a külön volume-ban tárolt adatbázist megtartva. A Docker image nem fut root felhasználóként, csak a szükséges adatkönyvtár írható, és nincs benne külső Python-csomagfüggőség.

## Adatforrások és korlátok

- Az induló forráslista a Költözzbe, ingatlan.com, Zenga, Jófogás, megveszLAK, Albérlet.hu, Otthontérkép és Ingatlanok nyilvános keresőoldalait tartalmazza. A megveszLAK-ról külön figyeli a 250 000 Ft alatti, a magánszemélytől kiadó és az olcsó budapesti albérleteket, a XVII. kerületet, valamint Vecsés, Gyál, Üllő, Gyömrő és Monor albérleteit. Kézi HTTPS RSS/Atom vagy JSON adatfolyam is hozzáadható.
- A portálok nyilvános HTML-kártyáit olvassa; egy portál oldalváltozása, JavaScriptes megjelenítése vagy kérésszűrése forráshibát okozhat. Sikertelen lekérés nem törli a már tárolt találatokat, és a Források fülön látszik az állapot.
- A Facebook Marketplace és a privát csoportok tartalmát a szolgáltatás nem olvassa automatikusan; zárt csoportokhoz lásd a „Zárt Facebook-csoportok” részt. A csoport elmenthető, az egyes hirdetések URL-je kézzel/importálással adható hozzá. A Keresés fülön 15 figyelt albérletes csoportnév Facebook-csoportkeresésként nyitható meg; csatlakozás után a csoport facebook.com/groups/… linkjét a Források fülön lehet elmenteni.
- A közlekedési, üzleti és rendőrségi térképréteg a projektbe csomagolt budapesti adatpillanatképeket használja. A térképcsempék az OpenStreetMap szolgáltatásából töltődnek be, ezért böngészőnek internetelérés kell. A rendőrségi pontok közelítő, nem teljes körű adatok; nem biztonsági pontszámok.
- **Helymeghatározás:** a hirdetés szövegéből kiolvassa a budapesti kerületet (római vagy arab számmal), a környező települést (Vecsés, Gyál, Üllő, Gyömrő, Monor, Pécel stb.) és az utcát/házszámot. Utcás címnél az OpenStreetMap Nominatim adja a becsült pontot (legfeljebb 1 kérés/mp, frissítésenként legfeljebb `GEOCODE_LIMIT_PER_REFRESH`, alapból 120; az eredmény az adatbázisban gyorsítótárazva, a sikertelen keresés 30 nap után újrapróbálva). A találatot csak akkor fogadja el, ha a hirdetés kerületébe/településébe esik. Utca nélkül a kerület vagy település teljes, szaggatott területe jelenik meg (OSM-pillanatkép: `web/places.tsv`, 2026-11-28, ODbL). A címkék jelzik, hogy házszám, utca vagy csak terület alapján becsült a hely. Kikapcsolás: `GEOCODE=false`. A rendőrségi, BKK- és üzletadatok csak a budapesti adatdobozon belül (47,3–47,7 / 18,8–19,4) érhetők el, így pl. Monornál ezek hiányoznak.
- A hirdetésből hiányzó címet, erdőtávolságot vagy felszereltséget nem találja ki. Az ismert Csillaghegy/Csillag-hegy megnevezés területi középpontot és szaggatott környékhatárt adhat, nem pontos épülethelyet.

## Helyi ellenőrzés

```sh
python3 -m unittest discover -s web/tests -v
python3 -m py_compile web/server.py
node --check web/assets/bridge.js
node --check web/assets/app.js
```

## Zárt Facebook-csoportok

A zárt csoportok tartalmát csak bejelentkezett tagok látják, ezért a szerver nem tölti le őket, és nem kér Facebook-jelszót. Helyette a Források fülön található **ErdőOtthon FB-gyűjtő** könyvjelző (forrás: `web/assets/fb-collector.js`) a saját böngésződben fut:

1. Húzd a linket a könyvjelzősávra.
2. Nyisd meg a csoportot a Facebookon tagként, és görgess, ameddig szeretnéd.
3. Kattints a könyvjelzőre: a már betöltött bejegyzések szövegét és linkjét JSON-ként a vágólapra másolja. Nem görget, nem küld kérést, a hozzászólásokat kihagyja.
4. Illeszd be a „Zárt Facebook-csoportok” mezőbe, és importáld.

Az import létrehozza (vagy frissíti) a csoportot forrásként, kihagyja a lakást kereső bejegyzéseket, és a szövegből kiolvassa az árat (pl. „230e/hó”, „195k”, „220 000 Ft/hó”), a kerületet vagy települést és a csalásra utaló fordulatokat. Ugyanaz a bejegyzés újraimportálva nem duplikálódik. A Facebook-bejegyzések csak a privát (Docker) adatbázisban maradnak, a nyilvános GitHub Pages pillanatképbe nem kerülnek; a Pages-változatban az import nem érhető el. A Facebook felülete gyakran változik, ezért a gyűjtő idővel kevesebb bejegyzést találhat; tartsd be a csoport szabályait.

## Hirdető- és fotóellenőrzés

Minden frissítés után a szolgáltatás legfeljebb `DETAIL_LIMIT_PER_REFRESH` (alapból 80) hirdetés adatlapját tölti le (egyszerre 3-at; hibánál 6 óra, egyébként 7 nap múlva újra), és hirdetésenként legfeljebb `PHOTOS_PER_LISTING` (alapból 6) fotót. A kártyán a „Hirdető és fotók” rész jelzéseket mutat, nem pontszámot:

- **Hirdető:** magánszemély vagy iroda/cég (ha a portál megmondja), hány hirdetése van a gyűjtésben, valamint sok hirdetés úgy, hogy nem irodaként hirdet. Személyneveket (magánhirdető, ügynök) nem tárol és nem tesz közzé, csak névtelen kulcsot; cégnevet igen.
- **Szöveg:** tipikus csalási fordulatok (kaució/foglaló a megtekintés előtt, „külföldön vagyok”, kulcs futárral, Western Union/kripto, csak e-mail/WhatsApp), ugyanaz a leírás más helyszínű hirdetésben, illetve az m²-ár a kerületi medián 55%-a alatt.
- **Fotók:** a fájl metaadataiban jelölt AI-eredet (IPTC DigitalSourceType, C2PA), AI-generátor vagy Stable Diffusion paraméterek, szerkesztőprogram (csak tájékoztatás). Ugyanaz a fotó más helyszínű hirdetésben figyelmeztetés; másik hirdetőnél azonos helyszínen óvatossági jel; azonos helyszínen ismeretlen hirdetőnél tájékoztatás (valószínűleg ugyanaz a lakás más portálon). Az újratömörített másolatokat a perceptuális hash csak akkor ismeri fel, ha a Pillow telepítve van (a GitHub Actions telepíti; a Docker-image nem, ott csak a bájtra azonos fotók egyeznek).

**Korlát:** hogy egy fotó mennyire AI-val készült vagy módosított, ingyenes eszközzel nem mérhető megbízhatóan, és a portálok általában törlik a metaadatokat. A „nincs figyelmeztető jel” tehát nem jelenti, hogy a hirdetés valódi; megtekintés előtt ne utalj pénzt.

## GitHub Pages pillanatkép

A `.github/workflows/pages.yml` minden pushnál és pull requestnél lefuttatja a teszteket. A `main` ágon, valamint hatóránként ütemezve (és kézzel a *Run workflow* gombbal) a `web/build_static.py` lekéri a forrásokat, és egy csak olvasható statikus változatot tesz közzé GitHub Pagesen. Az adatbázist a futások között az Actions cache őrzi, így az első megjelenés dátuma megmarad.

Beállítás egyszer: a repóban *Settings → Pages → Build and deployment → Source: GitHub Actions*.

A Pages-oldal **nyilvános és jelszó nélküli**. Csak az automatikus források hirdetései kerülnek bele; Facebook-csoport, kézi import, mentés és elrejtés nem. A mentés és az elrejtés a látogató böngészőjében (localStorage) tárolódik. Forrás hozzáadása, kézi import és azonnali frissítés ott nem működik; ezekhez a Docker vagy az Android változat kell.

Helyi próba:

```sh
python3 web/build_static.py --out _site --db .cache/foresthome.sqlite3
python3 -m http.server 8090 --directory _site
```

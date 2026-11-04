# Lahtivajan lämpömittari metsästysseuralle

*Opas sille, joka haluaa tietää vajan lämpötilan kotisohvalta – ja milloin hirvi on riippunut tarpeeksi.*

Riiputus onnistuu, kun liha saa olla riittävän kauan sopivassa lämpötilassa: ei
jäässä, mutta ei liian lämpimässäkään. Yleinen nyrkkisääntö on **40
vuorokausiastetta** (°Cd). Esimerkiksi viisi vuorokautta +8 asteessa tai
kahdeksan vuorokautta +5 asteessa tuottaa saman tuloksen. Hankaluutena on, että vajan
lämpötilaa pitää käydä katsomassa ja laskut tehdä itse.

Tällä oppaalla vajaan saadaan pieni laite, joka

- mittaa vajan (ja halutessa ulkoilman) lämpötilan ja kosteuden muutaman
  minuutin välein
- näyttää lukemat jokaisen seuran jäsenen puhelimessa
- **laskee vuorokausiasteet** saaliille ja kertoo, milloin tavoite täyttyy
- **hälyttää puhelimeen**, jos vajassa on liian lämmintä tai jos se menee pakkaselle.

Mitään ohjelmointia tai juottamista ei tarvita. Tarvitaan vähän ostoksia, tietokone
yhtä kertaa varten ja noin tunti aikaa.

---

## Sisällys

1. [Miten kokonaisuus toimii](#1-miten-kokonaisuus-toimii)
2. [Ostoslista](#2-ostoslista)
3. [Mitä se maksaa](#3-mitä-se-maksaa)
4. [Käyttöönotto vaihe vaiheelta](#4-käyttöönotto-vaihe-vaiheelta)
5. [Seuran jäsenet mukaan](#5-seuran-jäsenet-mukaan)
6. [Rajat ja hälytykset](#6-rajat-ja-hälytykset)
7. [Saalis vajaan: laskuri päälle – ja pois](#7-saalis-vajaan-laskuri-päälle--ja-pois)
8. [Kun jokin ei toimi](#8-kun-jokin-ei-toimi)
9. [Osaaville: laajennukset](#9-osaaville-laajennukset)
10. [Hyvä tietää](#10-hyvä-tietää)

---

## 1. Miten kokonaisuus toimii

```
 RuuviTag-anturi  ──Bluetooth──▶  Pico-minitietokone  ──WiFi──▶  4G-reititin  ──netti──▶  palvelin
 (vajassa, paristo)               (USB-laturissa)                 (SIM-kortti)            (r.pakast.in)
                                                                                              │
                                                     seuran jäsenten puhelimet  ◀─────────────┘
```

- **RuuviTag Pro** on suomalainen, kestävä pieni anturi. Se toimii paristolla
  vuosia ja lähettää lukemansa lähistölle Bluetoothilla. Sitä ei tarvitse
  yhdistää mihinkään: Pico kuulee kaikki lähellä olevat RuuviTagit itsestään.
- **Raspberry Pi Pico 2 WH** on postimerkin kokoinen minitietokone. Se kuuntelee
  anturia ja lähettää lukemat eteenpäin. Virran se saa tavallisesta USB-laturista.
- **4G-reititin** tuo vajaan netin SIM-kortilla, aivan kuten puhelin. Pico
  liittyy sen WiFi-verkkoon.
- **Palvelin** tallentaa lukemat. Selaimella ne näkee osoitteesta
  [r.pakast.in](https://r.pakast.in), eikä sovelluskaupasta tarvitse asentaa mitään.

> **Miksi erillinen reititin, kun pienempikin ratkaisu olisi olemassa?** Pico
> osaa lähettää lukemat myös ilman reititintä, kun siihen liittää pienen
> NB-IoT-modeemin (ks. [kohta 9](#9-osaaville-laajennukset)). Reititin maksaa
> vähän enemmän, mutta siitä on muutakin hyötyä: **samaan verkkoon voi myöhemmin
> liittää riistakameran tai valvontakameran** tai vaikka läppärin. Siksi se
> on tämän oppaan ykkössuositus.

**Tarvitaan:** vajalle **sähköt** (yksi tai kaksi pistorasiapaikkaa) ja
**4G-kuuluvuus**. Jos puhelin saa vajalla netin, reititinkin saa.

---

## 2. Ostoslista

Hinnat on tarkistettu marraskuussa 2026, ja ne sisältävät arvonlisäveron. Hinnat
ja saatavuus muuttuvat, joten tarkista ne ennen tilaamista.

### Triopakilta (verkkokauppa, [triopak.fi](https://www.triopak.fi)) – elektroniikka

| Tuote | Hinta | Huomioita |
|---|---|---|
| [Raspberry Pi Pico 2 WH](https://www.triopak.fi/fi/tuote/RASPBERRY-PICO2-WH) | 15,50 € | **Juuri tämä malli**: "2" ja "W" ovat tärkeät. Vanhempi Pico W ei käy. H-kirjain tarkoittaa valmiiksi juotettuja piikkirimoja. Niitä ei tässä käytössä tarvita, mutta niistä ei ole haittaakaan, ja ne helpottavat laajentamista myöhemmin. |
| [USB-virtalähde 5 V 1 A](https://www.triopak.fi/fi/tuote/POSC05100A-WH-USB) | 5,95 € | Mikä tahansa vanha puhelinlaturi käy yhtä hyvin. |
| [USB-kaapeli A – micro-USB, 1 m](https://www.triopak.fi/fi/tuote/USBAUSBMICRO-1M) | 2,50 € | Picossa on **micro-USB**-liitin (vanhempien Android-puhelinten liitin). Kaapelin pitää siirtää myös dataa, koska sillä ladataan ohjelma Picoon. Pelkät latauskaapelit eivät aina siirrä dataa. |
| [Muovikotelo 1551KBK, 80 × 40 × 20 mm](https://www.triopak.fi/fi/tuote/1551KBK) | 4,40 € | Pico mahtuu siihen hyvin. Kaapelille porataan reikä päätyyn. Myös rasia, johon kaapelin saa sisään, kelpaa. |

Triopakilta tulee lisäksi postikulut.

### Motonetista – anturi ja reititin

| Tuote | Hinta | Huomioita |
|---|---|---|
| [RuuviTag Pro 4in1](https://www.motonet.fi/tuote/ruuvitag-pro-4in1-bluetooth-anturi?product=95-02937) | 54,90 € | Lämpötilan mittaustarkkuus ±0,1 °C. Mittaa myös kosteuden ja ilmanpaineen. Kotelo on vesitiivis. Paristo on mukana. **Toinen anturi ulos** on mukava lisä: silloin näkee, kuinka paljon vaja tasaa ulkolämpötilaa. |
| [TP-Link TL-MR6400 4G-reititin](https://www.motonet.fi/tuote/tp-link-tl-mr6400-4g-reititin?product=47-6822) | 69,90 € | Verkkovirralla toimiva reititin, jossa on SIM-korttipaikka. Myös [TP-Link TL-MR100](https://www.gigantti.fi/product/788003) (Gigantti ja muut) käy, ja se on usein hieman halvempi. **Akulla toimivaa taskureititintä ei kannata ostaa**, koska jatkuva lataus kuluttaa akun loppuun. |

### Liittymä

| Tuote | Hinta | Huomioita |
|---|---|---|
| [Telia Prepaid](https://www.telia.fi/kauppa/liittymat/prepaid) | 4,90 € | Hintaan sisältyy 7 € saldoa. Netti maksaa **0,01 € megatavulta**, eikä liittymässä ole kuukausimaksua. Lämpötilat kuluttavat vain noin megatavun kuussa. |

Mikä tahansa muu liittymä käy myös, esimerkiksi operaattorin "IoT"- tai
"laite"-liittymä tai seuran ylimääräinen datakortti.

> **Jos samaan reitittimeen liitetään kamera**, megatavuhintainen prepaid
> tulee nopeasti kalliiksi: yksi riistakameran kuva on jo megatavun luokkaa. Valitse
> silloin kuukausimaksullinen datapaketti tai -liittymä.

**Tarvitset lisäksi:** tietokoneen, jossa on USB-liitäntä (Windows tai Mac,
**kerran** ohjelman lataamiseen), puhelimen ja nipun nippusiteitä.

---

## 3. Mitä se maksaa

### Hankinta

| | Yksi anturi | Kaksi anturia (vaja + ulko) |
|---|---|---|
| Pico 2 WH, laturi, kaapeli, kotelo (Triopak) | 28,35 € | 28,35 € |
| Triopakin postikulut, arvio | ~7 € | ~7 € |
| RuuviTag Pro 4in1 | 54,90 € | 109,80 € |
| 4G-reititin TL-MR6400 | 69,90 € | 69,90 € |
| Telia Prepaid (sis. 7 € saldoa) | 4,90 € | 4,90 € |
| **Yhteensä noin** | **165 €** | **220 €** |

Seuralle se tekee yhden hirven lihan hinnasta murto-osan.

### Käyttö vuodessa

| | Arvio |
|---|---|
| Netti: lämpötilat, noin 1 Mt/kk | alle 0,20 € |
| Netti: reitittimen oma liikenne, muutama Mt/kk | noin 0,50–3 € |
| Prepaidin voimassapito: saldo pitää ladata **kerran vuodessa** | latauksen suuruus, esim. 10 € |
| Sähkö: Pico ja reititin noin 5 W, ympäri vuoden | noin 45 kWh eli 5–10 € |
| RuuviTagin paristo | vaihto muutaman vuoden välein, muutama euro |
| **Yhteensä noin** | **15–25 € vuodessa** |

Sähköä ja dataa säästää, kun laitteet irrottaa virrasta kauden ulkopuolella.
Prepaid-liittymä pysyy voimassa **12 kuukautta viimeisestä latauksesta**, joten
kalenteriin kannattaa merkitä vuosittainen muistutus.

---

## 4. Käyttöönotto vaihe vaiheelta

### Vaihe 1: Reititin kuntoon (kotona, 15 min)

1. **Poista SIM-kortin PIN-kysely.** Laita prepaid-SIM ensin omaan puhelimeesi
   ja poista PIN-kysely asetuksista (iPhone: *Asetukset → Mobiilidata →
   SIM-PIN*, Android: *Asetukset → Suojaus → SIM-kortin lukitus*). Näin
   reititin pääsee nettiin ilman, että sille tarvitsee syöttää PIN-koodia.
2. Siirrä SIM reitittimeen, kiinnitä antennit ja kytke reititin sähköihin.
3. Odota pari minuuttia, kunnes reitittimen 4G-valo palaa. Yhdistä puhelin
   reitittimen WiFi-verkkoon. **Verkon nimi (SSID) ja salasana lukevat
   reitittimen pohjassa olevassa tarrassa.** Kokeile, aukeaako jokin
   nettisivu.
4. **Kirjoita verkon nimi ja salasana muistiin.** Niitä tarvitaan seuraavassa vaiheessa.

### Vaihe 2: Ohjelma Picoon (kotona tietokoneella, 10 min)

1. Avaa tietokoneen selaimella [r.pakast.in](https://r.pakast.in) ja paina
   etusivun alalaidasta **Build firmware for a new device**.

   <img src="firmware-sivu.png" width="300" alt="Ohjelman rakennussivu: WiFi-verkko, salasana ja laitetunnus">

2. Täytä lomake:
   - **WiFi network**: reitittimen verkon nimi, tarkalleen samoin kirjoitettuna
     (isot ja pienet kirjaimet ratkaisevat)
   - **WiFi password**: reitittimen salasana
   - **Device ID**: sivu ehdottaa valmiiksi neljän merkin tunnusta, esim. `K7WJ`.
     **Kirjoita se muistiin** – se on vajasi "puhelinnumero", jolla
     lukemat löytyvät.
   - Muihin kohtiin ei tarvitse koskea.
3. Paina **Build**. Rakentaminen kestää noin minuutin. Lataa sitten valmis
   `.uf2`-tiedosto koneelle.
4. Siirrä ohjelma Picoon:
   1. Etsi Picosta ainoa pieni nappi, jossa lukee **BOOTSEL**.
   2. **Pidä nappia pohjassa** ja kytke samalla USB-kaapeli Picosta tietokoneeseen.
   3. Päästä nappi. Koneelle ilmestyy muistitikun tapaan uusi asema nimeltä
      **RP2350**.
   4. Kopioi ladattu tiedosto tälle asemalle.
   5. Asema katoaa itsestään parin sekunnin kuluttua. Se tarkoittaa, että ohjelma on
      ladattu eikä mikään mennyt vikaan.
5. Paina sivulla vielä **Add XXXX to my devices**, niin vajan sivu aukeaa ja
   jää selaimen muistiin.

> Pico ei tarvitse tietokonetta tämän jälkeen. Ohjelma säilyy Picossa, vaikka
> virta katkeaisi.

### Vaihe 3: Kokeilu kotona (5 min)

Vie reititin, Pico ja RuuviTag samaan huoneeseen:

1. Käynnistä RuuviTag: avaa kotelo ja vedä pariston suojaliuska pois, jos sellainen
   on, tai noudata pakkauksen ohjetta. RuuviTagin led välähtää.
2. Kytke Pico USB-laturiin.
3. Seuraa Picon pientä valoa:
   - **kaksi nopeaa välähdystä ja tauko** – lähetys onnistui, kaikki kunnossa
   - **hidas, tasainen vilkkuminen** – mitään ei ole vielä lähetetty; normaalia
     ensimmäisen puolen minuutin ajan
   - **nopea välkyntä** – lähetys ei onnistu: yleensä WiFi-verkon nimi tai
     salasana on väärin, tai reitittimellä ei ole nettiä
4. Avaa puhelimella [r.pakast.in](https://r.pakast.in) ja kirjoita laitetunnus
   kenttään **Device ID or code**. Paina **Add**. Ensimmäiset lukemat
   tulevat noin minuutissa, sen jälkeen viiden minuutin välein.

### Vaihe 4: Vajalle (15 min)

- **RuuviTag** ripustetaan vajaan suunnilleen ruhojen korkeudelle, irti
  seinästä ja pois oven ja ikkunan vierestä. Se ei saa koskea lihaan. Nippuside
  tai ruuvi riittää.
- **Toinen RuuviTag** (jos hankit) sijoitetaan ulos varjoon ja sateensuojaan,
  esimerkiksi räystään alle pohjoisseinälle.
- **Pico koteloineen ja reititin** sijoitetaan sinne, missä on sähköt, alle
  kymmenen metrin päähän RuuviTagista. Seinät heikentävät Bluetoothia, joten
  vajassa tai sen seinän takana on varmin paikka.
- Tarkista Picon valo ja puhelimesta, että lukemat juoksevat.

---

## 5. Seuran jäsenet mukaan

Tämä on helppoa: **jaa laitetunnus** (esim. `K7WJ`) seuran WhatsApp-ryhmään. Jokainen jäsen
tekee näin:

1. Avaa puhelimella [r.pakast.in](https://r.pakast.in).
2. Kirjoittaa tunnuksen kenttään **Device ID or code** ja painaa **Add**.
3. Lisää sivun puhelimen kotinäytölle, niin se aukeaa kuin sovellus: iPhonessa
   *Jaa → Lisää Koti-valikkoon*, Androidissa *⋮ → Lisää aloitusnäytölle*.

<img src="etusivu.png" width="300" alt="Etusivu: vajan kortti, laitetunnuksen syöttökenttä ja ilmoitusten valinta">

Tunnuksia ja salasanoja ei tarvita. Sivu muistaa laitteen tällä selaimella.

> **Huom:** kuka tahansa tunnuksen tietävä näkee lukemat ja voi muuttaa
> nimiä, rajoja ja laskureita. Pidä tunnus siis seuran kesken. Lämpötiloissa ei
> ole juuri salattavaa, ja tämä on yksinkertaisin tapa. Jos haluat
> lukemat vain nimetyille henkilöille, ks. [kohta 10](#10-hyvä-tietää).

---

## 6. Rajat ja hälytykset

Napauta laitteen kortista vajan sivu auki. Jokaisella anturilla on oma korttinsa:
mittari, vuorokauden käyrä ja kosteus.

<img src="laitesivu.png" width="300" alt="Laitteen sivu: mittari, käyrä ja kosteus">

> Kuvissa on esimerkkilaite, jossa anturi on nimetty "Liiteriksi". Sinun laitteessasi
> anturin nimenä näkyy aluksi tunniste, kunnes nimeät sen.

### Nimi ja lämpörajat

Paina anturin kortin **rataskuvaketta** (⚙):

<img src="asetukset.png" width="300" alt="Anturin asetukset: nimi, lämpörajat ja hälytykset">

- **Name**: esimerkiksi *Lahtivaja* tai *Ulkona*.
- **Temperature bands**, suositus riiputukseen:
  - **OK between: 2 – 7.** Riiputukselle ihanteellinen alue.
  - **Alert below / above: 0 – 10.** Alle nollan liha jäätyy eikä mureudu;
    yli kymmenessä asteessa bakteerit kasvavat nopeammin kuin liha kypsyy.
  - Rajojen välinen alue (0–2 ja 7–10 astetta) on "varoitus": vielä ei
    hätää, mutta tilannetta kannattaa seurata.
- Paina **Save**.

Nämä asetukset ovat **yhteiset kaikille**, jotka seuraavat laitetta.
Sopikaa siis, kuka niitä muuttaa.

Mittari näyttää rajat väreinä. Alla vajassa on 11,9 astetta – punaisella, liian
lämmin:

<img src="rajat-mittarissa.png" width="300" alt="Mittari, jossa rajat näkyvät väreinä">

### Hälytykset puhelimeen

Hälytykset ovat **puhelinkohtaisia**: jokainen jäsen valitsee itse, mistä
hänen puhelimensa piippaa.

1. Ruksaa etusivun alaosasta **Notifications on this browser** ja salli
   ilmoitukset, kun puhelin kysyy.
   - **iPhone:** sivu pitää ensin lisätä kotinäytölle ja avata sieltä.
     Vaiheet kuvineen: [Getting a notification on an iPhone](../iphone-notifications.md).
2. Avaa anturin asetukset (⚙) ja valitse kohdasta **Notify this browser when**:
   - **it goes into an alert band** – kun lämpö menee hälytysrajan yli tai alle (suositus)
   - **it goes into a warning band** – jo varoitusalueella (vapaaehtoinen)
   - **it comes back to OK** – kun tilanne on taas kunnossa
3. Etusivun laitekortissa on lisäksi **Notify if it stops reporting**. Kun se on
   päällä, saat tiedon, jos vajalta ei kuulu mitään: sähkökatko, reitittimen
   saldo loppu tai laturi irronnut.

---

## 7. Saalis vajaan: laskuri päälle – ja pois

**Vuorokausiastelaskuri** laskee lämpötilan ja ajan tulon: kuinka kauan liha
on riippunut ja kuinka lämpimässä. Pakkasaika ei kerrytä laskuria, eikä se myöskään
vähennä jo kertynyttä.

### Kun ruho ripustetaan

1. Paina vajan anturin kortista **ajastinkuvaketta** (⏱, rattaan vieressä).
2. Kirjoita kohtaan **What is hanging** esimerkiksi *Hirvi, vasa* tai *Hirvi, sonni 12.10.*
3. **Target** on valmiiksi 40 °Cd. Moni pitää 60 astetta parempana maun
   kannalta.
4. **Hung since** on valmiiksi "nyt". Jos ruho ripustettiin jo eilen, vaihda
   oikea päivä ja kellonaika, niin laskuri laskee mukaan myös jo kertyneet tunnit.
5. Paina **Start**.

<img src="laskurin-aloitus.png" width="300" alt="Laskurin aloitus: mitä riippuu, tavoite ja ripustusaika">

Laskuri näkyy anturin kortilla ja kertoo arvion valmistumisesta, esim.
*"About 3 d left, done Sun 02:38"*. Aluksi arvio lasketaan sen hetkisestä
lämpötilasta, ja se tarkentuu, kun lukemia kertyy.

<img src="laskurit.png" width="300" alt="Laskurit kortilla: yksi valmis, muut kesken">

Jokaisella saaliilla voi olla oma laskurinsa: vasa ja sonni voivat riippua
rinnakkain eri tavoitteilla.

**Ilmoitukset laskurista:** anturin asetuksissa (⚙), kohdassa *Degree-day counters*,
jokaisella laskurilla on valinnat **a day before** (vuorokautta ennen) ja
**when reached** (kun tavoite täyttyy). Ne ovat päällä valmiiksi. Ilmoitus
tulee jokaiseen puhelimeen, jonka listalla vaja on ja jossa etusivun
**Notifications on this browser** on päällä (kohta 6). Valinnat ovat yhteiset:
jos joku ottaa ruksin pois, ilmoitus jää tulematta kaikilta.

### Kun liha otetaan alas – muista poistaa laskuri!

Kun tavoite täyttyy, laskuri näyttää vihreää: *"Target reached"*. Laskuri jatkaa
silti laskemista, kunnes sen poistaa, koska liha ei välttämättä lähde vajasta
heti.

**Kun ruho on otettu alas, paina laskurin roskakorikuvaketta** (🗑). Muuten
vanha laskuri jää kortille sotkemaan ja luulemaan, että lihaa on yhä vajassa.
Sopikaa seurassa, kuka poistaa: esimerkiksi se, joka vie lihat paloiteltaviksi.

---

## 8. Kun jokin ei toimi

| Oire | Todennäköinen syy ja korjaus |
|---|---|
| Picon valo välkkyy nopeasti | WiFi-nimi tai -salasana on väärin, tai reitittimellä ei ole nettiä. Tarkista reitittimen 4G-valo ja liittymän saldo. Jos nimi tai salasana oli väärin, rakenna ohjelma uudelleen **samalla laitetunnuksella** (vaihe 2) ja lataa se Picoon. |
| Pico ei valaise lainkaan | Laturi tai kaapeli. Kokeile toista laturia. |
| Asema "RP2350" ei ilmesty koneelle | BOOTSEL-nappi pitää olla pohjassa **kaapelia kytkettäessä**. Kokeile toista kaapelia, sillä osa kaapeleista on pelkkiä latauskaapeleita. |
| Lukemat tulevat, mutta anturia ei näy | RuuviTag on liian kaukana tai paksun seinän takana, tai sen paristo on lopussa. Tuo Pico lähemmäs. |
| Sivu sanoo laitteen olevan hiljaa | Sähkökatko, reititin jumissa tai saldo lopussa. Irrota reititin ja Pico hetkeksi virrasta. |
| Ilmoitukset eivät tule | Onko **Notifications on this browser** päällä *tällä* puhelimella? iPhonessa sivun pitää olla lisätty kotinäytölle. Onko anturille asetettu rajat (kohta 6)? |

---

## 9. Osaaville: laajennukset

Nämä eivät ole tarpeen, mutta ne ovat mahdollisia:

- **Ilman reititintä: NB-IoT-modeemi.** [SIM7028 NB-IoT -kortti](https://www.triopak.fi/fi/tuote/WS-25349)
  (Triopak 29,90 €) kytketään Picoon muutamalla hyppylangalla. Se lähettää lukemat
  suoraan matkapuhelinverkon IoT-kaistalla. Telia Prepaid toimii tähänkin.
  Säästät reitittimen hinnan ja sähköt, mutta vajalle ei tule WiFiä
  kameroille. Kytkentä ja asetukset: [SIM7028 NB-IoT HAT](../../README.md#sim7028-nb-iot-hat).
  Ohjelman rakennussivulla kohtaan *Radio* jätetään silloin *Detect at boot*,
  jolloin Pico käyttää modeemia, kun se löytyy.
- **Pieni näyttö Picoon**, joka näyttää lämmöt suoraan vajassa:
  [OLED display](../../README.md#oled-display).
- **Langallinen DHT22-anturi** RuuviTagin rinnalle:
  [DHT22](../../README.md#dht22).
- **Oma palvelin** seuran omalle koneelle tai virtuaalipalvelimelle, jos
  demopalvelimen tarjoama varmuus ei riitä: [Server](../../README.md#server).
- **Lukemat vain seuran jäsenille.** Kun laitteen ohjelma rakennetaan
  kirjautuneena valinnalla *Encrypt and sign transmissions*, lukemat kulkevat
  salattuina ja laite voidaan rajata vain nimetyille käyttäjille. Kirjautumiseen
  ei tarvita salasanaa: se tehdään puhelimen sormenjäljellä tai kasvotunnistuksella. Lisätietoa:
  [Security, in short](../../README.md#security-in-short).

---

## 10. Hyvä tietää

- **Palvelin [r.pakast.in](https://r.pakast.in) on ilmainen demopalvelin.**
  Se toimii hyvin, mutta sillä ei ole takuita: se voi olla välillä poissa
  käytöstä, ja tiedot voivat kadota. Lihan turvallisuudesta vastaa aina
  ihminen, ja vajassa kannattaa käydä silti. Laite on apuväline, ei vahti.
- **Salaamaton tila riittää tähän käyttöön.** Lämpötilatiedot kulkevat
  salaamattomina, ja tunnuksen tietävä näkee ne (kohta 5). Jos tämä
  arveluttaa, ks. salattu vaihtoehto [kohdasta 9](#9-osaaville-laajennukset).
- **RuuviTag kuuluu yleensä 10–30 metrin päähän**, seinien läpi vähemmän. Pico
  kuulee kaikki lähistön RuuviTagit, myös naapurin, ja ne näkyvät
  laitteen sivulla omina kortteinaan. Ylimääräisen kortin voi nimetä tai
  jättää huomiotta.
- **Lisää antureita:** samaan Picoon voi liittää jopa kahdeksan RuuviTagia,
  esimerkiksi kaksi vajaa tai kylmiö. Uusi anturi ilmestyy sivulle itsestään.
- **Talven yli:** irrota Pico ja reititin virrasta kauden päätyttyä ja kytke
  ne takaisin ennen jahtia. Asetukset ja laskurihistoria säilyvät palvelimella.
  RuuviTagin voi jättää paikalleen.

---

*Lähteet hinnoille: Triopakin, Motonetin, Giganttin ja Telian verkkosivut
marraskuussa 2026. Riiputuksen nyrkkisäännöt:
[hirvikota.wordpress.com](https://hirvikota.wordpress.com/kaadon-jalkeen/riistan-riiputus/).*

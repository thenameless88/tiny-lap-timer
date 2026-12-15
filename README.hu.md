# Tiny Lap Timer

[English](README.md) · **Magyar**

Androidos köridőmérő FPV drónversenyekhez. Az ESP32-C5 időmérő modult USB-OTG kábellel a telefonra dugod, a többit a
telefon intézi: nem kell hozzá laptop, szerver, Wi-Fi vagy internet. Házi és klubversenyekre készült, futamonként 1–4
pilótával.

A modulon [Widscan58](https://github.com/CapnBry/widscan58) firmware fut, amely a
[RotorHazard](https://github.com/RotorHazard/RotorHazard) node-protokollját beszéli; a Tiny Lap Timer ezt a protokollt
használja közvetlenül, USB-n. Független alkalmazás: nem része a RotorHazardnak vagy a Widscan58-nak, és a szerzőik nem
támogatják hivatalosan; lásd: [Köszönet](#köszönet).

<p>
  <img src="docs/screenshots/setup.png" width="19%" alt="Futam előkészítése élő RSSI-görbékkel">
  <img src="docs/screenshots/race.png" width="19%" alt="Élő futamnézet">
  <img src="docs/screenshots/review.png" width="19%" alt="Futam átnézése az RSSI-görbével és a körjelölőkkel">
  <img src="docs/screenshots/results.png" width="19%" alt="Verseny összesítése és a futamok listája">
  <img src="docs/screenshots/settings.png" width="19%" alt="Beállítások">
</p>

A képernyőképek az angol felületet mutatják; a Beállításokban egy koppintással magyarra váltható.

## Funkciók

**Futam**
- Futamonként 1–4 pilóta, mindegyik egy RaceBand csatornán (R1–R8), olyan kiosztással, hogy négy pilóta se zavarja
  egymást.
- Futamformátum: időkorlát, körszám-korlát vagy mindkettő; az első kör az első kapu-áthaladástól (holeshot) vagy a
  rajtjeltől számít; minimális köridő; ráhagyás az idő lejárta után; véletlen rajtkésleltetés.
- Élő nézet nagy órával, és pilótánként a helyezéssel, az utolsó és a legjobb körrel és a körszámmal. A kártyák
  kitöltik a képernyőt, így az RSSI-görbék futam közben is jól követhetők.

**Érzékenység és szűrés**
- Pilótánként élő RSSI-görbe, pillanatnyi érték és a legutóbbi csúcs, az EnterAt (narancs) és ExitAt (kék) vonallal.
- EnterAt/ExitAt állítók, és egy **Auto** gomb, amely egy elrepülés után a görbe utolsó másodperceiből beállítja
  mindkettőt.
- Futam után az **Átnézés** megmutatja a rögzített RSSI-görbét, rajta minden áthaladással:
  - egy jelölőre koppintva a kör törölhető vagy visszaállítható; a görbén hosszan nyomva kézzel pótolható egy
    kimaradt áthaladás;
  - a körök más EnterAt/ExitAt szintekkel újraszámolhatók a görbéből;
  - az **Automatikus javaslat** az alapzaj és a valódi csúcsok közé teszi a szinteket, így kiesnek a hamis tüskék;
  - a minimálisnál rövidebb köröket kiszűri, a rajt előtti és a cél utáni áthaladásokat jelöli;
  - a bevált szintek egy gombbal átvehetők a következő futamra.

**Pilóták, versenyek, eredmények**
- Pilótanévsor névvel és színnel; a bemondás a nevet mondja.
- Saját nevű versenyek, mindegyikben számozott futamokkal. Törölhető egy futam, egy egész verseny vagy minden.
- Összesítés pontok (10/6/4/3/2), legjobb kör vagy legjobb 3 egymás utáni kör szerint.
- Egy verseny JSON-ba exportálható (a teljes RSSI-felvétellel, így később újra kiértékelhető), és másik telefonra
  importálható; az eredmények CSV-be is menthetők táblázatkezelőhöz.

**Kezelés**
- Angol és magyar felület, a Beállításokban váltható; alapból angol.
- Hangos bemondás az app nyelvén (Android szövegfelolvasó): köridők, hátralévő idő 60/30/10 másodpercnél, az idő
  lejárta, ki ért célba, a győztes.
- Nagy gombok, méretcsúszka (70–130 %) az egész appra, és a képernyő nem alszik el, amíg időmérő csatlakozik.
- **Demó mód** szimulált, 8 vevős modullal, hogy hardver nélkül is minden kipróbálható legyen.

## Hardver

- ESP32-C5 panel [Widscan58](https://github.com/CapnBry/widscan58) firmware-rel (a Widscan58 c5 0.9.2-vel kipróbálva;
  a RotorHazard 4.6 tartalmazza a firmware-t és a feltöltőt).
- Androidos telefon USB host (OTG) támogatással, Android 8.0 vagy újabb, és egy USB-OTG adapter vagy kábel. A panelt a
  telefon táplálja.

A panel rádiója minden irányból vesz. Kevesebb hamis körhöz jól jön egy árnyékolt ház, amely csak a kapu felé nyitott;
utána a szinteket a végleges helyén újra be kell állítani.

## Telepítés

Töltsd le az APK-t a [Releases](../../releases) oldalról, és nyisd meg a telefonon (engedélyezd a telepítést ebből a
forrásból, ha az Android rákérdez). Az APK egy helyi fejlesztői kulccsal van aláírva, saját telepítésre; a Google
Play-en nincs fent.

Első használatkor dugd be a panelt: az Android megkérdezi, hogy a Tiny Lap Timer megnyithatja-e. Utána:

1. **Settings → Race participants** (Beállítások → Futam résztvevői): a pilóták száma, majd minden helyre egy pilóta és
   egy csatorna.
2. **Race** (Futam) fül: pilótánként repülj el egyszer a mérő előtt, és nyomd meg az **Auto** gombot, vagy állítsd be
   kézzel: a narancs vonal a csúcs alatt, a kék az alapzaj fölött legyen.
3. **START** (RAJT). A futam után magától megnyílik az **Átnézés**.

## Fordítás

JDK 17 és Android SDK (34-es platform, build-tools 34.0.0). A `local.properties` fájlba írd be: `sdk.dir=/út/az/sdk-hoz`,
majd:

```bash
./gradlew testReleaseUnitTest lintRelease assembleRelease
```

Az APK: `app/build/outputs/apk/release/app-release.apk`. Kotlin és Jetpack Compose; az egyetlen külső könyvtár a
[usb-serial-for-android](https://github.com/mik3y/usb-serial-for-android). A node-protokoll leírása az
[angol README-ben](README.md#node-protocol) van.

## Köszönet

- [RotorHazard](https://github.com/RotorHazard/RotorHazard), Michael Niggel és a közreműködők: a node soros protokollja,
  amelyet az app beszél. MIT NON-AI licencű; a neve és logója a Hazard Creative-é, és itt nem márkajelzésként szerepel.
- [Widscan58](https://github.com/CapnBry/widscan58), CapnBry: az ESP32-C5 firmware, amely RotorHazard-kompatibilis
  node-dá teszi a panelt (GPL-3.0). Nincs benne ebben a repóban; a saját eszközeivel kell feltölteni.
- [usb-serial-for-android](https://github.com/mik3y/usb-serial-for-android), Mike Wakerly és a közreműködők (MIT): az
  USB soros meghajtó, az app része. Lásd: [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## Licenc

[MIT](LICENSE). A forkok és módosítások szívesen látottak; a szerzői jogi megjegyzést tartsd meg, és kérlek, a fenti
köszönetnyilvánítást is.

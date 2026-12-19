Jacob Worm

# Dateitransfer
Beleg UDP-Dateitransfer (Java, Stop-and-Wait und Go-Back-N).

Inhalt:
* `src/`, `bin/` - Quellcode und Klassen, `make.sh` baut neu, `filetransfer` startet
* `doc/` - Dokumentation (LaTeX + PDF), Wireshark-Mitschnitt
* `experiments/` - Messdaten, Diagramme, Mess- und Plotskript
* `dateitransfer.proto`, `generated-java/` - Protocol-Buffers-Entwurf

## Bauen und Starten

`./make.sh` uebersetzt die Java-Quellen nach `bin/`. `filetransfer` funktioniert
aus dem Projektverzeichnis und aus dem Verzeichnis darueber; empfangene Dateien
landen im aktuellen Verzeichnis.

```sh
./filetransfer server 3400
./filetransfer client 127.0.0.1 3400 datei.bin [FENSTER] [--fixed-timeout]
```

Fenster 1-100 (Standard 1): 1 = Stop-and-Wait, groesser = Go-Back-N. Der Timeout
ist standardmaessig dynamisch, `--fixed-timeout` setzt fest 1 s. Der Server
ueberschreibt keine Dateien (`test.txt` -> `test1.txt` -> `test2.txt` ...).
Der Client gibt am Ende Zeit, mittlere Datenrate (KiB/s), Wiederholungen und das
Ergebnis des CRC-Vergleichs aus. Exit-Code 0 = Erfolg, 1 = Fehler.

Lokale Simulation von Verlust und Verzoegerung mit dem ChannelProxy (Port,
Verlust hin, Verlust zurueck, Verzoegerung in ms, Server-Host, Server-Port):

```sh
java -cp bin utils.ChannelProxy 3341 0.1 0.1 10 127.0.0.1 3400
./filetransfer client 127.0.0.1 3341 datei.bin 10
```

## Was funktioniert / was nicht

Funktioniert:
* Stop-and-Wait und Go-Back-N (Fenster = min(Client-Fenster, Server-Fenster im ACK))
* Protokoll nach Vorgabe: Big-Endian, CRC32C, Paketnummern modulo 256
* Fehlerkorrektur bei Verlust, Verzoegerung, Vertauschung, Duplikaten (beide Richtungen)
* max. 10 Wiederholungen, danach Abbruch mit Fehlermeldung
* dynamischer Timeout nach TCP (Start 1 s, 100 ms bis 60 s, Verdopplung bei Timeout,
  Ruecksetzen beim naechsten ACK mit Fortschritt) oder fest 1 s
* Server prueft Startpaket (Kennung, Laenge, CRC); fehlerhafte Startpakete werden nicht bestaetigt. Ein unzulaessiger Dateiname wird erst nach dem ACK 0 erkannt (dann Abbruch)
* Nachlauf des Servers nach der Uebertragung (verlorene letzte ACKs); ein gueltiges
  Startpaket einer anderen Session beendet den Nachlauf sofort

Funktioniert nicht / Einschraenkungen:
* Der Server bedient nur einen Client gleichzeitig. Waehrend einer laufenden
  Uebertragung werden Pakete anderer Sessions ignoriert; der neue Client
  wiederholt sein Startpaket mit wachsendem Timeout.
* Selective Repeat ist nicht implementiert (nur als Theoriekurve in der Doku).

## Teststatus

Getestet am 18.12.2026 mit einer 20.000-Byte-Datei, jeweils Fenster 1 (SW) und
10 (GBN). Alle empfangenen Dateien waren identisch (md5).

| Szenario | SW | GBN |
|---|---|---|
| Client + Server ohne Fehlersimulation (lokal) | Erfolgreich | Erfolgreich |
| Client + Server mit Fehlersimulation (lokaler ChannelProxy, 10 % Verlust, 10 ms) | Erfolgreich | Erfolgreich |
| Client + Server ueber Hochschulproxy (idefix:3341 -> eigener Server Port 3400) | Erfolgreich | Erfolgreich |
| Client + Hochschulserver ohne Fehlersimulation (idefix:3333) | Erfolgreich | Erfolgreich |
| Client + Hochschulserver mit Fehlersimulation (idefix:3340) | Erfolgreich | Erfolgreich |

Zusaetzlich lokal getestet: leere Datei, 4-MB-Datei, Namenskonflikte, mehrere
Uebertragungen direkt nacheinander, Aufruf aus dem uebergeordneten Verzeichnis.
Hinweis: Der Hochschulserver haelt nach jeder Uebertragung den alten Zustand
offen. Ein direkt folgender Transfer wartet deshalb bis zu ca. 1 min auf das ACK
des Startpakets. Bei 50 % simuliertem Verlust brechen Transfers erwartungsgemaess
nach der Wiederholungsgrenze ab.

## Experimente (Kurzfassung, Details in doc/Belegdokumentation.pdf)

Lokal mit eigenem Client/Server hinter dem ChannelProxy, je Messpunkt 3 Laeufe.
Messung: `python3 experiments/measure.py ARBEITSVERZEICHNIS`, Diagramme:
`python3 experiments/plot.py`. Der ChannelProxy verzoegert die Pakete einer
Richtung nacheinander; GBN erreicht daher nur etwa das 1,4- bis 1,9-Fache von SW.

* Durchsatz ueber Verzoegerung (50 KiB, 0-100 ms): SW bis zu 12 % unter der Theorie
  (40 ms: 16,2 statt 17,1 KiB/s), GBN 27,1 KiB/s.
* Durchsatz ueber Verlust (10 KiB, 10 ms, fester 1-s-Timeout): Messwerte weit unter
  den klassischen Naeherungen, da jeder Verlust 1 s kostet. Bei 50 % brachen 2 von
  3 SW-Laeufen ab, alle anderen 34 Laeufe waren erfolgreich. Die Laeufe bei 40 und
  50 % entstanden mit einer frueheren Version, in der ein neues Startpaket den
  Server uebernehmen konnte.
* Asymmetrisch (10 % Verlust nur hin bzw. nur zurueck): SW 38,7 / 38,3 KiB/s,
  GBN 56,3 (18 Wiederholungen) / 109,8 KiB/s (0 Wiederholungen).
* Timeout (4,2 MB, Fenster 10, 1 % Verlust, 10 ms): fest 67,36 s, dynamisch
  37,93 s (ein Lauf).
* Big-Endian: `doc/wireshark-big-endian.pcapng` (Dateilaenge, Namenslaenge, CRC in
  Big-Endian; Mitschnitt von einer fruehen Version, Formate unveraendert).
* Robustheit: kurze Datagramme, falsche Start-CRC und fremde Sessions werden
  verworfen, falsche Paketnummern mit dem letzten gueltigen ACK beantwortet.

## Protobuf-Entwurf

`dateitransfer.proto` beschreibt das alternative Protokoll. Erzeugen der
Java-Klassen: `protoc --proto_path=. --java_out=generated-java dateitransfer.proto`.
Die Klassen sind nicht in Client/Server eingebunden.

## Hilfsmittel

Claude Code (KI-Assistent) wurde fuer Fehlersuche, Formulierungen, Optimierung und
als Ansprechpartner bei Fragen genutzt, aehnlich wie eine Dozentin, ein Dozent oder
ein Kommilitone. Die vorgegebenen Klassen stammen aus der Aufgabenstellung.

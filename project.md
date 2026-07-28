# Research-Bericht: Android-App zum Rechnungs‑Scan mit automatischer PDF‑Korrektur, OCR und Dateinamen-Generierung

## Zielbild und Nutzerflow

Die Kernidee ist ein **“Zero‑Friction”-Workflow**: Du fotografierst eine Rechnung, die App erzeugt eine **sauber perspektivkorrigierte PDF**, erkennt automatisch **Rechnungsnummer** und **Datum** und schlägt daraus einen **Dateinamen** vor, der beim Speichern/Versenden (z. B. nach Google Drive) direkt verwendet wird. Der Erfolg hängt dabei vor allem von zwei Dingen ab: (a) sehr zuverlässiger **Dokument‑Erfassung** (Kantendetektion/Perspektive/Qualität), (b) robustem **Informationsextraktions‑Layer** (OCR + Heuristiken/LLM‑Fallback), damit die vorgeschlagenen Dateinamen in der Praxis “stimmen”.

Für Android (Stand 2026) ist der schnellste Weg zu einer sehr guten Scanner-Qualität typischerweise, den Scan‑Teil **nicht selbst** zu implementieren, sondern eine bewährte Scanner-Komponente zu nutzen. Besonders relevant ist hier Googles **ML Kit Document Scanner API**, die einen vollständigen Scan‑Flow inklusive Erkennung, Korrektur und Nachbearbeitung bereitstellt. Sie ist **on-device**, nutzt Ressourcen aus **Google Play services**, benötigt **keine Kamera‑Permission in deiner App** und kann Scan-Ergebnisse sowohl als **JPEG‑Seiten** als auch als **PDF** zurückgeben. citeturn3view1turn3view0

Ein praxistauglicher Flow, der zu deinem Ziel “Foto → PDF → Drive mit passendem Namen” passt:

1. **Scan starten** (1 Tap) → Nutzer sieht Viewfinder/Preview, kann bei Bedarf die Ecken korrigieren und Filter anwenden (oder komplett automatisch arbeiten lassen). citeturn3view1  
2. App erhält Scan‑Resultat (PDF‑URI + optional Seiten‑JPEGs). citeturn3view0  
3. **OCR + Feldextraktion** läuft sofort im Hintergrund (on‑device) oder “Pro”-Option mit LLM/Invoice‑Parser.  
4. UI zeigt **Vorschlag für Dateinamen** (editierbar) + optional erkannte Felder (Rechnungsnummer, Datum, Lieferant).  
5. “Speichern nach …” führt idealerweise in einen **vorausgewählten Zielordner** (Drive) und schreibt dort eine PDF mit exakt diesem Dateinamen.

## Scan- und PDF‑Erzeugung: beste Vorgehensweise

### Empfehlung für den Scan‑Teil: ML Kit Document Scanner statt eigener OpenCV‑Pipeline

**ML Kit Document Scanner API** liefert dir genau die Basis, die du beschreibst (rechteckige Fläche durch Kantendetektion + Perspektivkorrektur, Auto‑Rotation, Filter, Entfernen von Schatten/Flecken etc.). Die API ist auf einen konsistenten “Scanner‑UX‑Flow” optimiert, läuft **vollständig on-device** und wird über Google Play services ausgeliefert (geringer APK‑Impact). citeturn3view1turn3view0

Wesentliche technische Punkte aus der Doku, die direkt dein Ziel betreffen:

- Du kannst **PDF und JPEG** als Ergebnisformate anfordern (`setResultFormats(RESULT_FORMAT_JPEG, RESULT_FORMAT_PDF)`). citeturn3view0  
- Die API bietet **dokumentbasierte automatische Erfassung** und **accurate edge detection** für optimale Crop‑Resultate sowie **Rotation Detection**. citeturn3view1  
- Sie erfordert **minSdk 21** und eine Mindestmenge Geräte‑RAM (in der Doku genannt: **1.7GB**; sonst `UNSUPPORTED`). citeturn3view0

**Warum das für dein Agentic‑Coding‑Vorhaben ideal ist:** Du kannst deinen Entwicklungsaufwand von “Computer Vision & Kamera‑Fragmentierung” weg hin zu “Workflow‑Automatisierung + Extraktion + Export” verschieben – also genau dem Teil, der dich (und später zahlende Nutzer) wirklich interessiert.

### Alternative (für maximale Kontrolle): CameraX + OpenCV “Document Scanner”

Falls du später volle Kontrolle über UI/Branding/Processing willst (oder Play‑Services‑Abhängigkeit reduzieren musst), ist eine eigene Pipeline möglich. Klassischer Ansatz: Kanten finden (z. B. Canny), Konturen extrahieren, das beste Viereck approximieren, anschließend **Perspective Transform** (Homographie) und optional adaptive Thresholding/Enhancement. Dieser Ansatz ist breit dokumentiert und wird in vielen Scanner‑Prototypen genutzt. citeturn0search27turn0search7

Für die Kamera‑Abstraktion ist **CameraX** aktuell die empfohlene Jetpack‑Library: konsistente APIs über sehr viele Devices, kompatibel ab Android 5.0 (API 21) und explizit für neue Apps empfohlen. citeturn2search1  
Für hochwertige Standbilder würdest du den `ImageCapture`‑Flow nutzen, der auch 3A‑Features (Auto‑Focus/Exposure/White‑Balance) unterstützt. citeturn2search33

**Trade-off:** Höchste Kontrolle, aber deutlich mehr Engineering-/QA‑Aufwand (Device‑Matrix, Kamera‑Edgecases, Performance, Corner‑Cases bei Dokumenten). Für dein Ziel (“Problem für mich lösen” + “später monetarisieren”) ist das i. d. R. erst Phase 2.

### PDF‑Erzeugung und Handling

Du hast zwei sinnvolle Wege:

1. **PDF direkt vom Scanner beziehen** (ML Kit Document Scanner) und nur noch kopieren/umbenennen/exportieren. Das ist am schnellsten und reduziert Rendering‑Fehler. citeturn3view0turn3view1  
2. **PDF selbst erzeugen** (z. B. wenn du später OCR‑Textlayer, eigene Metadaten, Seitenlayout oder Kompression willst). Android stellt dafür mit `PdfDocument` eine native API bereit: Seiten starten, mit Canvas zeichnen, dann in einen OutputStream schreiben und schließen. citeturn2search0turn2search8  

Für dein MVP ist Variante 1 klar überlegen; Variante 2 ist eine sinnvolle Erweiterung, wenn du z. B. “Searchable PDF” oder konsistente Dateigrößen/Qualität als Premium‑Feature anbieten willst.

## OCR und Extraktion von Rechnungsnummer und Datum

### On‑device OCR als Default: ML Kit Text Recognition

Für Rechnungen brauchst du zuerst zuverlässigen Text. **ML Kit Text Recognition** liefert dir Textblöcke/Zeilen/Elemente mit Bounding‑Boxes – wichtig, um Layout‑Heuristiken zu bauen (z. B. “Rechnungsnummer steht oft rechts oben” oder “Label ‘Rechnungsnummer’ links, Wert rechts daneben”). citeturn7view0

Ein sehr praxisrelevanter Punkt aus der Doku: OCR‑Qualität hängt stark von Pixelauflösung und Fokus ab; als Richtwert sollten Zeichen idealerweise mind. **16×16 Pixel** haben, darüber hinaus gibt es oft kaum Genauigkeitsgewinn. citeturn7view0  
Das wirkt direkt auf dein UX‑Design: Du willst sicherstellen, dass die Scan‑Komponente ausreichend hochauflösende Seiten liefert (oder Nutzer bei schlechter Qualität gezielt zum erneuten Scan auffordert).

**Installationsstrategie:** ML Kit OCR gibt es “bundled” (größere App) vs. “unbundled” via Play services (kleiner, aber evtl. Download beim ersten Mal). citeturn7view0  
Für ein Consumer‑Produkt ist “unbundled” oft gut, solange du einen sauberen First‑Run‑Fallback hast (z. B. “Model wird vorbereitet…”).

### Feldextraktion ohne KI: Heuristiken, Regex, Confidence Scoring

Für Rechnungsnummer und Datum kannst du sehr weit kommen mit:

- **Keyword‑gestützter Nähe**: Suche nach Labels wie “Rechnungsnummer”, “Rechnung Nr.”, “Invoice No”, “Belegnr.”. Wenn ein Label gefunden wird, nimm den nächsten Text rechts/darunter als Kandidat. (Bounding‑Boxes sind hier Gold wert.) citeturn7view0  
- **Regex‑Kandidaten**:  
  - Datum: `dd.MM.yyyy`, `dd/MM/yyyy`, `yyyy-MM-dd`, ggf. “01. März 2026” (Monatsnamen)  
  - Rechnungsnummer: häufig alphanumerisch mit Trennzeichen (`RE-2026-00123`, `2026/1234`, etc.).  
- **Kandidat‑Ranking** (“Confidence”): Je Kandidat Punkte für: Nähe zu Keywords, Position (z. B. obere Seitenhälfte), Plausibilität (Datumsvalidität), Länge/Zeichenmenge, Wiederholung (kommt mehrfach vor), Formatkonformität.

Das Ergebnis ist eine strukturierte Ausgabe wie:

```text
invoice_number_candidates: [{value, confidence, evidence_bbox, evidence_text}]
date_candidates: [{value, confidence, type_hint}]
```

Und daraus ein **Vorschlags-Generator** für Dateinamen.

**Datum konfigurierbar** bedeutet in der Praxis: Du zeigst 2–3 erkannte Datumsarten bzw. Kandidaten an (z. B. “Rechnungsdatum”, “Leistungsdatum”, “Fälligkeitsdatum”) und lässt den Nutzer einen Default wählen. Für MVP reicht oft “bestes Datum + manuelle Korrektur”.

### KI‑Optionen für robustere Extraktion

Du hast drei realistische KI‑Stufen, die du als “Pro”/Premium staffeln kannst:

**LLM nur auf OCR‑Text (günstig, datensparsam):**  
Du schickst *nur den erkannten Text* an ein LLM und lässt daraus JSON extrahieren. Mit **Structured Outputs** kannst du das Resultat stark absichern, indem du ein JSON Schema vorgibst, das der Output exakt erfüllen muss. citeturn1search0turn1search4  

**LLM mit Bild/Vision (robuster bei OCR‑Fehlern, aber teurer):**  
OpenAI beschreibt in der Images/Vision‑Doku, wie Modelle Bildinputs analysieren. citeturn1search16  
Du könntest dem Modell entweder die gescannte Seite (Bild) oder eine kleine Auswahl relevanter Bildausschnitte (oben rechts etc.) geben und structured JSON verlangen.

**Wichtig für Datenschutz & Produktdesign:** OpenAI weist für API‑Nutzung u. a. auf **Datenaufbewahrung** hin (typisch bis zu 30 Tage für bestimmte Zwecke; zudem gibt es je nach Qualifikation Optionen wie Data Retention Controls/ZDR). Das ist für Rechnungen (personenbezogene Daten) eine zentrale Compliance‑Frage und muss als Opt‑in, transparent und sauber dokumentiert werden. citeturn1search5turn1search1  

**Spezialisierte Invoice‑Parser (Cloud, sehr gut – aber Infrastruktur/Compliance):**  
Wenn du statt LLM lieber “klassisches Document Understanding” einsetzen willst, gibt es z. B. **Google Cloud Document AI** als Plattform für strukturierte Dokumentverarbeitung. citeturn2search6turn2search14  
Dokument‑Prozessoren und Release Notes zeigen aber auch praktische Stolpersteine: einzelne Modelle/Preview‑Features können Requests über **globale Endpoints** routen und sind dann **nicht data‑residency‑konform** (laut Release Notes). Das kann für EU‑Nutzer ein K.o.-Kriterium sein, wenn du “DSGVO‑sauber” bleiben willst. citeturn2search22  

Auch **AWS Textract AnalyzeExpense** ist explizit dafür gedacht, aus Rechnungen/Belegen strukturierte Felder wie Datum und Rechnungsnummer zu extrahieren. citeturn2search3turn2search19  
Für eine reine Android‑App bedeutet das aber: Cloud‑Kosten, Keys, Security, Datenschutztexte, ggf. Region/Residency‑Konzept.

**Empfehlung fürs Produkt:**  
- MVP: **on-device OCR + Heuristiken** (schnell, günstig, privat)  
- Pro: **LLM‑Fallback** bei geringer Confidence (opt‑in)  
- Enterprise/Power‑User: optional Document‑AI/Textract‑Pipelines (aber erst wenn Monetarisierung & Compliance sitzen)

## Speichern und Senden: Google Drive ohne Reibung

Dein Wunsch “automatisch nach Drive mit dem richtigen Namen” klingt trivial, ist aber genau der Teil, bei dem viele Apps UX‑Reibung haben. Es gibt zwei Hauptansätze:

### Empfehlung: Storage Access Framework mit Ordnerauswahl und persistenter Berechtigung

Androids **Storage Access Framework (SAF)** ist genau dafür gedacht, nutzerkontrolliert auf Speicheranbieter (inkl. Cloud‑Provider wie Google Drive) zuzugreifen. Die Doku beschreibt, dass Nutzer per System‑Picker einen Provider/Ort wählen und du anschließend über die URI dort Dateien erstellen/ändern kannst – ohne breite Storage‑Permissions. citeturn6view0turn6view1

Für dein Ziel ergeben sich zwei UX‑Varianten:

**Variante “Save As” pro Dokument:**  
Du verwendest `ACTION_CREATE_DOCUMENT`, setzt MIME `application/pdf` und gibst `Intent.EXTRA_TITLE` mit deinem vorgeschlagenen Dateinamen. Das ist exakt der Mechanismus, den Android als “save as” beschreibt. citeturn6view0  
Wichtige Produkt-Details: `ACTION_CREATE_DOCUMENT` kann **nicht überschreiben**; bei Namenskollision hängt Android “(1)” an. citeturn6view0

**Variante “Einmal Ordner wählen, danach 1‑Tap Save”:**  
Du verwendest `ACTION_OPEN_DOCUMENT_TREE`, wodurch Nutzer einen Zielordner auswählen; Android gewährt Zugriff auf Dateien und Unterordner dieses Verzeichnisses. citeturn6view0turn6view1  
Danach kannst du in diesem Ordner programmgesteuert neue PDFs anlegen (über `DocumentFile`/`DocumentsContract`) und exakt unter deinem Dateinamen speichern. Das erfüllt dein Ziel “Foto → Drive mit passendem Namen” am besten, weil die Ordnerwahl nur einmal notwendig ist.

**Warum SAF hier so stark ist:** Du erreichst Drive‑Speicherung ohne eigene Drive‑OAuth‑Scopes/Verifikation und ohne die Komplexität einer direkten Drive‑API‑Integration.

### Alternative: Direkte Google Drive API Integration

Wenn du später “Zero‑Tap Upload” (ohne Picker), Folder‑IDs, Hintergrund‑Uploads, Versionsverwaltung etc. willst, kannst du die **Drive API v3** nutzen und beim Upload den gewünschten Dateinamen in der File‑Metadata setzen. citeturn4search0turn4search19  

Beachte aber:

- Du brauchst Google‑Authorization und sauberes Scope‑Management. Androids Doku zu “Request Additional Scopes” betont u. a., dass die **Google Sign‑In API deprecated** ist (Richtung Credential Manager), und dass man Scopes nur bei Bedarf anfordern soll. citeturn4search1turn4search20  
- Google empfiehlt, wenn möglich, auf engere Scopes wie **`drive.file`** zu setzen und von “restricted scopes” wegzumigrieren, um den Zugriff zu begrenzen und Verifikationsaufwand zu reduzieren. citeturn4search4  

Für dein Projekt ist das sinnvoll als Phase‑2‑Option; für MVP ist SAF typischerweise schneller und risikoärmer.

## Architektur und Technologie-Stack als Grundlage fürs agentic coding

### Referenzarchitektur in Modulen

Für “agentic coding” ist es hilfreich, den gesamten Flow in klar testbare Module zu schneiden:

**Capture/Scan Module**  
- Adapter um ML Kit Document Scanner: Konfiguration (PageLimit, PDF/JPEG, Scanner Mode), Start via Activity Result API, Ergebnis‑URIs. citeturn3view0turn3view1  
- Fallback‑Strategie: Wenn `UNSUPPORTED` (z. B. RAM‑Limit), gehe auf “Foto aufnehmen” (CameraX) + einfache Crop‑UI. (CameraX ist hierfür die moderne Basis.) citeturn3view0turn2search1  

**Document Processing Module**  
- Input: `List<PageImageUri>` und/oder `PdfUri`  
- Output: normalisierte Page‑Bitmaps (wenn nötig), plus Metadaten (Rotation, Größe)

**OCR Module**  
- Default: ML Kit Text Recognition auf Page‑Images, sammelt Textblöcke + Bounding‑Boxes. citeturn7view0  
- Qualitätsregeln: Wenn “zu wenig Text” oder “zu geringe Confidence/zu viele OCR‑Artefakte”, markiere als “Low confidence” und biete Rescan an. (Die Doku macht klar, wie stark Qualität/Fokus die Erkennung beeinflusst.) citeturn7view0  

**Extraction Module**  
- Heuristik‑Extraktion (Keyword+Layout+Regex) → Kandidaten & Scores  
- Optional LLM‑Resolver, der aus OCR‑Text (oder Bild) strukturierte Felder liefert; mit **Structured Outputs** im JSON‑Schema, damit deine App deterministisch bleiben kann. citeturn1search0turn1search4  

**Naming & Rules Module**  
- Konfig: Dateinamenformat, Datumspräferenz, Sanitizing‑Regeln (keine `/\:*?"<>|`, max length, trimming)  
- Output: finaler “safe file name” + “display name”

**Export Module**  
- SAF “Folder Binding”: `ACTION_OPEN_DOCUMENT_TREE` speichern, beim Export neue Datei im Tree anlegen und PDF‑Bytes schreiben. citeturn6view0turn6view1  
- “Save As”: `ACTION_CREATE_DOCUMENT` mit `EXTRA_TITLE` (Vorschlagsname). citeturn6view0  
- Fallback: Sharesheet über `ACTION_SEND` mit `EXTRA_STREAM` für generisches Teilen. citeturn4search2turn4search17  

### Technologiewahl für das Android‑Projekt

Ein realistischer, moderner Stack:

- **Kotlin** + (optional) **Jetpack Compose** UI
- **ML Kit Document Scanner API** als Scan‑Engine (MVP) citeturn3view0turn3view1  
- **ML Kit Text Recognition v2** als OCR citeturn7view0  
- **SAF / DocumentsContract** für Drive‑Ordnerbindung und Dateiablage citeturn6view0turn6view1turn5search2  
- Optional Phase 2: **CameraX** (Fallback oder “Pro camera mode”) citeturn2search1turn2search33  
- PDF: zunächst **Scanner‑PDF übernehmen**, später ggf. **PdfDocument** für erweiterte PDF‑Features citeturn3view0turn2search0  

### MVP‑Scope, der dein Kernproblem löst

Ein MVP ist dann gut, wenn er zu 80–90% der Zeit ohne Nacharbeit “richtig” benennt und zuverlässig nach Drive schreibt. Der funktionale Umfang (minimal, aber verkaufbar):

- 1‑Tap Scan (1–3 Seiten, Multi‑page optional, aber sinnvoll) citeturn3view0turn3view1  
- Auto‑Crop/Perspektive + PDF Ergebnis citeturn3view0turn3view1  
- OCR + Erkennung von Rechnungsnummer & Datum (mit Anzeigen/Ändern) citeturn7view0  
- “Zielordner wählen” (SAF) und danach **Save to Drive** mit exakt dem Dateinamen citeturn6view0turn6view1  
- Dateinamenvorlagen (z. B. `YYYY-MM-DD_Rechnung_<NR>.pdf`) + Sanitizing

## Monetarisierung, Policies und Datenschutz

### Monetarisierung: Freemium mit klarer “Pro”-Grenze

Für Scanner‑Apps funktioniert häufig: kostenloser Kern‑Scan, bezahlt für Automatisierung/Power‑Features. Eine passende Staffelung für dein Produkt könnte sein:

- Free: Scan + PDF, manuelle Umbenennung, Export via Sharesheet  
- Pro (Abo): Auto‑Naming‑Regeln + “1‑Tap Save to Drive Folder”, Batch‑Scan, unbegrenzte Scans, LLM‑Fallback bei Low‑Confidence, evtl. Vorlagen pro Lieferant/Projekt  
- Business: zusätzlich Cloud‑Parser/Integrationen

Für In‑App‑Käufe/Abos auf Google Play brauchst du die **Google Play Billing Library**; die Android‑Doku beschreibt Integration, Kauf‑Flow und robuste Transaktionsverarbeitung. citeturn4search3turn4search26  
Zusätzlich gilt Googles Payments‑Policy: digitale Güter in der App müssen grundsätzlich über Googles Abrechnungssystem laufen (mit den üblichen policy‑konformen Ausnahmen/Regeln). citeturn4search7

### Datenschutz und Vertrauen als zentraler Differenziator

Rechnungen enthalten oft personenbezogene Daten (Adresse, Kontodaten, Kundennummern). Daher ist ein starkes Verkaufsargument, dass der Kernflow **on-device** läuft.

- Der ML Kit Document Scanner Flow wird als **on-device** beschrieben und ist explizit auf Privatsphäre ausgelegt. citeturn3view1  
- Wenn du OpenAI/LLM nutzt: Du brauchst ein klares Opt‑in und musst transparent machen, welche Daten wohin gehen. OpenAI beschreibt u. a. Datenaufbewahrung/Monitoring-Aspekte für API‑Nutzung sowie verfügbare Data‑Controls (je nach Qualifikation). citeturn1search5turn1search1  

Für Google Cloud Document AI ist zusätzlich wichtig, dass bestimmte Modelle/Features laut Release Notes Requests über globale Endpoints routen können und dann nicht data‑residency‑konform sind; das ist für EU‑Nutzer eine relevante Risiko-Information. citeturn2search22  

**Pragmatische Produktregel:**  
- Standardmäßig: Alles lokal.  
- “KI‑Extraktion”: klar als Option markieren (“Mehr Trefferquote, aber Cloud‑Verarbeitung”), mit Privacy‑Kurztext und Link zur Datenschutzerklärung.

### Risiken und Mitigation

- **Fehlerhafte Extraktion**: Rechnungsnummern sind nicht standardisiert. Lösung: Kandidatenliste + UI‑Korrektur + “Merke dir mein Muster” pro Lieferant.  
- **Gerätekompatibilität**: ML Kit Document Scanner erfordert Play services, API 21+ und genügend RAM. Lösung: Fallback via CameraX + manueller Crop. citeturn3view0turn2search1  
- **Dateispeicher‑UX**: Ohne SAF‑Ordnerbindung wird Drive‑Export oft zu klicklastig. Lösung: `ACTION_OPEN_DOCUMENT_TREE` einmalig und danach programmgesteuertes Speichern. citeturn6view0turn6view1  
- **Kosten bei KI**: LLM/Vision verursacht laufende Kosten; OpenAI bietet Preisinformationen auf der API‑Pricing‑Seite, die du für Modellwahl/Budgetierung heranziehen musst. citeturn1search2turn1search13  


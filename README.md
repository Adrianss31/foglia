# Foglia

Ricettario Android personale (Jetpack Compose + Material Design 3) progettato per chi chiede e rifinisce ricette con gli LLM (Gemini, ChatGPT, Claude) e vuole seguirle ai fornelli con la massima leggibilità e velocità.

## Funzionalità principali
- **Import rapido da AI, creazione manuale & "Affina con AI"**: condividi testo via Android Share Sheet (`ACTION_SEND`) da Gemini/ChatGPT/Claude o incolla dal foglio *Nuova ricetta* (con scelta fonte/categoria, tab **Prompt** e tab **Manuale**). Dal Dettaglio puoi chiedere una variante all'AI (vegetariana, senza lattosio, più leggera, più veloce, sostituzioni o integrazione appunti) pronta da re-importare.
- **Modalità Cucina Pro (Cook Mode)**: schermo sempre acceso (`FLAG_KEEP_SCREEN_ON`), swipe orizzontale (`HorizontalPager`), layout a 2 colonne in landscape/tablet, lettura vocale offline (`TextToSpeech`), cambio passo con i tasti Volume, multi-timer per singolo passo, barra di progresso nei timer con controlli `48 dp+` e accesso rapido alla nota generale della ricetta.
- **Lista della spesa intelligente**: aggiunta rapida manuale, merge automatico di unità singolari/plurali e conversione `g→kg` / `ml→l`, raggruppamento per corsia o ricetta, sezione collassabile *Nel carrello* e Undo rapido.
- **"Cosa cucino stasera?" & Libreria evoluta**: suggerimenti basati su tempo disponibile, ingredienti in frigo e data ultima cottura; 7 categorie (*Primi, Secondi, Dolci, Antipasti, Contorni, Piatti unici, Colazioni*), filtri combinabili categoria + `#tag`, vista lista/griglia, App Shortcuts Android e tipografia *Bricolage Grotesque* + *Manrope* con cifre tabellari.
- **Foto & Appunti personali ovunque**: visualizzatore foto a schermo intero, rimozione foto con fallback al medaglione tempo, note sulla ricetta e su ogni singolo passo.
- **Integrazione AppHub**: include `AppHubBackupProvider` (`io.github.adrianss31.foglia.apphub.backup`) con verifica del certificato SHA-256 di [AppHub](https://github.com/Adrianss31/AppHub) per backup cifrati di ricette, note e foto, oltre al backup/ripristino locale JSON integrato.

## Package & Release
- **Application ID:** `io.github.adrianss31.foglia`
- **APK Release:** pubblicati automaticamente su GitHub Releases (`foglia.apk`) su ogni tag `v*` per l'aggiornamento diretto da AppHub.

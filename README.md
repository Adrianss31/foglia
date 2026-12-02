# Foglia

Ricettario Android personale (Jetpack Compose + Material Design 3) progettato per chi chiede e rifinisce ricette con gli LLM (Gemini, ChatGPT, Claude) e vuole seguirle ai fornelli con la massima leggibilità e velocità.

## Funzionalità principali
- **Import rapido da AI + Android Share Sheet (`ACTION_SEND`)**: condividi direttamente il testo da Gemini/ChatGPT/Claude verso Foglia oppure incolla dal foglio *Ricetta da AI*, che include anche il tab **Prompt per AI** (*Formatta fine chat* e *Istruzioni fisse*).
- **Modalità Cucina (Cook Mode)**: schermo sempre acceso (`FLAG_KEEP_SCREEN_ON`), swipe orizzontale (`HorizontalPager`), barra a tacche calibrata, ingredienti contestuali del singolo passo, timer inline e controlli extra-large (`64 dp`).
- **Appunti personali ovunque**: note per il te del futuro sia sulla ricetta intera sia su ogni singolo passaggio, visibili direttamente durante la cottura.
- **Foto dalla galleria & Modifica rapida**: miniatura in Libreria, foto hero nel Dettaglio con caricamento persistente, ricalcolo live delle porzioni e modifica rapida di ogni campo.
- **Integrazione AppHub**: include `AppHubBackupProvider` (`io.github.adrianss31.foglia.apphub.backup`) con verifica del certificato SHA-256 di [AppHub](https://github.com/Adrianss31/AppHub) per backup cifrati di ricette, note e foto, oltre al backup/ripristino locale JSON integrato.

## Package & Release
- **Application ID:** `io.github.adrianss31.foglia`
- **APK Release:** pubblicati automaticamente su GitHub Releases (`foglia.apk`) su ogni tag `v*` per l'aggiornamento diretto da AppHub.

#!/bin/bash
# Zet de gebouwde app op de tv en bewaart daarbij profielen, favorieten en instellingen.
#
#   ./gradlew assembleDebug assembleRelease
#   scripts/installeer-op-tv.sh 192.168.1.50
#
# Is de app op de tv met een andere sleutel ondertekend, dan weigert Android een update.
# Het script haalt dan eerst de gegevens van de tv, verwijdert de oude app en zet alles terug.
set -u
umask 077

PKG=nl.vanvrouwerff.iptv
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
RELEASE="$ROOT/app/build/outputs/apk/release/app-release.apk"
DEBUG="$ROOT/app/build/outputs/apk/debug/app-debug.apk"
BACKUPS="$ROOT/build/tv-backup"

stop() { echo "FOUT: $*" >&2; exit 1; }

ADB="$(command -v adb || true)"
[ -n "$ADB" ] || ADB="${ANDROID_HOME:-$HOME/Library/Android/sdk}/platform-tools/adb"
[ -x "$ADB" ] || stop "adb niet gevonden. Zet ANDROID_HOME goed."

TV="${1:-}"
[ -n "$TV" ] || stop "geef het IP-adres van de tv: scripts/installeer-op-tv.sh 192.168.1.50"
[ -f "$RELEASE" ] && [ -f "$DEBUG" ] || stop "bouw eerst: ./gradlew assembleDebug assembleRelease"

case "$TV" in
  *:*) ;;
  *.*) TV="$TV:5555" ;;
esac
case "$TV" in
  *:*) "$ADB" connect "$TV" ;;
esac
# adb leest anders het antwoord op de vraag hieronder weg.
tv() { "$ADB" -s "$TV" "$@" </dev/null; }
[ "$(tv get-state 2>/dev/null)" = "device" ] ||
  stop "geen verbinding met $TV. Staat ADB-foutopsporing aan op de tv, en heb je de melding daar goedgekeurd?
Staat er hierboven 'No route to host'? Geef je terminal dan toegang: Systeeminstellingen > Privacy en beveiliging > Lokaal netwerk."

# Vertaalt de app alvast met het meegeleverde opstartprofiel; anders doet Android dat pas 's nachts.
start_app() {
  tv shell am broadcast -a androidx.profileinstaller.action.INSTALL_PROFILE \
    -n "$PKG/androidx.profileinstaller.ProfileInstallReceiver" >/dev/null 2>&1
  tv shell cmd package compile -m speed-profile -f "$PKG" >/dev/null 2>&1
  tv shell am start -n "$PKG/.MainActivity" >/dev/null
  echo "Klaar: $(tv shell dumpsys package "$PKG" | sed -n 's/ *versionName=//p' | head -1 | tr -d '\r') staat op de tv."
}

echo "Installeren…"
RESULT="$(tv install -r "$RELEASE" 2>&1)"
if echo "$RESULT" | grep -q '^Success'; then
  start_app
  exit 0
fi
echo "$RESULT" | grep -q 'INSTALL_FAILED_UPDATE_INCOMPATIBLE' || stop "$RESULT"

echo "De app op de tv heeft een andere sleutel. Eerst de gegevens veiligstellen."
tv shell run-as "$PKG" id >/dev/null 2>&1 ||
  stop "de app op de tv geeft zijn gegevens niet vrij (geen debug-versie). Er is niets veranderd."
tv shell am force-stop "$PKG"

mkdir -p "$BACKUPS"
BACKUP="$BACKUPS/$(date +%Y%m%d-%H%M%S).tar"
DIRS="$(tv shell run-as "$PKG" ls | tr -d '\r' | grep -E '^(databases|files|shared_prefs)$' | tr '\n' ' ')"
tv exec-out run-as "$PKG" tar -cf - $DIRS > "$BACKUP"
LIST="$(tar -tf "$BACKUP" 2>/dev/null)" || stop "de back-up is niet leesbaar. Er is niets veranderd."
echo "$LIST" | grep -q '^databases/.' && echo "$LIST" | grep -q '\.preferences_pb$' ||
  stop "de back-up is niet compleet. Er is niets veranderd."
echo "Back-up: $BACKUP"
echo "Let op: hierin staat ook het wachtwoord van je provider. Gooi hem weg als alles werkt."

printf "De oude app verwijderen en de nieuwe met deze gegevens installeren? (ja/nee) "
read -r ANSWER
[ "$ANSWER" = "ja" ] || { echo "Gestopt. Er is niets veranderd op de tv."; exit 0; }

# Alleen een debug-versie laat zijn gegevens terugzetten; daarna komt de snelle release eroverheen.
tv uninstall "$PKG" >/dev/null || stop "verwijderen lukte niet."
tv install "$DEBUG" | grep -q '^Success' || stop "installeren lukte niet. De gegevens staan in $BACKUP"
# Oudere Android-versies klagen hier dat de eigenaar niet te wijzigen is; daarom telt de inhoud.
"$ADB" -s "$TV" shell -T run-as "$PKG" tar -xf - < "$BACKUP" 2>/dev/null
md5_of() { if command -v md5sum >/dev/null; then md5sum | cut -c1-32; else md5 -q; fi; }
for FILE in $(echo "$LIST" | grep -E '\.db$|\.preferences_pb$'); do
  [ "$(tar -xOf "$BACKUP" "$FILE" | md5_of)" = "$(tv shell run-as "$PKG" md5sum "$FILE" | cut -c1-32)" ] ||
    stop "$FILE is niet goed teruggezet. De gegevens staan in $BACKUP"
done
BEFORE="$(echo "$LIST" | grep -vc '/$')"
AFTER="$(tv shell run-as "$PKG" find $DIRS -type f | grep -c .)"
[ "$AFTER" -ge "$BEFORE" ] || stop "niet alles is teruggezet ($AFTER van $BEFORE bestanden). De gegevens staan in $BACKUP"

RESULT="$(tv install -r "$RELEASE" 2>&1)"
echo "$RESULT" | grep -q '^Success' ||
  echo "De release-versie ging er niet overheen; de debug-versie staat erop, met je gegevens. ($RESULT)"
start_app

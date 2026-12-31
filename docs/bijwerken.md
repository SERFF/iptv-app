# Bijwerken vanuit de app

Stand: voorbereid, staat uit. De app kan nakijken of er een nieuwere versie is. Downloaden en
installeren doet hij nog niet.

## Wat er nu is

- Zet `UPDATE_URL` in `local.properties` op een `https`-adres. Onder Instellingen > Over deze app
  komt dan een knop om te controleren. Zonder adres is de knop er niet en gaat er niets het net op.
- Op dat adres hoort dit bestand te staan:

  ```json
  { "versionCode": 3, "versionName": "0.3.0", "notes": "Wat er nieuw is" }
  ```

- De app vergelijkt alleen `versionCode`. Verhoog die in `app/build.gradle.kts` bij elke uitgave.

## Wat er nog moet gebeuren

1. **Ondertekeningssleutel.** Maak er een zoals in de README staat en bewaar hem met het wachtwoord
   buiten de repository. Android weigert een update met een andere sleutel. De eerste overstap van
   de debugsleutel naar de eigen sleutel vraagt daarom een herinstallatie. Maak vooraf een
   reservekopie in de app.
2. **Plek voor de bestanden.** Het adres moet zonder inloggen bereikbaar zijn. Zet nooit een
   toegangssleutel voor een besloten repository in de app: die is eruit te halen.
3. **Downloaden en installeren.** Nodig zijn de toestemming `REQUEST_INSTALL_PACKAGES`, een
   `PackageInstaller`-sessie en een `sha256` van de APK in het bestand hierboven. Controleer die
   voor het installeren. Android vraagt de kijker daarna zelf om akkoord.

Bijwerken via `scripts/installeer-op-tv.sh` blijft gewoon werken.

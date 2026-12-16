# Mettre à jour le firmware ESP32 par OTA

L’application cherche dans les releases publiques du dépôt GitHub un fichier firmware nommé
`roomba-esp32-vX.Y.Z.bin` (par exemple `roomba-esp32-v1.6.0.bin`). La version du nom de fichier
doit correspondre à la version indiquée dans `FW_VERSION` du programme.

## Première installation OTA

Le firmware déjà installé ne connaît pas la route OTA. Flashe une première fois le nouveau
`roomba_esp32.ino` par USB depuis Arduino IDE. Après ce flash, l’application doit afficher
`ESP32-WROOM-32UE v1.6.0` et l’OTA devient disponible dès que le jeton API est configuré.

Dans Arduino IDE, choisis une table de partitions qui réserve deux partitions d’application
pour l’OTA et vérifie que le binaire tient dans un emplacement. Une mise à jour OTA ne peut
pas fonctionner avec une table de partitions sans partition de secours.

## Protéger l’accès OTA

Dans `roomba_esp32.ino`, remplace `API_TOKEN = ""` par un jeton secret. Saisis exactement le
même jeton dans Paramètres > Connexion ESP32 dans l’application. Le firmware masque l’option
OTA tant que ce jeton est vide et refuse les transferts non authentifiés.

## Publier une version

1. Augmente `FW_VERSION`, par exemple `ESP32-WROOM-32UE v1.6.0`.
2. Téléverse et vérifie le firmware par USB sur ton ESP32.
3. Dans Arduino IDE, utilise **Sketch > Export compiled Binary**.
4. Renomme le binaire principal en `roomba-esp32-v1.6.0.bin`. Ne joins pas les fichiers
   bootloader, partitions ou fichiers de données.
5. Ajoute ce fichier comme asset à une release publique du dépôt indiqué par
   `GitHubUpdateRepository.RELEASE_API`. Le firmware peut être joint à la release APK
   existante ou à une release séparée.
6. Dans l’application, ouvre Paramètres > Mise à jour de l’application et du firmware, vérifie
   que la version ESP32 détectée est correcte, puis appuie sur **Vérifier le firmware ESP32**.
   Si une version plus récente est trouvée, appuie sur **Télécharger et installer le firmware**.

Le téléphone télécharge le binaire depuis HTTPS, vérifie l’empreinte SHA-256 lorsque GitHub en
publie une, puis l’envoie à l’ESP32 sur le réseau local. Le Roomba doit être à l’arrêt ou sur sa
base. Ne coupe pas l’alimentation de l’ESP32 pendant le transfert ou son redémarrage.

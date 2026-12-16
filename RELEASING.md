# Publication d’une mise à jour Roomba

L’application vérifie la dernière GitHub Release du dépôt configuré dans `GitHubUpdateRepository`.
Chaque release doit contenir un APK signé avec la même clé que l’application déjà installée.

## Préparer une version

1. Dans `app/build.gradle.kts`, augmente `versionCode` et modifie `versionName`.
2. Mets à jour `app/src/main/assets/CHANGELOG.md` avec le même numéro de version.
3. Génère l’APK de production signé avec la clé habituelle. Garde l’identifiant `com.roomba.roombaapk` et cette clé pour les versions suivantes.
4. Crée une GitHub Release avec un tag de la forme `v1.2.0` et joins l’APK, par exemple `Roomba-1.2.0.apk`.

L’application compare le tag à sa version, télécharge le premier fichier `.apk` de la release puis ouvre l’installateur Android. Android demande à l’utilisateur d’autoriser l’installation depuis Roomba si nécessaire, puis de confirmer la mise à jour.

## Dépôt

L’URL de l’API de releases est définie dans `GitHubUpdateRepository.RELEASE_API`. Si le dépôt change, mets aussi cette URL à jour. La vérification ne peut trouver de mise à jour qu’après la publication d’une release publique contenant un APK.

La procédure pour publier le firmware ESP32 et l’activer en OTA est décrite dans [esp32/RELEASING_OTA.md](esp32/RELEASING_OTA.md).

# Configuration Firebase pour Roomba

La synchronisation utilise Firebase Authentication (e-mail/mot de passe) et Cloud Firestore.
Le même compte doit être utilisé sur chaque téléphone.

1. Crée un projet Firebase et ajoute une application Android avec l'identifiant `com.roomba.roombaapk`.
2. Active le fournisseur **E-mail/Mot de passe** dans Authentication.
3. Crée une base Cloud Firestore en mode production.
4. Télécharge `google-services.json` et place-le dans `app/google-services.json`.
5. Déploie `firestore.rules` avec `firebase deploy --only firestore:rules`.

Le plugin Google Services est appliqué automatiquement lorsque ce fichier est présent. Sans lui,
l'application reste compilable et affiche dans Paramètres que le service cloud n'est pas configuré.
Les journaux sont stockés localement dans Room puis fusionnés par identifiant de cycle dans le
chemin Firestore propre à chaque compte.

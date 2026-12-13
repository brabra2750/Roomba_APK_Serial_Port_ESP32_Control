# Changelog de la version 1.3

## **Application**

## Ajout / Optimisation
- Ajout des erreurs dans l'historique.
- Optimisation du système d'historique de données.
- Ajout d'un écran de démarrage qui se base sur les paramètes de thème choisis.
- Ajout d'un système de mise à jour. Possibilité de vérifier les mise à jour dans les paramètres.
- Ajout d'un système de synhronisation de données via une connexion à un compte. (Cette fonctionalité sera modifié plus tard et est temporaire.)
- Ajout du Numéro de Version dans l'onglet Infos.
- Ajout d'un changelog dans l'onglet Infos.
- Ajout d'un diagnostic sur le roomba en cas d'erreur.
- Ajout d'un joystick pour le pilotage manuel. Possibilité de choisir entre D-Pad et Joystick.
- Optimisation de l'interface.

## Correction / Modification
- Modification du nom de l'application par "Roomba".
- Modification de l'icone de l'application.
- Modification de la place de l'onglet Infos après Paramètres.
- Correction du bug d'erreur non affiché dans l'application quand le roomba en avait.
- Modification du système de choix de puissance (Eco, Standard, Turbo) car il était incompatible avec le roomba. Remplacer par un simple bouton pour activer l'aspiration.
- Correction du bug de vitesse de déplacement dans le pilotage manuel.

## A venir
- Modidfication du système de synchronisation de données via connexion à un compte.
- Optimisation de l'interface.
- Et d'autre fonctionnalitées !

## **ESP32**

## Ajout / Optimisation
- Optimisation de la détéction de fin de cycles.
- Ajout d'un système de sécurité. Si l'ESP32 pendant le pilotage manuel, ne reçoit plus de données... Il arrête les roues du roomba.
- Ajout de la conservation en mémoire non volatile des compteurs, du dernier cycle et de la dernière erreur, afin que l’application puisse les récupérer après une coupure.

## Correction / Modification
- Modification du programme pour qu'il fonctionne avec la nouvelle version de l'application.
- Modification de l'API des Moteurs, car Eco, Standard et Turbo n'était pas compatible.
- Correction du bug d'erreur du Roomba en ajoutant l'API du rapport d'erreur.

## A venir
- Optimisation du code.
- Système de sécurité.
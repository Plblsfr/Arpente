# Arpente

Application Android qui enregistre les sorties à pied, en randonnée, à vélo et à ski. Rien ne part vers un serveur d'Arpente : il n'y en a pas. Si la sauvegarde Google du téléphone est active, Android y copie les sorties, chiffrées.

## Modules

- `moteur` : calcul des statistiques et stockage, en Kotlin pur.
- `app` : écrans Compose, service d'enregistrement, lecture du GPS, du baromètre et du compteur de pas.
- `simulateur` : parcours synthétiques et capteurs bruités, pour les tests et le mode démo.
- `e2e` : tests de bout en bout sur émulateur, pilotés de l'extérieur de l'application.

## Quand le GPS disparaît

- Le baromètre continue de mesurer le dénivelé et de compter les descentes à ski.
- À pied, les pas estiment la distance. À ski, c'est le dénivelé et la pente habituelle de la sortie.
- Toute distance estimée est comptée à part, dans `distanceEstimeeM`, et annoncée à l'écran.
- La vitesse maximale n'est jamais déduite d'une coupure ni d'une position imprécise à plus de 20 m. Si elle n'a pas été mesurée, un tiret s'affiche.

## Altitude et dénivelé

- Le baromètre donne les variations, le GPS les recale : hauteur de départ et échelle. Un air très froid fausse sinon le dénivelé de 5 à 10 %.
- Quand le vent agite la pression, le seuil des petites bosses monte de 3 m (8 m à ski) jusqu'à 30 m.

## Ce qui compte comme une descente à ski

- Une descente régulière et toute droite, entre 2 et 8 m/s, est classée « en télécabine ». Une descente rapide sur moins de 8 % de pente est classée « en véhicule ». Aucune des deux ne compte dans les descentes, la vitesse maximale ou la distance à ski.
- Trois minutes à allure de voiture déclenchent une alerte qui propose de terminer la sortie.

## Carte

Le tracé s'affiche sur le Plan IGN, pendant et après la sortie. En pointillé : les passages sans GPS.

- Les tuiles viennent de `data.geopf.fr` : l'IGN voit donc quelle zone est affichée. La trace, elle, n'est jamais envoyée.
- Hors connexion, seules les zones vues ou téléchargées s'affichent. Le tracé reste visible.
- Le Plan IGN couvre la France. Ailleurs, le fond reste vide.

« Télécharger une carte » garde une zone de 25 km de côté environ sur le téléphone, jusqu'au zoom 15.

## Avant de partir

« Vérifier le téléphone » essaie le vrai GPS et le vrai baromètre, puis contrôle les autorisations, la batterie, l'économiseur d'énergie et l'espace libre. Elle ne dit « Prêt à partir » que si tout est bon.

## Quand quelque chose lâche

- GPS coupé, économiseur de batterie gênant ou téléphone plein : une alerte sonne pendant la sortie.
- Aucune position depuis 5 minutes, pause de plus de 30 minutes ou pause alors que vous avancez : une alerte sonne, puis se répète toutes les 30 minutes.
- Application tuée ou téléphone redémarré, même encore verrouillé : une alerte propose de reprendre, au plus tard une dizaine de minutes après.
- Plantage du moteur de carte (code natif) : pas d'alerte immédiate, Android relance l'enregistrement ou l'alerte ci-dessus prend le relais.
- Absence de plus de 30 minutes : le détail de la sortie indique de quand à quand rien n'a été mesuré.
- Mesure douteuse : « Partager l'enregistrement brut » donne le journal complet. Il se rejoue avec `lireJournal`, ce qui en fait un test.

## Export GPX

Depuis le détail d'une sortie, « Enregistrer » écrit un fichier GPX 1.1 à l'endroit choisi et « Partager » l'envoie à une autre application. Chaque coupure GPS ouvre un nouveau segment.

## Reprise après un arrêt brutal

Chaque mesure brute est ajoutée à un journal texte, synchronisé sur le disque toutes les cinq secondes. Le bilan se recalcule en relisant le journal.

## Essayer sans sortir

La version de test affiche quatre boutons « Démo ». Ils rejouent une sortie simulée 60 fois plus vite, avec une coupure GPS. Ces sorties portent la mention « démo ».

```
./gradlew :app:installDebug
```

## Tests

| Commande | Ce qui est vérifié |
| --- | --- |
| `./gradlew :moteur:test` | Bilan comparé à la vérité de parcours simulés, douze tirages de bruit par situation, et à de vraies traces publiques, grand froid, vent, retour en télécabine ou en voiture, journées de 12 heures, mesures absurdes, journaux tronqués |
| `./gradlew :app:testDebugUnitTest` | Écrans, service et export, captures dans `app/build/captures` |
| `./gradlew :e2e:connectedDebugAndroidTest` | Sortie complète sur émulateur : écran éteint, GPS coupé, arrêt forcé, plantage, carte avec et sans réseau, partage GPX |

Aucune sortie réelle n'a encore été enregistrée avec l'application.

## Licences

Le code est sous licence MIT. Les polices Bricolage Grotesque et Instrument Sans sont sous licence OFL, voir `licences/`. Fond de carte : © IGN, Plan IGN.

## Limites connues

- Sur une rando très lente enregistrée par une montre toutes les quatre secondes, la distance ressort 15 % sous celle de la montre.
- Sans baromètre, le dénivelé vient du GPS et les petites bosses sont ignorées.
- Le baromètre suit aussi la météo : quelques dizaines de mètres de dénivelé en trop sur une longue journée.
- Par vent très fort (pression agitée de 0,5 hPa), jusqu'à 30 m de dénivelé en trop par heure de marche à plat.
- Un téléphérique qui descend à plus de 8 m/s peut encore compter comme une descente à ski.
- Un trajet en voiture enregistré en mode vélo n'est pas reconnu.

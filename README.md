# Arpente

Application Android qui enregistre les sorties à pied, en randonnée, à vélo et à ski. Les sorties restent sur le téléphone.

## Modules

- `moteur` : calcul des statistiques et stockage, en Kotlin pur.
- `app` : écrans Compose, service d'enregistrement, lecture du GPS, du baromètre et du compteur de pas.
- `simulateur` : parcours synthétiques et capteurs bruités, pour les tests et le mode démo.
- `e2e` : tests de bout en bout sur émulateur, pilotés de l'extérieur de l'application.

## Quand le GPS disparaît

- Le baromètre continue de mesurer le dénivelé et de compter les descentes à ski.
- À pied, les pas estiment la distance. À ski, c'est le dénivelé et la pente habituelle de la sortie.
- Toute distance estimée est comptée à part, dans `distanceEstimeeM`.
- La vitesse maximale n'est jamais déduite d'une coupure.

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
- Application tuée ou téléphone redémarré : une alerte propose de reprendre, au plus tard une dizaine de minutes après.
- Mesure douteuse : « Partager l'enregistrement brut » donne le journal complet. Il se rejoue avec `lireJournal`, ce qui en fait un test.

## Export GPX

Depuis le détail d'une sortie, « Enregistrer » écrit un fichier GPX 1.1 à l'endroit choisi et « Partager » l'envoie à une autre application. Chaque coupure GPS ouvre un nouveau segment.

## Reprise après un arrêt brutal

Chaque mesure brute est ajoutée à un journal texte, synchronisé sur le disque toutes les cinq secondes. Le bilan se recalcule en relisant le journal.

## Essayer sans sortir

La version de test affiche quatre boutons « Démo ». Ils rejouent une sortie simulée 60 fois plus vite, avec une coupure GPS.

```
./gradlew :app:installDebug
```

## Tests

| Commande | Ce qui est vérifié |
| --- | --- |
| `./gradlew :moteur:test` | Bilan comparé à la vérité de parcours simulés, douze tirages de bruit par situation, et à de vraies traces publiques, journées de 12 heures, mesures absurdes, journaux tronqués |
| `./gradlew :app:testDebugUnitTest` | Écrans, service et export, captures dans `app/build/captures` |
| `./gradlew :e2e:connectedDebugAndroidTest` | Sortie complète sur émulateur : écran éteint, GPS coupé, arrêt forcé, plantage, carte avec et sans réseau, partage GPX |

Aucune sortie réelle n'a encore été enregistrée avec l'application.

## Licences

Le code est sous licence MIT. Les polices Bricolage Grotesque et Instrument Sans sont sous licence OFL, voir `licences/`. Fond de carte : © IGN, Plan IGN.

## Limites connues

- Sur une rando très lente enregistrée par une montre toutes les quatre secondes, la distance ressort 15 % sous celle de la montre.
- Sans baromètre, le dénivelé vient du GPS et les petites bosses sont ignorées.
- Le baromètre suit aussi la météo : quelques dizaines de mètres de dénivelé en trop sur une longue journée.

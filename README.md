# Arpente

Application Android qui enregistre les sorties à pied, en randonnée, à vélo et à ski. Tout reste sur le téléphone.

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
| `./gradlew :moteur:test` | Bilan comparé à la vérité de parcours simulés, douze tirages de bruit par situation, et à de vraies traces publiques |
| `./gradlew :app:testDebugUnitTest` | Écrans et service, captures dans `app/build/captures` |
| `./gradlew :e2e:connectedDebugAndroidTest` | Sortie complète sur émulateur : écran éteint, GPS coupé, arrêt forcé |

Aucune sortie réelle n'a encore été enregistrée avec l'application.

## Limites connues

- Sur une rando très lente enregistrée par une montre toutes les quatre secondes, la distance ressort 15 % sous celle de la montre.
- Sans baromètre, le dénivelé vient du GPS et les petites bosses sont ignorées.
- Le baromètre suit aussi la météo : quelques dizaines de mètres de dénivelé en trop sur une longue journée.

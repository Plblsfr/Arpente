# Arpente

Application Android qui enregistre les sorties à pied, en randonnée, à vélo et à ski. Tout reste sur le téléphone.

## Modules

- `moteur` : calcul des statistiques en Kotlin pur, sans dépendance Android.
- `simulateur` : parcours synthétiques et capteurs bruités, utilisés par les tests.

## Quand le GPS disparaît

- Le baromètre continue de mesurer le dénivelé et de compter les descentes à ski.
- À pied, les pas estiment la distance. À ski, c'est le dénivelé et la pente habituelle de la sortie.
- Toute distance estimée est comptée à part, dans `distanceEstimeeM`.
- La vitesse maximale n'est jamais déduite d'une coupure.

## Reprise après un arrêt brutal

Chaque mesure brute est ajoutée à un journal texte, synchronisé sur le disque toutes les cinq secondes. Le bilan se recalcule en relisant le journal.

## Tests

```
./gradlew :moteur:test
```

Les tests comparent le bilan à la vérité du parcours simulé, avec douze tirages de bruit par situation. Aucune sortie réelle n'a encore servi à valider les tolérances.

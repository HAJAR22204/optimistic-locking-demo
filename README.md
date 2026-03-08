# TP6 — Optimistic Locking avec JPA/Hibernate

Simulation du verrouillage optimiste dans un système de réservation de salles, utilisant l'annotation `@Version` de JPA et une base de données H2 en mémoire.

---

## Structure du projet

```
optimistic-locking-demo/
├── pom.xml
└── src/
    └── main/
        ├── java/
        │   └── com/example/
        │       ├── model/
        │       │   ├── Utilisateur.java
        │       │   ├── Salle.java
        │       │   └── Reservation.java          ← contient @Version
        │       ├── service/
        │       │   ├── ReservationService.java
        │       │   └── ReservationServiceImpl.java
        │       ├── ConcurrentReservationSimulator.java
        │       └── OptimisticLockingRetryHandler.java
        └── resources/
            └── META-INF/
                └── persistence.xml
```

---


## Fonctionnement

### 1. Mécanisme `@Version`

L'entité `Reservation` porte un champ de version géré automatiquement par Hibernate :

```java
@Version
private Long version;
```

- À la **création**, la version est initialisée à `0`
- À chaque **mise à jour**, Hibernate incrémente la version
- Lors du `UPDATE`, Hibernate vérifie que la version en base correspond à celle de l'objet en mémoire
- Si elles diffèrent → `OptimisticLockException` (un autre thread a modifié l'entité entre-temps)

### 2. Simulation de conflit concurrent

La classe `ConcurrentReservationSimulator` lance deux threads simultanément sur la même réservation :

- **Thread 1** : récupère la réservation, attend 1 seconde (simule un traitement long), puis modifie le motif
- **Thread 2** : récupère la réservation, modifie les dates immédiatement

Le Thread 2 valide en premier → sa version devient `1`.  
Quand le Thread 1 tente de valider avec version `0`, Hibernate détecte le conflit → `OptimisticLockException`.

### 3. Stratégie de retry (`OptimisticLockingRetryHandler`)

En cas de conflit, le handler recharge automatiquement l'entité depuis la base et retente l'opération, avec un backoff progressif :

```
Tentative 1 → conflit → attente 100ms
Tentative 2 → conflit → attente 200ms
Tentative 3 → conflit → abandon
```

---

## Exemple de sortie attendue

### Simulation du conflit (2 threads)

Les deux threads lisent la même réservation.

```
Thread 1 : Réservation récupérée, version = 0
Thread 2 : Réservation récupérée, version = 0
```

Ensuite :

```
Thread 2 : Réservation mise à jour avec succès !
Thread 1 : Conflit de verrouillage optimiste détecté !
```

 Cela montre que :

Thread 2 a modifié la réservation

Thread 1 a échoué car la version a changé

### État final après le conflit

```
État final de la réservation :
ID : 1
Motif : Présentation du projet informatique
Version : 1
```

 La version est passée de 0 → 1

### Simulation sans retry

```
=== Simulation d'un conflit sans retry ===
Thread 2 : Réservation mise à jour avec succès !
Thread 1 : Conflit de verrouillage optimiste détecté !
```

Puis :

```
État final de la réservation :
Version : 2
```

La version augmente encore.

### Simulation avec retry

```
=== Simulation d'un conflit avec retry ===
Essai #1 | Réservation chargée (version actuelle : 0)
Thread 1 : Modification du motif
Thread 2 : Modification des dates
```

Puis :

```
Modification enregistrée avec succès après 1 tentative(s).
Essai #1 -> conflit de concurrence détecté (optimistic locking).
```

Puis retry :

```
Essai #2 | Réservation chargée (version actuelle : 1)
Modification enregistrée avec succès après 2 tentative(s).
```

### État final avec retry

```
État final de la réservation avec retry :
ID : 1
Motif : Réunion d'équipe modifiée par Thread 1
Version : 2
```

Les deux modifications ont finalement réussi grâce au retry.


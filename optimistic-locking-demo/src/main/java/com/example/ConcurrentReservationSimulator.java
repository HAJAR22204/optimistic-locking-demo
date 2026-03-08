package com.example;

import com.example.model.Reservation;
import com.example.model.Salle;
import com.example.model.Utilisateur;
import com.example.service.ReservationService;
import com.example.service.ReservationServiceImpl;

import javax.persistence.EntityManager;
import javax.persistence.EntityManagerFactory;
import javax.persistence.OptimisticLockException;
import javax.persistence.Persistence;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;

public class ConcurrentReservationSimulator {

    private static final EntityManagerFactory emf =
            Persistence.createEntityManagerFactory("optimistic-locking-demo");
    private static final ReservationService reservationService = new ReservationServiceImpl(emf);

    public static void main(String[] args) throws InterruptedException {
        // Initialisation des données
        initData();

        // Simulation d'un conflit de réservation concurrent
        simulateConcurrentReservationConflict();


        //=====POUR LE FONCTIONNEMENT DE OptimisticLockingRetryHandler=====

        // Simulation d'un conflit de réservation concurrent sans retry
        System.out.println("\n=== Simulation d'un conflit sans retry ===");
        simulateConcurrentReservationConflict();

        // Réinitialisation des données
        initData();

        // Simulation d'un conflit de réservation concurrent avec retry
        System.out.println("\n=== Simulation d'un conflit avec retry ===");
        simulateConcurrentReservationConflictWithRetry();


        // Fermeture de l'EntityManagerFactory
        emf.close();
    }

    private static void initData() {
        // Création des utilisateurs
        Utilisateur utilisateur1 = new Utilisateur(
                "Benali",
                "Karim",
                "karim.benali@entreprise.com"
        );

        Utilisateur utilisateur2 = new Utilisateur(
                "El Idrissi",
                "Salma",
                "salma.elidrissi@entreprise.com"
        );

        // Création d'une salle
        Salle salle = new Salle("Salle C203", 45);
        salle.setDescription("Salle de conférence avec tableau interactif et système audio");

        // Persistance des entités
        EntityManagerFactory emf = Persistence.createEntityManagerFactory("optimistic-locking-demo");

        try {
            EntityManager em = emf.createEntityManager();

            em.getTransaction().begin();

            em.persist(utilisateur1);
            em.persist(utilisateur2);
            em.persist(salle);

            // Création d'une réservation
            Reservation reservation = new Reservation(
                    LocalDateTime.now().plusDays(2).withHour(9).withMinute(30),
                    LocalDateTime.now().plusDays(2).withHour(11).withMinute(30),
                    "Présentation du projet informatique"
            );

            reservation.setUtilisateur(utilisateur1);
            reservation.setSalle(salle);

            em.persist(reservation);

            em.getTransaction().commit();
            em.close();

            System.out.println("Initialisation des données terminée.");
            System.out.println("Nouvelle réservation enregistrée : " + reservation);

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static void simulateConcurrentReservationConflict() throws InterruptedException {
        // Récupération de la réservation
        Optional<Reservation> reservationOpt = reservationService.findById(1L);
        if (!reservationOpt.isPresent()) {
            System.out.println("Réservation non trouvée !");
            return;
        }

        Reservation reservation = reservationOpt.get();
        System.out.println("Réservation récupérée : " + reservation);

        // Création de deux threads qui vont modifier la même réservation
        CountDownLatch latch = new CountDownLatch(1);

        Thread thread1 = new Thread(() -> {
            try {
                // Attendre que les deux threads soient prêts
                latch.await();

                // Premier thread : modification du motif
                Reservation r1 = reservationService.findById(1L).get();
                System.out.println("Thread 1 : Réservation récupérée, version = " + r1.getVersion());

                // Simuler un traitement long
                Thread.sleep(1000);

                r1.setMotif("Réunion d'équipe modifiée par Thread 1");
                try {
                    reservationService.update(r1);
                    System.out.println("Thread 1 : Réservation mise à jour avec succès !");
                } catch (OptimisticLockException e) {
                    System.out.println("Thread 1 : Conflit de verrouillage optimiste détecté !");
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        });

        Thread thread2 = new Thread(() -> {
            try {
                // Attendre que les deux threads soient prêts
                latch.await();

                // Deuxième thread : modification des dates
                Reservation r2 = reservationService.findById(1L).get();
                System.out.println("Thread 2 : Réservation récupérée, version = " + r2.getVersion());

                // Modification immédiate
                r2.setDateDebut(r2.getDateDebut().plusHours(1));
                r2.setDateFin(r2.getDateFin().plusHours(1));

                try {
                    reservationService.update(r2);
                    System.out.println("Thread 2 : Réservation mise à jour avec succès !");
                } catch (OptimisticLockException e) {
                    System.out.println("Thread 2 : Conflit de verrouillage optimiste détecté !");
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        });

        // Démarrage des threads
        thread1.start();
        thread2.start();

        // Libération du latch pour que les deux threads commencent en même temps
        latch.countDown();

        // Attendre que les deux threads terminent
        thread1.join();
        thread2.join();

        // Vérification de l'état final de la réservation
        Optional<Reservation> finalReservationOpt = reservationService.findById(1L);
        finalReservationOpt.ifPresent(r -> {
            System.out.println("\nÉtat final de la réservation :");
            System.out.println("ID : " + r.getId());
            System.out.println("Motif : " + r.getMotif());
            System.out.println("Date début : " + r.getDateDebut());
            System.out.println("Date fin : " + r.getDateFin());
            System.out.println("Version : " + r.getVersion());
        });
    }


    //=====POUR LE FONCTIONNEMENT DE OptimisticLockingRetryHandler=====

    private static void simulateConcurrentReservationConflictWithRetry() throws InterruptedException {
        // Création du handler avec 3 tentatives maximum
        OptimisticLockingRetryHandler retryHandler = new OptimisticLockingRetryHandler(reservationService, 3);

        // Création de deux threads qui vont modifier la même réservation
        CountDownLatch latch = new CountDownLatch(1);

        Thread thread1 = new Thread(() -> {
            try {
                // Attendre que les deux threads soient prêts
                latch.await();

                // Premier thread : modification du motif avec retry
                retryHandler.executeWithRetry(1L, r -> {
                    System.out.println("Thread 1 : Modification du motif");
                    r.setMotif("Réunion d'équipe modifiée par Thread 1");

                    // Simuler un traitement long
                    try {
                        Thread.sleep(1000);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                });
            } catch (Exception e) {
                System.out.println("Thread 1 : Exception finale : " + e.getMessage());
            }
        });

        Thread thread2 = new Thread(() -> {
            try {
                // Attendre que les deux threads soient prêts
                latch.await();

                // Deuxième thread : modification des dates avec retry
                retryHandler.executeWithRetry(1L, r -> {
                    System.out.println("Thread 2 : Modification des dates");
                    r.setDateDebut(r.getDateDebut().plusHours(1));
                    r.setDateFin(r.getDateFin().plusHours(1));
                });
            } catch (Exception e) {
                System.out.println("Thread 2 : Exception finale : " + e.getMessage());
            }
        });

        // Démarrage des threads
        thread1.start();
        thread2.start();

        // Libération du latch pour que les deux threads commencent en même temps
        latch.countDown();

        // Attendre que les deux threads terminent
        thread1.join();
        thread2.join();

        // Vérification de l'état final de la réservation
        Optional<Reservation> finalReservationOpt = reservationService.findById(1L);
        finalReservationOpt.ifPresent(r -> {
            System.out.println("\nÉtat final de la réservation avec retry :");
            System.out.println("ID : " + r.getId());
            System.out.println("Motif : " + r.getMotif());
            System.out.println("Date début : " + r.getDateDebut());
            System.out.println("Date fin : " + r.getDateFin());
            System.out.println("Version : " + r.getVersion());
        });
    }

}
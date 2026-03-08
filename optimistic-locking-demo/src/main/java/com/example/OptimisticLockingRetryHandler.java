package com.example;

import com.example.model.Reservation;
import com.example.service.ReservationService;

import javax.persistence.OptimisticLockException;
import java.util.Optional;
import java.util.function.Consumer;

public class OptimisticLockingRetryHandler {

    private final ReservationService bookingService;
    private final int retryLimit;

    public OptimisticLockingRetryHandler(ReservationService bookingService, int retryLimit) {
        this.bookingService = bookingService;
        this.retryLimit = retryLimit;
    }

    public void executeWithRetry(Long reservationId, Consumer<Reservation> operation) {

        int retryCount = 0;
        boolean completed = false;

        while (!completed && retryCount < retryLimit) {

            retryCount++;

            try {

                Optional<Reservation> bookingOptional = bookingService.findById(reservationId);

                if (!bookingOptional.isPresent()) {
                    System.out.println("Aucune réservation trouvée pour l'identifiant fourni.");
                    return;
                }

                Reservation booking = bookingOptional.get();

                System.out.println(
                        "Essai #" + retryCount +
                                " | Réservation chargée (version actuelle : " +
                                booking.getVersion() + ")"
                );

                // Application de l'opération passée en paramètre
                operation.accept(booking);

                // Sauvegarde des modifications
                bookingService.update(booking);

                completed = true;

                System.out.println(
                        "Modification enregistrée avec succès après "
                                + retryCount + " tentative(s)."
                );

            } catch (OptimisticLockException e) {

                System.out.println(
                        "Essai #" + retryCount +
                                " -> conflit de concurrence détecté (optimistic locking)."
                );

                if (retryCount >= retryLimit) {
                    System.out.println(
                            "Nombre maximal de tentatives atteint. Opération annulée."
                    );
                    throw e;
                }

                // Pause avant la prochaine tentative pour éviter les collisions simultanées
                try {

                    long waitTime = 150L * retryCount;
                    Thread.sleep(waitTime);

                } catch (InterruptedException ie) {

                    Thread.currentThread().interrupt();
                    throw new RuntimeException(
                            "Interruption pendant la période d'attente", ie
                    );
                }
            }
        }
    }
}
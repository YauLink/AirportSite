package com.myapp.Airports.service;

import com.myapp.Airports.model.*;
import com.myapp.Airports.storage.api.ITicketFlightRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Coordinates creation of bookings, tickets, and ticket-flight associations.
 * <p>
 * Uses a transaction so all records for a booking are created together.
 * </p>
 */
@Service
public class TicketBookingService {

    private static final int BOOKING_CREATION_ATTEMPTS = 3;
    private static final Set<String> ALLOWED_FARES =
            Set.of("Economy", "Comfort", "Business");

    private final TicketService ticketService;
    private final BookingService bookingService;
    private final FlyingService flyingService;
    private final ITicketFlightRepository ticketFlightRepository;
    private final TransactionTemplate transactionTemplate;

    @Autowired
    public TicketBookingService(TicketService ticketService,
                                BookingService bookingService,
                                FlyingService flyingService,
                                ITicketFlightRepository ticketFlightRepository,
                                PlatformTransactionManager transactionManager) {
        this.ticketService = ticketService;
        this.bookingService = bookingService;
        this.flyingService = flyingService;
        this.ticketFlightRepository = ticketFlightRepository;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public TicketBookingService(TicketService ticketService,
                                BookingService bookingService,
                                FlyingService flyingService,
                                ITicketFlightRepository ticketFlightRepository) {
        this.ticketService = ticketService;
        this.bookingService = bookingService;
        this.flyingService = flyingService;
        this.ticketFlightRepository = ticketFlightRepository;
        this.transactionTemplate = null;
    }

    /**
     * Creates a complete booking using the canonical booking workflow.
     * Controllers must not duplicate pricing, reference generation, or ticket
     * creation rules.
     */
    public Booking createBookingForFlights(String passengerId,
                                           String passengerName,
                                           List<Integer> flightIds) {
        validateBookingRequest(passengerId, passengerName, flightIds);

        if (transactionTemplate == null) {
            return createBookingForFlightsInTransaction(passengerId, passengerName, flightIds);
        }

        DataIntegrityViolationException lastCollision = null;
        for (int attempt = 0; attempt < BOOKING_CREATION_ATTEMPTS; attempt++) {
            try {
                return transactionTemplate.execute(status ->
                        createBookingForFlightsInTransaction(passengerId, passengerName, flightIds));
            } catch (DataIntegrityViolationException exception) {
                if (!isBookingReferenceCollision(exception)) {
                    throw exception;
                }
                lastCollision = exception;
            }
        }

        throw new IllegalStateException(
                "Could not create booking after retrying booking-reference allocation",
                lastCollision);
    }

    private boolean isBookingReferenceCollision(DataIntegrityViolationException exception) {
        Throwable current = exception;
        while (current != null) {
            String message = current.getMessage();
            if (message != null) {
                String normalized = message.toLowerCase(java.util.Locale.ROOT);
                if ((normalized.contains("bookings_pkey")
                        || normalized.contains("book_ref"))
                        && (normalized.contains("duplicate")
                        || normalized.contains("unique")
                        || normalized.contains("primary key"))) {
                    return true;
                }
            }
            current = current.getCause();
        }
        return false;
    }

    private Booking createBookingForFlightsInTransaction(String passengerId,
                                                         String passengerName,
                                                         List<Integer> flightIds) {

        List<Flying> flights = flyingService.findAllByIds(flightIds);
        BigDecimal pricePerFlight = BigDecimal.valueOf(100);
        BigDecimal total = pricePerFlight.multiply(BigDecimal.valueOf(flights.size()));

        Booking booking = new Booking();
        booking.setBookRef(bookingService.generateBookRef());
        booking.setBookDate(LocalDateTime.now());
        booking.setTotalAmount(total);

        List<BigDecimal> amounts = flights.stream()
                .map(flight -> pricePerFlight)
                .toList();
        List<String> fares = flights.stream()
                .map(flight -> "Economy")
                .toList();

        return createBookingWithTickets(
                booking,
                passengerId,
                passengerName,
                "{}",
                flightIds,
                fares,
                amounts
        );
    }

    @Transactional
    public Booking createBookingWithTickets(Booking booking,
                                            String passengerId,
                                            String passengerName,
                                            String contactData,
                                            List<Integer> flightIds,
                                            List<String> fares,
                                            List<BigDecimal> amounts) {
        validateTicketData(booking, passengerId, passengerName, flightIds, fares, amounts);
        Booking savedBooking = bookingService.save(booking);
        createTicketsForBooking(
                savedBooking, passengerId, passengerName, contactData,
                flightIds, fares, amounts
        );
        return savedBooking;
    }

    @Transactional
    public void createTicketsForBooking(Booking booking,
                                        String passengerId,
                                        String passengerName,
                                        String contactData,
                                        List<Integer> flightIds,
                                        List<String> fares,
                                        List<BigDecimal> amounts) {
        validateTicketData(booking, passengerId, passengerName, flightIds, fares, amounts);

        List<Flying> flights = flyingService.findAllByIds(flightIds.stream().distinct().toList());
        Map<Integer, Flying> flightsById = flights.stream()
                .collect(Collectors.toMap(Flying::getFlightId, Function.identity()));
        List<Ticket> tickets = new java.util.ArrayList<>(flightIds.size());
        List<TicketFlight> ticketFlights = new java.util.ArrayList<>(flightIds.size());

        for (int i = 0; i < flightIds.size(); i++) {

            Integer flightId = flightIds.get(i);
            Flying flight = flightsById.get(flightId);
            if (flight == null) {
                throw new IllegalArgumentException("One or more flights were not found");
            }

            Ticket ticket = new Ticket();

            ticket.setTicketNo(generateTicketNo());
            ticket.setBooking(booking);
            ticket.setPassengerId(passengerId);
            ticket.setPassengerName(passengerName);
            ticket.setContactData(contactData);

            tickets.add(ticket);

            TicketFlight tf = new TicketFlight();

            TicketFlightId tfId = new TicketFlightId();
            tfId.setTicketNo(ticket.getTicketNo());
            tfId.setFlightId(flight.getFlightId());

            tf.setId(tfId);
            tf.setTicket(ticket);
            tf.setFlight(flight);
            tf.setFareConditions(fares.get(i));
            tf.setAmount(amounts.get(i));
            ticketFlights.add(tf);
        }

        ticketService.saveAll(tickets);
        ticketFlightRepository.saveAll(ticketFlights);
    }

    private void validateBookingRequest(String passengerId,
                                        String passengerName,
                                        List<Integer> flightIds) {
        if (passengerId == null || passengerId.isBlank()
                || passengerName == null || passengerName.isBlank()
                || flightIds == null || flightIds.isEmpty()
                || flightIds.stream().anyMatch(id -> id == null || id <= 0)) {
            throw new IllegalArgumentException("Passenger and at least one valid flight are required");
        }
    }

    private void validateTicketData(Booking booking,
                                    String passengerId,
                                    String passengerName,
                                    List<Integer> flightIds,
                                    List<String> fares,
                                    List<BigDecimal> amounts) {
        if (booking == null
                || passengerId == null || passengerId.isBlank()
                || passengerName == null || passengerName.isBlank()
                || flightIds == null || flightIds.isEmpty()
                || fares == null || amounts == null
                || flightIds.size() != fares.size()
                || flightIds.size() != amounts.size()
                || flightIds.stream().anyMatch(id -> id == null || id <= 0)
                || fares.stream().anyMatch(fare -> fare == null || !ALLOWED_FARES.contains(fare))
                || amounts.stream().anyMatch(amount -> amount == null || amount.signum() < 0)) {
            throw new IllegalArgumentException(
                    "Booking, passenger, flights, fares, and non-negative amounts are required");
        }
    }


    private String generateTicketNo() {
        return "T" + UUID.randomUUID().toString().replace("-", "")
                .substring(0, 12)
                .toUpperCase();
    }
}

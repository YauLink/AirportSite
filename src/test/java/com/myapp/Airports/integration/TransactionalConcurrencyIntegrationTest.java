package com.myapp.Airports.integration;

import com.myapp.Airports.exceptions.SeatUnavailableException;
import com.myapp.Airports.model.Booking;
import com.myapp.Airports.model.Aircraft;
import com.myapp.Airports.model.Flying;
import com.myapp.Airports.model.Ticket;
import com.myapp.Airports.model.TicketFlight;
import com.myapp.Airports.model.TicketFlightId;
import com.myapp.Airports.service.BookingService;
import com.myapp.Airports.service.TicketBookingService;
import com.myapp.Airports.storage.api.IBoardingPassRepository;
import com.myapp.Airports.storage.api.IAircraftRepository;
import com.myapp.Airports.storage.api.IAirportsRepository;
import com.myapp.Airports.storage.api.IBookingRepository;
import com.myapp.Airports.storage.api.IFlyingsRepository;
import com.myapp.Airports.storage.api.ITicketFlightRepository;
import com.myapp.Airports.storage.api.ITicketRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Exercises transaction behavior against the real test database. */
@SpringBootTest
@ActiveProfiles("test")
class TransactionalConcurrencyIntegrationTest {

    private static final String DATABASE_NAME =
            "txintegration_" + UUID.randomUUID().toString().replace("-", "");

    @DynamicPropertySource
    static void isolatedDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () ->
                "jdbc:h2:mem:" + DATABASE_NAME
                        + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE"
                        + ";INIT=CREATE SCHEMA IF NOT EXISTS bookings"
                        + ";DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE");
    }

    @Autowired
    private BookingService bookingService;

    @Autowired
    private TicketBookingService ticketBookingService;

    @Autowired
    private IBoardingPassRepository boardingPassRepository;

    @Autowired
    private IBookingRepository bookingRepository;

    @Autowired
    private IAircraftRepository aircraftRepository;

    @Autowired
    private IAirportsRepository airportsRepository;

    @Autowired
    private IFlyingsRepository flyingRepository;

    @Autowired
    private ITicketFlightRepository ticketFlightRepository;

    @Autowired
    private ITicketRepository ticketRepository;

    private TransactionTemplate transactionTemplate;

    @Autowired
    void configureTransactionTemplate(PlatformTransactionManager transactionManager) {
        transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @BeforeEach
    void cleanDatabase() {
        boardingPassRepository.deleteAll();
        ticketFlightRepository.deleteAll();
        ticketRepository.deleteAll();
        bookingRepository.deleteAll();
        flyingRepository.deleteAll();
        aircraftRepository.deleteAll();
        airportsRepository.deleteAll();
    }

    @Test
    void concurrentSeatAssignmentsAllowOnlyOneWinner() throws Exception {
        Flying flight = saveFlight();
        saveBookingWithTicket("BOOK1", "TICKET0000001", flight);
        saveBookingWithTicket("BOOK2", "TICKET0000002", flight);

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<Throwable> first = executor.submit(() -> assignSeatWhenStarted(
                    start, "BOOK1", "TICKET0000001", flight.getFlightId()));
            Future<Throwable> second = executor.submit(() -> assignSeatWhenStarted(
                    start, "BOOK2", "TICKET0000002", flight.getFlightId()));

            start.countDown();

            Throwable firstFailure = first.get(10, TimeUnit.SECONDS);
            Throwable secondFailure = second.get(10, TimeUnit.SECONDS);
            List<Throwable> failures = new ArrayList<>();
            failures.add(firstFailure);
            failures.add(secondFailure);

            assertEquals(1, failures.stream().filter(failure -> failure == null).count(),
                    "exactly one concurrent assignment must succeed");
            Throwable loser = failures.stream().filter(failure -> failure != null).findFirst().orElseThrow();
            assertInstanceOf(SeatUnavailableException.class, loser);
            assertEquals(1, boardingPassRepository.findAll().size());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void ticketCreationFailureRollsBackTheBooking() {
        Booking booking = new Booking(
                "ROLLBACK-1",
                LocalDateTime.now(),
                BigDecimal.valueOf(100));

        assertThrows(RuntimeException.class, () -> ticketBookingService.createBookingWithTickets(
                booking,
                "PASSENGER-1",
                "Passenger",
                "{}",
                List.of(999999),
                List.of("Economy"),
                List.of(BigDecimal.valueOf(100))));

        assertFalse(bookingRepository.existsById("ROLLBACK-1"),
                "booking must be rolled back when ticket creation fails");
        assertEquals(0, ticketRepository.count());
        assertEquals(0, ticketFlightRepository.count());
    }

    @Test
    void staleEntityUpdateFailsWithOptimisticLockConflict() {
        bookingRepository.saveAndFlush(new Booking(
                "VERSION-1",
                LocalDateTime.now(),
                BigDecimal.valueOf(100)));

        Booking firstRead = loadBooking("VERSION-1");
        Booking secondRead = loadBooking("VERSION-1");

        firstRead.setTotalAmount(BigDecimal.valueOf(125));
        transactionTemplate.execute(status -> {
            bookingRepository.saveAndFlush(firstRead);
            return null;
        });

        secondRead.setTotalAmount(BigDecimal.valueOf(150));
        assertThrows(ObjectOptimisticLockingFailureException.class, () ->
                transactionTemplate.execute(status -> {
                    bookingRepository.saveAndFlush(secondRead);
                    return null;
                }));

        Booking stored = loadBooking("VERSION-1");
        assertEquals(0, stored.getTotalAmount().compareTo(BigDecimal.valueOf(125)));
    }

    private Booking loadBooking(String bookRef) {
        return transactionTemplate.execute(status ->
                bookingRepository.findById(bookRef).orElseThrow());
    }

    private Throwable assignSeatWhenStarted(CountDownLatch start,
                                             String bookRef,
                                             String ticketNo,
                                             Integer flightId) {
        try {
            if (!start.await(5, TimeUnit.SECONDS)) {
                throw new AssertionError("concurrent assignment did not start");
            }
            bookingService.assignSeat(bookRef, ticketNo, flightId, "12A");
            return null;
        } catch (Throwable failure) {
            return failure;
        }
    }

    private Flying saveFlight() {
        aircraftRepository.saveAndFlush(new Aircraft("A01", "Test aircraft", 1000));
        airportsRepository.saveAndFlush(new com.myapp.Airports.model.Airport("JFK", "John F. Kennedy"));
        airportsRepository.saveAndFlush(new com.myapp.Airports.model.Airport("LAX", "Los Angeles"));

        Flying flight = new Flying();
        flight.setFlightNo("FL-TEST-1");
        flight.setScheduledDeparture(LocalDateTime.now().plusHours(1));
        flight.setScheduledArrival(LocalDateTime.now().plusHours(2));
        flight.setDepartureAirport("JFK");
        flight.setArrivalAirport("LAX");
        flight.setStatus("Scheduled");
        flight.setAircraftCode("A01");
        return flyingRepository.saveAndFlush(flight);
    }

    private void saveBookingWithTicket(String bookRef, String ticketNo, Flying flight) {
        Booking booking = bookingRepository.saveAndFlush(new Booking(
                bookRef,
                LocalDateTime.now(),
                BigDecimal.valueOf(100)));

        Ticket ticket = new Ticket();
        ticket.setTicketNo(ticketNo);
        ticket.setBooking(booking);
        ticket.setPassengerId(bookRef);
        ticket.setPassengerName(bookRef);
        ticket.setContactData("{}");
        ticketRepository.saveAndFlush(ticket);

        TicketFlight ticketFlight = new TicketFlight();
        TicketFlightId id = new TicketFlightId();
        id.setTicketNo(ticketNo);
        id.setFlightId(flight.getFlightId());
        ticketFlight.setId(id);
        ticketFlight.setTicket(ticket);
        ticketFlight.setFlight(flight);
        ticketFlight.setFareConditions("Economy");
        ticketFlight.setAmount(BigDecimal.valueOf(100));
        ticketFlightRepository.saveAndFlush(ticketFlight);
    }
}

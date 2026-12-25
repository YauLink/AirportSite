package com.myapp.Airports.integration;

import com.myapp.Airports.exceptions.SeatUnavailableException;
import com.myapp.Airports.model.Booking;
import com.myapp.Airports.model.Flying;
import com.myapp.Airports.model.Ticket;
import com.myapp.Airports.model.TicketFlight;
import com.myapp.Airports.model.TicketFlightId;
import com.myapp.Airports.service.BookingService;
import com.myapp.Airports.service.TicketBookingService;
import com.myapp.Airports.storage.api.IBoardingPassRepository;
import com.myapp.Airports.storage.api.IBookingRepository;
import com.myapp.Airports.storage.api.IFlyingsRepository;
import com.myapp.Airports.storage.api.ITicketFlightRepository;
import com.myapp.Airports.storage.api.ITicketRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Exercises transaction behavior against the real test database. */
@SpringBootTest
@ActiveProfiles("test")
class TransactionalConcurrencyIntegrationTest {

    @Autowired
    private BookingService bookingService;

    @Autowired
    private TicketBookingService ticketBookingService;

    @Autowired
    private IBoardingPassRepository boardingPassRepository;

    @Autowired
    private IBookingRepository bookingRepository;

    @Autowired
    private IFlyingsRepository flyingRepository;

    @Autowired
    private ITicketFlightRepository ticketFlightRepository;

    @Autowired
    private ITicketRepository ticketRepository;

    @BeforeEach
    void cleanDatabase() {
        boardingPassRepository.deleteAll();
        ticketFlightRepository.deleteAll();
        ticketRepository.deleteAll();
        bookingRepository.deleteAll();
        flyingRepository.deleteAll();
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

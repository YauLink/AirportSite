package com.myapp.Airports.integration;

import com.myapp.Airports.exceptions.SeatUnavailableException;
import com.myapp.Airports.model.Aircraft;
import com.myapp.Airports.model.Airport;
import com.myapp.Airports.model.Booking;
import com.myapp.Airports.model.Flying;
import com.myapp.Airports.model.Ticket;
import com.myapp.Airports.model.TicketFlight;
import com.myapp.Airports.model.TicketFlightId;
import com.myapp.Airports.service.BookingService;
import com.myapp.Airports.storage.api.IAircraftRepository;
import com.myapp.Airports.storage.api.IAirportsRepository;
import com.myapp.Airports.storage.api.IBoardingPassRepository;
import com.myapp.Airports.storage.api.IBookingRepository;
import com.myapp.Airports.storage.api.IFlyingsRepository;
import com.myapp.Airports.storage.api.ITicketFlightRepository;
import com.myapp.Airports.storage.api.ITicketRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

/** Verifies seat-allocation locking against PostgreSQL itself. */
@Testcontainers
@SpringBootTest
@ActiveProfiles("test")
@EnabledIfEnvironmentVariable(named = "RUN_POSTGRES_INTEGRATION_TESTS", matches = "true")
class PostgresTransactionalConcurrencyIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("airport_test")
            .withUsername("test")
            .withPassword("test")
            .withInitScript("postgres-test-schema.sql");

    @DynamicPropertySource
    static void postgresProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.jpa.database-platform",
                () -> "org.hibernate.dialect.PostgreSQLDialect");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
    }

    @Autowired
    private BookingService bookingService;

    @Autowired
    private IAircraftRepository aircraftRepository;

    @Autowired
    private IAirportsRepository airportsRepository;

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
        aircraftRepository.deleteAll();
        airportsRepository.deleteAll();
    }

    @Test
    void concurrentSeatAssignmentsAllowOnlyOneWinnerOnPostgres() throws Exception {
        Flying flight = saveFlight();
        saveBookingWithTicket("PGBOOK1", "PGTICKET00001", flight);
        saveBookingWithTicket("PGBOOK2", "PGTICKET00002", flight);

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<Throwable> first = executor.submit(() -> assignSeatWhenStarted(
                    start, "PGBOOK1", "PGTICKET00001", flight.getFlightId()));
            Future<Throwable> second = executor.submit(() -> assignSeatWhenStarted(
                    start, "PGBOOK2", "PGTICKET00002", flight.getFlightId()));
            start.countDown();

            List<Throwable> failures = new ArrayList<>();
            failures.add(first.get(15, TimeUnit.SECONDS));
            failures.add(second.get(15, TimeUnit.SECONDS));

            assertEquals(1, failures.stream().filter(failure -> failure == null).count());
            Throwable loser = failures.stream().filter(failure -> failure != null).findFirst().orElseThrow();
            assertInstanceOf(SeatUnavailableException.class, loser);
            assertEquals(1, boardingPassRepository.findAll().size());
        } finally {
            executor.shutdownNow();
        }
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
        airportsRepository.saveAndFlush(new Airport("JFK", "John F. Kennedy"));
        airportsRepository.saveAndFlush(new Airport("LAX", "Los Angeles"));

        Flying flight = new Flying();
        flight.setFlightNo("PG-FLIGHT-1");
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
                bookRef, LocalDateTime.now(), BigDecimal.valueOf(100)));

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

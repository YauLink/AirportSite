package com.myapp.Airports.service;

import com.myapp.Airports.exceptions.BookingNotFoundException;
import com.myapp.Airports.exceptions.InvalidBookingStateException;
import com.myapp.Airports.model.Booking;
import com.myapp.Airports.model.BookingStatus;
import com.myapp.Airports.model.TicketFlight;
import com.myapp.Airports.model.BoardingPass;
import com.myapp.Airports.model.BoardingPassId;
import com.myapp.Airports.storage.api.IBookingRepository;
import com.myapp.Airports.storage.api.IBoardingPassRepository;
import com.myapp.Airports.storage.api.ITicketFlightRepository;
import com.myapp.Airports.storage.api.IFlyingsRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.security.SecureRandom;
import java.time.LocalDateTime;

/**
 * Handles booking operations for flights.
 */
@Service
public class BookingService {

    private static final String BOOKING_REF_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final int BOOKING_REF_LENGTH = 32;
    private static final int BOOKING_REF_ATTEMPTS = 5;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final IBookingRepository bookingRepository;
    private final ITicketFlightRepository ticketFlightRepository;
    private final IBoardingPassRepository boardingPassRepository;
    private final IFlyingsRepository flyingRepository;
    private final BoardingPassService boardingPassService;

    public BookingService(
            IBookingRepository bookingRepository,
            ITicketFlightRepository ticketFlightRepository,
            IBoardingPassRepository boardingPassRepository,
            IFlyingsRepository flyingRepository,
            BoardingPassService boardingPassService) {

        this.bookingRepository = bookingRepository;
        this.ticketFlightRepository = ticketFlightRepository;
        this.boardingPassRepository = boardingPassRepository;
        this.flyingRepository = flyingRepository;
        this.boardingPassService = boardingPassService;
    }

    @Transactional(readOnly = true)
    public Page<Booking> findAll(int page, int size) {

        PageRequest req = PageRequest.of(
                page,
                size,
                Sort.by("bookDate").descending());

        return bookingRepository.findAll(req);
    }

    public String generateBookRef() {
        for (int attempt = 0; attempt < BOOKING_REF_ATTEMPTS; attempt++) {
            StringBuilder ref = new StringBuilder(BOOKING_REF_LENGTH);
            for (int i = 0; i < BOOKING_REF_LENGTH; i++) {
                ref.append(BOOKING_REF_ALPHABET.charAt(
                        SECURE_RANDOM.nextInt(BOOKING_REF_ALPHABET.length())));
            }
            String candidate = ref.toString();
            if (!bookingRepository.existsById(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("Could not allocate a unique booking reference");
    }

    @Transactional(readOnly = true)
    public Page<Booking> findAllByPassengerId(String passengerId, int page, int size) {
        PageRequest req = PageRequest.of(
                page,
                size,
                Sort.by("bookDate").descending());
        return bookingRepository.findAllByPassengerId(passengerId, req);
    }

    @Transactional(readOnly = true)
    public Booking findByBookRef(String bookRef) {

        return bookingRepository.findById(bookRef)
                .orElseThrow(() -> new BookingNotFoundException(bookRef));
    }

    @Transactional(readOnly = true)
    public Booking findByBookRefAndPassengerId(String bookRef, String passengerId) {
        return bookingRepository.findByBookRefAndPassengerId(bookRef, passengerId)
                .orElseThrow(() -> new BookingNotFoundException(bookRef));
    }

    @Transactional
    public void updateBooking(
            String bookRef,
            Booking updatedBooking) {

        performUpdate(bookRef, updatedBooking);
    }

    @Transactional
    public Booking updateBookingAndReturn(
            String bookRef,
            Booking updatedBooking) {

        return performUpdate(bookRef, updatedBooking);
    }

    private Booking performUpdate(
            String bookRef,
            Booking updatedBooking) {

        Booking existing = findByBookRef(bookRef);

        if (BookingStatus.CANCELLED == existing.getStatus()) {
            throw new InvalidBookingStateException("Cancelled bookings cannot be updated");
        }

        existing.setBookDate(updatedBooking.getBookDate());
        existing.setTotalAmount(updatedBooking.getTotalAmount());

        return bookingRepository.save(existing);
    }

    @Transactional
    public void cancelBooking(String bookRef) {

        Booking booking = findByBookRef(bookRef);

        if (BookingStatus.CANCELLED == booking.getStatus()) {
            return;
        }

        booking.setStatus(BookingStatus.CANCELLED);
        booking.setCancelledAt(LocalDateTime.now());
        bookingRepository.save(booking);
    }

    @Transactional
    public Booking save(Booking booking) {

        return bookingRepository.save(booking);
    }

    @Transactional
    public void delete(String bookRef) {

        Booking booking = findByBookRef(bookRef);

        bookingRepository.delete(booking);
    }

    @Transactional
    public void assignSeat(
            String bookRef,
            String ticketNo,
            Integer flightId,
            String seatNo) {

        if (ticketNo == null || ticketNo.isBlank()
                || flightId == null || seatNo == null || seatNo.isBlank()) {
            throw new InvalidBookingStateException("Ticket, flight, and seat are required");
        }

        List<TicketFlight> ticketFlights = ticketFlightRepository.findByBookingRef(bookRef);

        if (ticketFlights.isEmpty()) {
            throw new BookingNotFoundException(bookRef);
        }

        Booking booking = findByBookRef(bookRef);
        if (BookingStatus.CANCELLED == booking.getStatus()) {
            throw new InvalidBookingStateException("Cancelled bookings cannot receive seats");
        }

        TicketFlight target = ticketFlights.stream()
                .filter(tf -> ticketNo.equals(tf.getTicketNo())
                        && flightId.equals(tf.getFlightId()))
                .findFirst()
                .orElseThrow(() -> new BookingNotFoundException(bookRef));

        // Lock only the selected flight. This serializes boarding-number
        // allocation while allowing different segments to be assigned independently.
        flyingRepository.findByIdForUpdate(flightId)
                .orElseThrow(() -> new BookingNotFoundException(bookRef));

        BoardingPassId passId = new BoardingPassId();
        passId.setTicketNo(ticketNo);
        passId.setFlightId(flightId);

        BoardingPass pass = boardingPassRepository.findById(passId)
                .orElseGet(() -> {
                    BoardingPass created = new BoardingPass();
                    created.setId(passId);
                    created.setBoardingNo(boardingPassRepository
                            .findMaxBoardingNoByFlightId(flightId) + 1);
                    return created;
                });
        pass.setSeatNo(seatNo);
        boardingPassService.create(pass);
        target.setSeatNo(seatNo);
        ticketFlightRepository.save(target);
    }

    /** Backward-compatible allocation for callers that do not yet identify a segment. */
    @Transactional
    public void assignSeat(String bookRef, String seatNo) {
        TicketFlight next = findNextUnassignedTicketFlight(bookRef);
        assignSeat(bookRef, next.getTicketNo(), next.getFlightId(), seatNo);
    }

    @Transactional(readOnly = true)
    public TicketFlight findNextUnassignedTicketFlight(String bookRef) {
        List<TicketFlight> ticketFlights = ticketFlightRepository.findByBookingRef(bookRef);
        if (ticketFlights.isEmpty()) {
            throw new BookingNotFoundException(bookRef);
        }
        return ticketFlights.stream()
                .filter(ticketFlight -> ticketFlight.getSeatNo() == null)
                .findFirst()
                .orElseThrow(() -> new InvalidBookingStateException(
                        "All ticket segments already have seats assigned"));
    }

    @Transactional(readOnly = true)
    public Integer findFirstFlightIdByBookingRef(String bookRef) {
        return ticketFlightRepository.findByBookingRef(bookRef).stream()
                .map(TicketFlight::getFlightId)
                .findFirst()
                .orElseThrow(() -> new BookingNotFoundException(bookRef));
    }

    @Transactional(readOnly = true)
    public List<Booking> findByFlightId(Integer flightId) {

        return ticketFlightRepository.findBookingsByFlight(flightId);
    }
}

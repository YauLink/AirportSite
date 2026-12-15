package com.myapp.Airports.service;

import com.myapp.Airports.exceptions.SeatUnavailableException;
import com.myapp.Airports.exceptions.FlightNotFoundException;
import com.myapp.Airports.model.Booking;
import com.myapp.Airports.model.Seat;
import com.myapp.Airports.model.SeatId;
import com.myapp.Airports.model.Ticket;
import com.myapp.Airports.storage.api.IFlyingsRepository;
import com.myapp.Airports.storage.api.ISeatRepository;
import com.myapp.Airports.storage.api.ITicketRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Handles seat operations for flights.
 */
@Service
public class SeatService {

    private final ISeatRepository seatRepository;
    private final IFlyingsRepository flyingRepository;

    public SeatService(ISeatRepository repository, IFlyingsRepository flyingRepository) {
        this.seatRepository = repository;
        this.flyingRepository = flyingRepository;
    }

    @Transactional(readOnly = true)
    public List<Seat> getAll() {
        return seatRepository.findAll();
    }

    @Transactional(readOnly = true)
    public Seat getById(SeatId id) {

        return seatRepository.findById(id)
                .orElseThrow(() -> new SeatUnavailableException("Seat was not found: " + id));
    }

    @Transactional
    public Seat save(Seat seat) {
        return seatRepository.save(seat);
    }

    @Transactional
    public void delete(SeatId id) {

        Seat seat = getById(id);

        seatRepository.delete(seat);
    }

    @Transactional(readOnly = true)
    public List<Seat> findAvailableForFlight(Integer flightId) {
        if (flightId == null) {
            throw new FlightNotFoundException("Flight id is required");
        }
        if (!flyingRepository.existsById(flightId)) {
            throw new FlightNotFoundException(flightId.longValue());
        }
        return seatRepository.findAvailableSeatsByFlightId(flightId);
    }
}

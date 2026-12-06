package com.myapp.Airports.service;

import com.myapp.Airports.exceptions.BookingNotFoundException;
import com.myapp.Airports.exceptions.TicketNotFoundException;
import com.myapp.Airports.model.Booking;
import com.myapp.Airports.model.Ticket;
import com.myapp.Airports.storage.api.IBookingRepository;
import com.myapp.Airports.storage.api.ITicketRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Handles ticket operations for flights.
 */
@Service
public class TicketService {

    private final ITicketRepository ticketRepo;
    private final IBookingRepository bookingRepo;

    public TicketService(
            ITicketRepository ticketRepo,
            IBookingRepository bookingRepo) {

        this.ticketRepo = ticketRepo;
        this.bookingRepo = bookingRepo;
    }

    public List<Ticket> findAll() {
        return ticketRepo.findAllWithBooking();
    }

    public Page<Ticket> getAllTickets(int n, int page) {
        return ticketRepo.findAll(
                PageRequest.of(page, n)
        );
    }

    public Ticket findById(String ticketNo) {

        return ticketRepo.findByIdWithBooking(ticketNo)
                .orElseThrow(() -> new TicketNotFoundException(ticketNo));
    }

    public List<Ticket> findAllByUserId(String passengerId) {
        return ticketRepo.findAllByPassengerId(passengerId);
    }

    public Ticket save(Ticket ticket) {
        return ticketRepo.save(ticket);
    }

    public List<Ticket> saveAll(List<Ticket> tickets) {
        return ticketRepo.saveAll(tickets);
    }

    public void delete(String ticketNo) {

        Ticket ticket = findById(ticketNo);

        ticketRepo.delete(ticket);
    }

    public Booking getBooking(String bookRef) {

        return bookingRepo.findById(bookRef)
                .orElseThrow(() -> new BookingNotFoundException(bookRef));
    }
}

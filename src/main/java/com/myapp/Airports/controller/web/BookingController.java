package com.myapp.Airports.controller.web;

import com.myapp.Airports.dto.BookingDTO;
import com.myapp.Airports.exceptions.SeatUnavailableException;
import com.myapp.Airports.mapper.BookingMapper;
import com.myapp.Airports.model.Booking;
import com.myapp.Airports.model.Seat;
import com.myapp.Airports.model.TicketFlight;
import com.myapp.Airports.service.BookingService;
import com.myapp.Airports.service.SeatService;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.ui.Model;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

/**
 * MVC controller responsible for managing flight bookings.
 * <p>
 * Provides endpoints for creating and retrieving booking information.
 * </p>
 */
@Controller
@RequestMapping("/bookings")
public class BookingController {

    private final BookingService bookingService;
    private final SeatService seatService;

    public BookingController(BookingService bService, SeatService sService) {
        this.bookingService = bService;
        this.seatService = sService;
    }

    @GetMapping("/list")
    public String getAll(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "30") int size,
            Model model) {

        Page<Booking> bookingsPage = bookingService.findAll(page, size);

        model.addAttribute("bookingsPage", bookingsPage);
        model.addAttribute("currentPage", bookingsPage.getNumber());
        model.addAttribute("totalPages", bookingsPage.getTotalPages());

        return "bookings/list";
    }

    @PostMapping
    public String create(@ModelAttribute BookingDTO dto) {
        Booking booking = BookingMapper.toEntity(dto);
        bookingService.save(booking);
        return "redirect:/bookings/list";
    }

    @DeleteMapping("/{id}")
    public String delete(@PathVariable String id) {
        bookingService.delete(id);
        return "redirect:/bookings/list";
    }

    @GetMapping("/edit/{ref}")
    public String editBooking(@PathVariable("ref") String ref, Model model) {
        Booking booking = bookingService.findByBookRef(ref);
        model.addAttribute("booking", booking);
        return "bookings/edit";
    }

    @PostMapping("/update/{ref}")
    public String updateBooking(@PathVariable("ref") String ref, @ModelAttribute Booking booking) {
        bookingService.updateBooking(ref, booking);
        return "redirect:/bookings/list";
    }

    @PostMapping("/cancel/{ref}")
    public String cancelBooking(@PathVariable("ref") String ref) {
        bookingService.cancelBooking(ref);
        return "redirect:/bookings/list";
    }

    @GetMapping("/seats/{flight_id}")
    public String showSeatSelection(@PathVariable Integer flight_id, Model model) {
        List<Seat> availableSeats = seatService.findAvailableForFlight(flight_id);
        model.addAttribute("flightId", flight_id);
        model.addAttribute("seats", availableSeats);
        return "bookings/seats";
    }

    @GetMapping("/select-seat/{ref}")
    public String showSeatSelectionForBooking(
            @PathVariable String ref,
            Model model) {

        TicketFlight ticketFlight = bookingService.findNextUnassignedTicketFlight(ref);
        Integer flightId = ticketFlight == null
                ? bookingService.findFirstFlightIdByBookingRef(ref)
                : ticketFlight.getFlightId();
        model.addAttribute("bookingRef", ref);
        model.addAttribute("ticketNo", ticketFlight == null ? null : ticketFlight.getTicketNo());
        model.addAttribute("flightId", flightId);
        model.addAttribute("seats", seatService.findAvailableForFlight(flightId));
        return "bookings/seats";
    }

    @PostMapping("/assign/{ref}")
    public String assignSeat(
            @PathVariable String ref,
            @RequestParam("seatNo") String seatNo,
            @RequestParam(value = "ticketNo", required = false) String ticketNo,
            @RequestParam(value = "flightId", required = false) Integer flightId,
            RedirectAttributes redirectAttributes) {
        try {
            if (ticketNo == null || flightId == null) {
                bookingService.assignSeat(ref, seatNo);
            } else {
                bookingService.assignSeat(ref, ticketNo, flightId, seatNo);
            }
            redirectAttributes.addFlashAttribute("success", "Seat assigned successfully.");
            return "redirect:/bookings/list";
        } catch (SeatUnavailableException ex) {
            redirectAttributes.addFlashAttribute("error", "That seat was just taken. Please choose another seat.");
            return "redirect:/bookings/select-seat/" + ref;
        }
    }
}

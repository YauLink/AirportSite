package com.myapp.Airports.controller.web;

import com.myapp.Airports.model.Booking;
import com.myapp.Airports.model.Flying;
import com.myapp.Airports.model.JwtUserPrincipal;
import com.myapp.Airports.service.BookingService;
import com.myapp.Airports.service.FlyingService;
import com.myapp.Airports.service.TicketBookingService;
import org.springframework.stereotype.Controller;
import org.springframework.security.core.Authentication;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import jakarta.servlet.http.HttpSession;
import java.util.List;

/**
 * MVC controller responsible for flight booking operations.
 * <p>
 * Provides endpoints for confirming selected flights
 * and creating bookings for authenticated users.
 * </p>
 */
@Controller
@RequestMapping("/user")
public class FlightBookingController {

    private final BookingService bookingService;
    private final TicketBookingService ticketBookingService;
    private final FlyingService flyingService;

    public FlightBookingController(BookingService bookingService,
                                   TicketBookingService ticketBookingService,
                                   FlyingService flyingService) {
        this.bookingService = bookingService;
        this.ticketBookingService = ticketBookingService;
        this.flyingService = flyingService;
    }

    @PostMapping("/confirm")
    public String confirmBooking(@RequestParam("flightIds") List<Integer> flightIds,
                                 HttpSession session,
                                 Authentication authentication,
                                 Model model) {

        JwtUserPrincipal user = currentUser(authentication);

        if (user == null) {
            return "redirect:/user/login";
        }

        String passengerName = user.getFullName();

        List<Flying> flights = flyingService.findAllByIds(flightIds);

        model.addAttribute("flights", flights);
        model.addAttribute("passengerName", passengerName);

        session.setAttribute("SELECTED_FLIGHTS", flightIds);

        return "user/booking_form";
    }

    @PostMapping("/book")
    public String bookFlights(HttpSession session,
                              Authentication authentication) {

        JwtUserPrincipal user = currentUser(authentication);

        if (user == null) {
            return "redirect:/user/login";
        }

        String passengerId = String.valueOf(user.getUserId());
        String passengerName = user.getFullName();

        List<Integer> flightIds =
                (List<Integer>) session.getAttribute("SELECTED_FLIGHTS");

        if (flightIds == null || flightIds.isEmpty()) {
            return "redirect:/filters";
        }

        ticketBookingService.createBookingForFlights(
                passengerId,
                passengerName,
                flightIds
        );

        session.removeAttribute("SELECTED_FLIGHTS");

        return "redirect:/user/cabinet";
    }

    private JwtUserPrincipal currentUser(Authentication authentication) {
        if (authentication == null
                || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof JwtUserPrincipal user)) {
            return null;
        }

        return user;
    }
}

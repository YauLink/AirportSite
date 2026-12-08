package com.myapp.Airports.controller.web;

import com.myapp.Airports.model.Booking;
import com.myapp.Airports.model.Flying;
import com.myapp.Airports.model.JwtUserPrincipal;
import com.myapp.Airports.service.BookingService;
import com.myapp.Airports.service.FlyingService;
import com.myapp.Airports.service.JwtService;
import com.myapp.Airports.service.TicketBookingService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(FlightBookingController.class)
@WithMockUser
class FlightBookingControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private BookingService bookingService;

    @MockBean
    private TicketBookingService ticketBookingService;

    @MockBean
    private FlyingService flyingService;

    @MockBean
    private JwtService jwtService;


    @Test
    void shouldRedirectToLoginWhenUserNotInSession() throws Exception {
        mockMvc.perform(post("/user/book")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/user/login"));

        verifyNoInteractions(bookingService);
    }

    @Test
    void shouldCreateBookingAndRedirectToCabinet() throws Exception {

        when(flyingService.findAllByIds(List.of(1, 2)))
                .thenReturn(List.of(new Flying(), new Flying()));
        when(ticketBookingService.createBookingForFlights(
                "123", "John Doe", List.of(1, 2)))
                .thenReturn(new Booking("BOOK123", java.time.LocalDateTime.now(), java.math.BigDecimal.valueOf(200)));

        JwtUserPrincipal user = new JwtUserPrincipal(123L, "john", "John Doe", "USER");

        mockMvc.perform(post("/user/book")
                        .with(csrf())
                        .with(authentication(new UsernamePasswordAuthenticationToken(
                                user, null, List.of())))
                        .sessionAttr("SELECTED_FLIGHTS", List.of(1, 2)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/user/cabinet"));

        verify(ticketBookingService, times(1)).createBookingForFlights(
                "123", "John Doe", List.of(1, 2));
    }
}

package com.myapp.Airports.service;

import com.myapp.Airports.dto.FlyingDTO;
import com.myapp.Airports.exceptions.FlightNotFoundException;
import com.myapp.Airports.model.Flying;
import com.myapp.Airports.storage.api.IFlyingsRepository;
import jakarta.persistence.criteria.CriteriaBuilder;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * Handles flight persistence, lookup, filtering, and updates.
 */
@Service
public class FlyingService {

    private final IFlyingsRepository flyingRepository;

    public FlyingService(IFlyingsRepository flyingRepository) {
        this.flyingRepository = flyingRepository;
    }

    @Transactional
    public void save(Flying flying) {
        flyingRepository.save(flying);
    }

    @Transactional
    public Flying saveAndReturn(Flying flying) {
        return flyingRepository.save(flying);
    }

    @Transactional(readOnly = true)
    public List<Flying> findAll() {
        return flyingRepository.findAll();
    }

    @Transactional(readOnly = true)
    public long countByRoute(String departureAirport, String arrivalAirport) {
        return flyingRepository.countByDepartureAirportAndArrivalAirport(
                departureAirport, arrivalAirport);
    }

    @Transactional(readOnly = true)
    public List<Flying> findByRoute(String departureAirport,
                                    String arrivalAirport,
                                    int page,
                                    int pageSize) {
        return flyingRepository.findAllByDepartureAirportAndArrivalAirport(
                departureAirport,
                arrivalAirport,
                PageRequest.of(page, pageSize));
    }

    @Transactional(readOnly = true)
    public Flying getById(Integer id) {
        return flyingRepository.getById(id);
    }

    @Transactional(readOnly = true)
    public List<Flying> findAllByIds(List<Integer> ids) {

        List<Flying> flights = flyingRepository.findAllById(ids);

        if (flights.size() != ids.size()) {
            throw new FlightNotFoundException(
                    "One or more flights were not found."
            );
        }

        return flights;
    }

    @Transactional(readOnly = true)
    public Flying findById(Integer id) {

        return flyingRepository.findById(id)
                .orElseThrow(() ->
                        new FlightNotFoundException(id.longValue())
                );
    }

    @Transactional
    public void deleteById(Integer id) {

        Flying flight = findById(id);

        flyingRepository.delete(flight);
    }

    @Transactional
    public void update(Integer id, FlyingDTO dto) {

        Flying flight = findById(id);

        flight.setFlightNo(dto.getFlightNo());
        flight.setScheduledDeparture(dto.getScheduledDeparture());
        flight.setScheduledArrival(dto.getScheduledArrival());
        flight.setDepartureAirport(dto.getDepartureAirport());
        flight.setArrivalAirport(dto.getArrivalAirport());
        flight.setStatus(dto.getStatus());
        flight.setAircraftCode(dto.getAircraftCode());

        flyingRepository.save(flight);
    }
}


package com.myapp.Airports.service;

import com.myapp.Airports.model.Airport;
import com.myapp.Airports.storage.api.IAirportsRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Encapsulates airport repository access for the presentation layer. */
@Service
public class AirportService {

    private final IAirportsRepository repository;

    public AirportService(IAirportsRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public List<Airport> findAll() {
        return repository.findAll();
    }
}

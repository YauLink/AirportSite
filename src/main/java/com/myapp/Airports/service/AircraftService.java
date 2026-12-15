package com.myapp.Airports.service;

import com.myapp.Airports.model.Aircraft;
import com.myapp.Airports.storage.api.IAircraftRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Handles aircraft persistence and lookup operations.
 */
@Service
public class AircraftService {

    private final IAircraftRepository repository;

    public AircraftService(IAircraftRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public List<Aircraft> getAll() {
        return repository.findAll();
    }

    @Transactional(readOnly = true)
    public Aircraft getById(String id) {
        return repository.findById(id).orElseThrow();
    }

    @Transactional
    public Aircraft save(Aircraft aircraft) {
        return repository.save(aircraft);
    }

    @Transactional
    public void delete(String id) {
        repository.deleteById(id);
    }
}

package com.myapp.Airports.view;

import com.myapp.Airports.storage.api.*;
import com.myapp.Airports.model.*;
import com.myapp.Airports.view.api.IAirportsView;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public class AirportView implements IAirportsView {
    private IAirportsRepository repository;

    public AirportView(IAirportsRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public List<Airport> getAll() {
        return this.repository.findAll();
    }
}

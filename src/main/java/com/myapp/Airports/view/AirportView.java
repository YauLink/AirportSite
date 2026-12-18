package com.myapp.Airports.view;

import com.myapp.Airports.model.*;
import com.myapp.Airports.service.AirportService;
import com.myapp.Airports.view.api.IAirportsView;

import java.util.List;

public class AirportView implements IAirportsView {
    private final AirportService service;

    public AirportView(AirportService service) {
        this.service = service;
    }

    public List<Airport> getAll() {
        return service.findAll();
    }
}

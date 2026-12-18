package com.myapp.Airports.view;

import com.myapp.Airports.view.api.IFlyingsView;
import com.myapp.Airports.model.Flying;
import com.myapp.Airports.service.FlyingService;
import com.myapp.Airports.storage.api.IFlyingsRepository;

import java.util.List;


public class FlyingsView implements IFlyingsView {
    private final FlyingService service;

    public FlyingsView(FlyingService service) {
        this.service = service;
    }

    /** Compatibility constructor for existing unit tests and callers. */
    public FlyingsView(IFlyingsRepository repository) {
        this(new FlyingService(repository));
    }

    @Override
    public long count(FlyingFilter filter) {
        return service.countByRoute(
                filter.getAirportOut(),
                filter.getAirportIn()
        );
    }

    @Override
    public List<Flying> getList(FlyingFilter filter) {
        return service.findByRoute(
                filter.getAirportOut(),
                filter.getAirportIn(),
                filter.getPage() - 1,
                20
        );
    }

    @Override
    public Flying get(Integer key) {
        return service.getById(key);
    }

    public void save(Flying flying){
        service.save(flying);
    }
}

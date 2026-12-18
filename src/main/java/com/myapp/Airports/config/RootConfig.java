package com.myapp.Airports.config;

import com.myapp.Airports.service.AirportService;
import com.myapp.Airports.service.FlyingService;
import com.myapp.Airports.view.FlyingsView;
import com.myapp.Airports.view.api.IAirportsView;
import com.myapp.Airports.view.AirportView;
import com.myapp.Airports.view.api.IFlyingsView;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestTemplate;


@Configuration
@ComponentScan("com.myapp.Airports.config")
public class RootConfig {

    @Bean
    public IAirportsView airportsView(AirportService service){
        return new AirportView(service);
    }

    @Bean
    public IFlyingsView flyingsView(FlyingService service){
        return new FlyingsView(service);
    }

    @Bean
    public RestTemplate restTemplate() {
        return new RestTemplate();
    }
}


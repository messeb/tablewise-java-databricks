package net.messeb.tablewise.infrastructure.runtime;

import net.messeb.tablewise.application.forecast.RecomputeForecast;
import net.messeb.tablewise.application.publishing.PublishToLandingZone;
import net.messeb.tablewise.infrastructure.settings.TablewiseProperties;
import net.messeb.tablewise.infrastructure.local.demo.DemoDataSeeder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** Prepares demo data on start and optionally publishes reference data to the landing zone. */
@Component
class StartupRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(StartupRunner.class);
    private static final int FORECAST_DAYS = 14;

    private final DemoDataSeeder seeder;
    private final RecomputeForecast forecast;
    private final PublishToLandingZone publishing;
    private final TablewiseProperties properties;

    StartupRunner(DemoDataSeeder seeder, RecomputeForecast forecast, PublishToLandingZone publishing, TablewiseProperties properties) {
        this.seeder = seeder;
        this.forecast = forecast;
        this.publishing = publishing;
        this.properties = properties;
    }

    @Override
    public void run(ApplicationArguments args) {
        seeder.seedRestaurantsIfEmpty();
        if (properties.local().seedOnStartup() && seeder.seedHistoryIfEmpty() > 0) {
            forecast.recompute(FORECAST_DAYS);
        }
        if (properties.events().publishReferenceDataOnStartup()) {
            try {
                log.info("Published restaurants to {}", publishing.publishRestaurants().location());
                log.info("Published knowledge to {}", publishing.publishKnowledge().location());
            } catch (RuntimeException e) {
                log.warn("Publishing reference data failed: {}", e.getMessage());
            }
        }
    }
}

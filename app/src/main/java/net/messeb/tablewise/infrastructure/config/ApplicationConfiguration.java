package net.messeb.tablewise.infrastructure.config;

import java.time.Clock;
import net.messeb.tablewise.infrastructure.settings.TablewiseProperties;
import java.time.ZoneId;
import net.messeb.tablewise.application.UseCase;
import net.messeb.tablewise.application.publishing.PublishingSettings;
import net.messeb.tablewise.application.reservation.BookingSettings;
import net.messeb.tablewise.domain.forecast.DemandForecaster;
import net.messeb.tablewise.domain.reservation.BookingPolicy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;

/**
 * Wires the inner rings: registers every {@link UseCase} as a bean and provides the domain services
 * and settings they need. Domain and application code carry no Spring annotations.
 */
@Configuration
@ComponentScan(
        basePackages = "net.messeb.tablewise.application",
        includeFilters = @ComponentScan.Filter(type = FilterType.ANNOTATION, classes = UseCase.class),
        useDefaultFilters = false)
public class ApplicationConfiguration {

    @Bean
    static Clock clock(TablewiseProperties properties) {
        return Clock.system(ZoneId.of(properties.timezone()));
    }

    @Bean
    BookingPolicy bookingPolicy(TablewiseProperties properties) {
        return new BookingPolicy(properties.booking().seatingMinutes(), properties.booking().riskThreshold());
    }

    @Bean
    BookingSettings bookingSettings(TablewiseProperties properties) {
        return new BookingSettings(properties.booking().generateConfirmation());
    }

    @Bean
    PublishingSettings publishingSettings(TablewiseProperties properties) {
        return new PublishingSettings(properties.events().batchSize());
    }

    @Bean
    DemandForecaster demandForecaster() {
        return new DemandForecaster();
    }
}

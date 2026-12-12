package net.messeb.tablewise;

import java.util.TimeZone;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class TablewiseApplication {

    public static void main(String[] args) {
        // Reservation times are local restaurant times; keep the JVM in the same zone.
        String zone = System.getenv().getOrDefault("TABLEWISE_TIMEZONE", "Europe/Berlin");
        TimeZone.setDefault(TimeZone.getTimeZone(zone));
        SpringApplication.run(TablewiseApplication.class, args);
    }
}

package net.messeb.tablewise.domain.restaurant;

import net.messeb.tablewise.domain.shared.Require;

public record RestaurantId(String value) {
    public RestaurantId {
        value = Require.notBlank(value, "restaurant id");
    }

    public static RestaurantId of(String value) {
        return new RestaurantId(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
